use image::{Rgb, RgbImage};
use std::{
    cell::Cell,
    ffi::c_void,
    ptr::{null, null_mut},
};
use windows_sys::{
    Win32::{
        Foundation::{HWND, LPARAM, LRESULT, POINT, RECT, WPARAM},
        Graphics::{Dwm::DwmFlush, Gdi::*},
        System::LibraryLoader::GetModuleHandleW,
        UI::{
            HiDpi::*,
            Input::KeyboardAndMouse::{SetCapture, VK_ESCAPE},
            WindowsAndMessaging::*,
        },
    },
    core::w,
};

const CAPTURE_ERROR: &str = "无法截取屏幕，请重试。";

// A top-down DIB keeps the frozen desktop and the eventual crop in the same
// physical pixel coordinates, including on monitors left of the primary one.
struct Desktop {
    dc: HDC,
    bitmap: HBITMAP,
    previous: HGDIOBJ,
    bits: *mut c_void,
    width: i32,
    height: i32,
    left: i32,
    top: i32,
}

impl Drop for Desktop {
    fn drop(&mut self) {
        unsafe {
            if !self.previous.is_null() {
                SelectObject(self.dc, self.previous);
            }
            DeleteObject(self.bitmap);
            DeleteDC(self.dc);
        }
    }
}

impl Desktop {
    fn freeze() -> Result<Self, String> {
        unsafe {
            let width = GetSystemMetrics(SM_CXVIRTUALSCREEN);
            let height = GetSystemMetrics(SM_CYVIRTUALSCREEN);
            if width <= 0 || height <= 0 || i64::from(width) * i64::from(height) > 80_000_000 {
                return Err(CAPTURE_ERROR.into());
            }
            let screen = GetDC(null_mut());
            if screen.is_null() {
                return Err(CAPTURE_ERROR.into());
            }
            let mut desktop = Self {
                dc: CreateCompatibleDC(screen),
                bitmap: null_mut(),
                previous: null_mut(),
                bits: null_mut(),
                width,
                height,
                left: GetSystemMetrics(SM_XVIRTUALSCREEN),
                top: GetSystemMetrics(SM_YVIRTUALSCREEN),
            };
            let info = BITMAPINFO {
                bmiHeader: BITMAPINFOHEADER {
                    biSize: size_of::<BITMAPINFOHEADER>() as u32,
                    biWidth: width,
                    biHeight: -height,
                    biPlanes: 1,
                    biBitCount: 32,
                    biCompression: BI_RGB,
                    ..Default::default()
                },
                ..Default::default()
            };
            desktop.bitmap = CreateDIBSection(
                screen,
                &info,
                DIB_RGB_COLORS,
                &mut desktop.bits,
                null_mut(),
                0,
            );
            let ok =
                !desktop.dc.is_null() && !desktop.bitmap.is_null() && !desktop.bits.is_null() && {
                    desktop.previous = SelectObject(desktop.dc, desktop.bitmap);
                    !desktop.previous.is_null()
                        && BitBlt(
                            desktop.dc,
                            0,
                            0,
                            width,
                            height,
                            screen,
                            desktop.left,
                            desktop.top,
                            SRCCOPY | CAPTUREBLT,
                        ) != 0
                };
            ReleaseDC(null_mut(), screen);
            if !ok {
                return Err(CAPTURE_ERROR.into());
            }
            GdiFlush();
            Ok(desktop)
        }
    }

    fn crop(&self, rect: RECT) -> RgbImage {
        let pixels = unsafe {
            std::slice::from_raw_parts(
                self.bits.cast::<u8>(),
                self.width as usize * self.height as usize * 4,
            )
        };
        RgbImage::from_fn(
            (rect.right - rect.left) as u32,
            (rect.bottom - rect.top) as u32,
            |x, y| {
                let offset = ((rect.top as usize + y as usize) * self.width as usize
                    + rect.left as usize
                    + x as usize)
                    * 4;
                Rgb([pixels[offset + 2], pixels[offset + 1], pixels[offset]])
            },
        )
    }
}

struct Picker {
    desktop: Desktop,
    start: Cell<Option<POINT>>,
    end: Cell<POINT>,
    accepted: Cell<bool>,
    done: Cell<bool>,
    hint: Vec<u16>,
    hint_at: POINT,
}

impl Picker {
    fn rect(&self) -> Option<RECT> {
        let a = self.start.get()?;
        let b = self.end.get();
        let rect = RECT {
            left: a.x.min(b.x),
            top: a.y.min(b.y),
            right: a.x.max(b.x),
            bottom: a.y.max(b.y),
        };
        (rect.right > rect.left && rect.bottom > rect.top).then_some(rect)
    }

    fn point(&self, lp: LPARAM) -> POINT {
        let mut point = POINT {
            x: lp as i16 as i32,
            y: (lp >> 16) as i16 as i32,
        };
        if self.desktop.width > i16::MAX as i32 || self.desktop.height > i16::MAX as i32 {
            unsafe {
                GetCursorPos(&mut point);
            }
            point.x -= self.desktop.left;
            point.y -= self.desktop.top;
        }
        point.x = point.x.clamp(0, self.desktop.width);
        point.y = point.y.clamp(0, self.desktop.height);
        point
    }

    fn paint(&self, hwnd: HWND) {
        unsafe {
            let mut paint = PAINTSTRUCT::default();
            let dc = BeginPaint(hwnd, &mut paint);
            let area = paint.rcPaint;
            let (x, y, w, h) = (
                area.left,
                area.top,
                area.right - area.left,
                area.bottom - area.top,
            );
            FillRect(dc, &area, GetStockObject(BLACK_BRUSH));
            AlphaBlend(
                dc,
                x,
                y,
                w,
                h,
                self.desktop.dc,
                x,
                y,
                w,
                h,
                BLENDFUNCTION {
                    BlendOp: AC_SRC_OVER as u8,
                    BlendFlags: 0,
                    SourceConstantAlpha: 165,
                    AlphaFormat: 0,
                },
            );
            if let Some(rect) = self.rect() {
                BitBlt(
                    dc,
                    rect.left,
                    rect.top,
                    rect.right - rect.left,
                    rect.bottom - rect.top,
                    self.desktop.dc,
                    rect.left,
                    rect.top,
                    SRCCOPY,
                );
                FrameRect(dc, &rect, GetStockObject(WHITE_BRUSH));
            } else if self.start.get().is_none() {
                SetTextColor(dc, 0xffffff);
                SetBkColor(dc, 0x303030);
                TextOutW(
                    dc,
                    self.hint_at.x,
                    self.hint_at.y,
                    self.hint.as_ptr(),
                    self.hint.len() as i32,
                );
            }
            EndPaint(hwnd, &paint);
        }
    }
}

unsafe extern "system" fn window_proc(hwnd: HWND, msg: u32, wp: WPARAM, lp: LPARAM) -> LRESULT {
    unsafe {
        // The owner drops the window synchronously before the stack-owned Picker.
        let ptr = GetWindowLongPtrW(hwnd, GWLP_USERDATA) as *const Picker;
        let Some(picker) = ptr.as_ref() else {
            return DefWindowProcW(hwnd, msg, wp, lp);
        };
        match msg {
            WM_PAINT => picker.paint(hwnd),
            WM_ERASEBKGND => return 1,
            WM_LBUTTONDOWN => {
                let p = picker.point(lp);
                picker.start.set(Some(p));
                picker.end.set(p);
                SetCapture(hwnd);
                InvalidateRect(hwnd, null(), 0);
            }
            WM_MOUSEMOVE if picker.start.get().is_some() => {
                picker.end.set(picker.point(lp));
                InvalidateRect(hwnd, null(), 0);
            }
            WM_LBUTTONUP if picker.start.get().is_some() => {
                picker.end.set(picker.point(lp));
                picker.accepted.set(picker.rect().is_some());
                picker.done.set(true);
            }
            WM_KEYDOWN if wp == VK_ESCAPE as usize => picker.done.set(true),
            WM_CLOSE | WM_RBUTTONDOWN | WM_KILLFOCUS | WM_CAPTURECHANGED | WM_DISPLAYCHANGE => {
                picker.done.set(true)
            }
            _ => return DefWindowProcW(hwnd, msg, wp, lp),
        }
        if picker.done.get() {
            PostMessageW(hwnd, WM_NULL, 0, 0);
        }
        0
    }
}

pub fn pick() -> Result<Option<RgbImage>, String> {
    unsafe {
        let previous = SetThreadDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
        let result = pick_physical();
        if !previous.is_null() {
            SetThreadDpiAwarenessContext(previous);
        }
        result
    }
}

fn pick_physical() -> Result<Option<RgbImage>, String> {
    unsafe {
        if DwmFlush() < 0 {
            return Err(CAPTURE_ERROR.into());
        }
        let desktop = Desktop::freeze()?;
        let mut cursor = POINT::default();
        GetCursorPos(&mut cursor);
        let mut monitor = MONITORINFO {
            cbSize: size_of::<MONITORINFO>() as u32,
            ..Default::default()
        };
        GetMonitorInfoW(
            MonitorFromPoint(cursor, MONITOR_DEFAULTTONEAREST),
            &mut monitor,
        );
        let picker = Picker {
            hint_at: POINT {
                x: monitor.rcMonitor.left - desktop.left + 24,
                y: monitor.rcMonitor.top - desktop.top + 24,
            },
            desktop,
            start: Cell::new(None),
            end: Cell::default(),
            done: Cell::new(false),
            accepted: Cell::new(false),
            hint: crate::i18n::text("拖动框选截图区域，Esc 取消")
                .encode_utf16()
                .collect(),
        };
        let instance = GetModuleHandleW(null());
        let class = w!("SuiyiRegionPicker");
        let wc = WNDCLASSW {
            lpfnWndProc: Some(window_proc),
            hInstance: instance,
            hCursor: LoadCursorW(null_mut(), IDC_CROSS),
            lpszClassName: class,
            ..Default::default()
        };
        RegisterClassW(&wc); // The class is reusable for subsequent captures.
        let hwnd = CreateWindowExW(
            WS_EX_TOPMOST | WS_EX_TOOLWINDOW,
            class,
            class,
            WS_POPUP,
            picker.desktop.left,
            picker.desktop.top,
            picker.desktop.width,
            picker.desktop.height,
            null_mut(),
            null_mut(),
            instance,
            null(),
        );
        if hwnd.is_null() {
            return Err(CAPTURE_ERROR.into());
        }
        SetWindowLongPtrW(hwnd, GWLP_USERDATA, &picker as *const Picker as isize);
        ShowWindow(hwnd, SW_SHOW);
        SetForegroundWindow(hwnd);
        windows_sys::Win32::UI::Input::KeyboardAndMouse::SetFocus(hwnd);
        let mut msg = MSG::default();
        while !picker.done.get() && GetMessageW(&mut msg, null_mut(), 0, 0) > 0 {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
        DestroyWindow(hwnd);
        Ok(picker
            .rect()
            .filter(|_| picker.accepted.get())
            .map(|r| picker.desktop.crop(r)))
    }
}
