# 随译文档

## 项目设计

| 文档 | 适合查阅的问题 |
| --- | --- |
| [项目设计总览](technical-design.md) | 两端如何决定翻译方向、调用服务、校验结果和一起发布？ |
| [Windows 客户端](design/windows.md) | 快捷键何时打开浮窗或直接替换？如何验证输入位置？截图如何取字？ |
| [Android 客户端](design/android.md) | 划词和分享有什么区别？谁负责替换原文？APK 如何覆盖升级？ |

## 使用、开发与实测

- [Windows 使用与开发参考](reference.md) · [安装与升级](installation.md)
- [Android 使用、构建与设备测试](../android/README.md)
- [Windows 回填验证记录](compatibility.md) · [版本说明](releases/)

## 历史设计

[首版浮窗方案](translation-floating-window-plan.md) 记录最初的交互与验收目标。[WPF 技术方案](technical-design-wpf.md) 记录 v0.2.4 的实现。Windows 从 v0.3.0 起使用 Tauri 和 Rust。
