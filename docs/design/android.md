# Android 客户端设计

[项目设计总览](../technical-design.md) · [使用、构建与设备测试](../../android/README.md)

Android 端使用 Java 和原生 Activity，包名为 `top.mossmoss.suiyi`，最低支持 API 23。跨应用划词依赖 Android 的 `ACTION_PROCESS_TEXT` 协议。随译接收调用方传入的文字，将结果交还给调用方，整个流程无需悬浮窗或无障碍服务权限。[清单](../../android/app/src/main/AndroidManifest.xml) · [构建配置](../../android/app/build.gradle)

## 输入入口

| 用户操作 | 系统入口 | 翻译时机与输出 |
| --- | --- | --- |
| 在原应用选中文字，点“随译” | `ProcessTextActivity` 接收 `ACTION_PROCESS_TEXT` | 有效选区自动翻译。可编辑选区支持回传替换，只读选区可编辑译文后复制。 |
| 分享纯文本到随译 | `TranslationActivity` 接收 `ACTION_SEND`、`text/plain` | 将 `EXTRA_TEXT` 填入草稿，用户点击“翻译”后才发起请求。 |
| 从桌面启动 | `TranslationActivity` 接收 `ACTION_MAIN` | 用户输入或粘贴后点击“翻译”，结果可修改、复制。 |

首次启动默认使用本地演示，可用“你好”和“你好，世界。”等固定样例体验划词。关闭演示并配置接口后，主界面和划词入口使用同一份服务设置。[主界面与分享处理](../../android/app/src/main/java/top/mossmoss/suiyi/TranslationActivity.java) · [演示与网络翻译](../../android/app/src/main/java/top/mossmoss/suiyi/TranslationClient.java)

## 划词如何回到原应用

1. `ProcessTextActivity` 验证 Intent 的 action 和调用方，从 `EXTRA_PROCESS_TEXT` 取选区，从 `EXTRA_PROCESS_TEXT_READONLY` 判断能否回传。调用方省略只读标志时，随译按只读处理。
2. 默认打开对话框样式的 Activity，译文可编辑，原文可展开核对。点击“替换”时，只对可编辑选区返回 `RESULT_OK`，并把最终文本放进返回 Intent 的 `EXTRA_PROCESS_TEXT`。
3. 用户启用“直接替换可编辑选区”后，译文就绪且 Activity 处于前台并有窗口焦点时自动回传。中途切走、取消或翻译失败都不会提交译文。

调用方负责把返回值写入原选区。已有 HyperOS 实测中，原生输入框可以原位替换，小米便签可以打开预览但未写入返回值，这种情况下可复制后粘贴。[划词 Activity](../../android/app/src/main/java/top/mossmoss/suiyi/ProcessTextActivity.java) · [真机记录](../../android/README.md#自动化测试)

## 请求与界面生命周期

`UiRequest` 在工作线程执行网络操作，通过主线程 Handler 更新界面。启动新请求、取消或超时都会推进请求代号，旧线程即使稍后返回，也不能更新当前界面。翻译等待 15 秒时显示可取消的等待提示。每次请求连接时限为 8 秒，总时限按原文计算，超过 600 个字符为 90 秒，超过 120 个字符或达到 6 行为 60 秒，其余为 30 秒。超时或主动取消会中断工作线程并关闭对应的网络连接。[请求控制](../../android/app/src/main/java/top/mossmoss/suiyi/UiRequest.java)

主界面修改原文时清除旧译文，离开页面时取消进行中的请求。每次保存设置递增 `revision`，主界面恢复时据此作废旧结果。旋转屏幕时可在内存中保留草稿，只有设置仍匹配才恢复译文。划词页停止时结束本次会话，避免离开原应用后再交回旧结果。[主界面](../../android/app/src/main/java/top/mossmoss/suiyi/TranslationActivity.java) · [划词页](../../android/app/src/main/java/top/mossmoss/suiyi/ProcessTextActivity.java)

## 服务配置与凭据

设置页可以用当前草稿查询模型、用两个方向的样例测试连接，保存后才更新应用配置。正式构建只接受 HTTPS 服务，调试构建另允许 `127.0.0.1` 上的 HTTP 测试服务。翻译与模型查询均关闭自动重定向。[设置页](../../android/app/src/main/java/top/mossmoss/suiyi/SettingsActivity.java) · [网络客户端](../../android/app/src/main/java/top/mossmoss/suiyi/TranslationClient.java)

私有 `SharedPreferences` 保存演示开关、直接替换偏好、当前地址、模型、语言组合和配置修订号。Android Keystore 持有 AES 密钥，客户端用 AES-GCM 加密 API Key，并把归一化服务地址作为关联数据。配置中只存当前地址的密文与 IV，同地址留空复用原 Key，改地址且未填新 Key 时清除旧凭据。翻译偏好和最近 20 组本次标签及说明也保存在该应用的私有偏好中。[配置与加密](../../android/app/src/main/java/top/mossmoss/suiyi/TranslationSettings.java)

## APK 更新与测试

设置页从正式 GitHub Release 选择高于已装版本的 APK。下载前核对附件名、地址和体积，下载后校验 SHA-256，再读取 APK 的包名、`versionName`、递增的 `versionCode` 和签名证书。只有与已安装应用签名一致的包才交给系统安装器。[更新校验](../../android/app/src/main/java/top/mossmoss/suiyi/AndroidUpdate.java)

安装文件存于私有缓存的 `updates/`。设置页通过 FileProvider 为系统安装器临时授予读取权限。Android 8 及以上如需“安装未知应用”授权，会在用户授权返回后继续，最终由用户在系统界面确认安装。[授权与安装](../../android/app/src/main/java/top/mossmoss/suiyi/SettingsActivity.java) · [可共享的缓存目录](../../android/app/src/main/res/xml/update_paths.xml)

`android/test-host` 提供原生输入框、只读文字和 WebView 输入框。设备测试检查的是宿主控件里的实际文本，也覆盖分享后等待手动翻译、服务失败和迟到响应。发布工作流执行 lint、构建和 APK 签名校验。设备用例需在选定的模拟器或真机上单独运行。[设备测试](../../android/test-host/src/androidTest/java/top/mossmoss/suiyi/testhost/ProcessTextTest.java) · [运行命令](../../android/README.md#自动化测试)
