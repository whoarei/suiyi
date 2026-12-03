# 随译项目设计

随译处理用户选中、输入、分享或从截图中识别出的文字。Windows 和 Android 各自调用用户配置的 OpenAI 兼容服务。用户可以编辑、复制译文，也可以在支持的输入框中替换原选区。

[Windows 客户端设计](design/windows.md) · [Android 客户端设计](design/android.md) · [文档目录](README.md)

本文于 2026 年 12 月 3 日对照仓库代码整理，以 v1.1.0 标签为发布基线。翻译偏好、补充说明和 Windows 更新安装时机的改动标为工作区设计。[v1.1.0 版本说明](releases/v1.1.0.md)

## 从选区到译文

```mermaid
flowchart LR
    W["Windows 快捷键、浮窗输入"] --> R["Rust 翻译客户端"]
    S["Windows 截图"] --> O["本地 OCR"]
    O -->|"识别文本"| R
    O -->|"取字"| C["编辑或复制"]
    A["Android 划词、分享、手动输入"] --> J["Java 翻译客户端"]
    R -->|"文本请求"| API["用户配置的翻译服务"]
    J -->|"文本请求"| API
    API -->|"返回译文"| R
    API -->|"返回译文"| J
    R --> Wout["浮窗复制或校验后粘贴"]
    J --> Aout["页面复制或向调用方返回译文"]
```

能否回填取决于谁持有选区。Windows 的 Rust 后端在浮窗获取焦点前记录外部输入位置，回填前再核对控件与选区。Android 通过系统 Intent 接收原应用传来的文字和只读标志，再把译文交还原应用处理。可读但不可写的选区在两端都可以翻译和复制。[Windows 快捷键分流](design/windows.md#快捷键如何选择输出路径) · [Android 划词回传](design/android.md#划词如何回到原应用)

## 双端翻译协议

用户从 12 种语言中选出两种，分别作为**主要语言**和**常用外语**。如果整段原文以主要语言为主，就译为常用外语，否则译为主要语言。例如组合为“简体中文 ⇄ 英语”时，法语原文也译为简体中文。模型在同一次请求中判断方向并翻译各行。主要语言初始值取自系统，界面语言单独跟随系统。[Windows 语言规则](../src-tauri/src/language.rs) · [Android 语言规则](../android/app/src/main/java/top/mossmoss/suiyi/Language.java)

客户端归一化用户填写的根地址或完整 `/chat/completions` 地址，向根地址下的 `chat/completions` 发起 POST 请求。请求体包含 `model`、`messages` 和 `stream: false`。`system` 消息指定翻译方向与输出结构，`user` 消息承载本次原文。有 Key 时使用 Bearer 认证。翻译和模型查询均禁用自动重定向。Windows 接受 HTTP 或 HTTPS，Android 正式构建要求 HTTPS。

客户端读取 `choices[0].message.content`，要求 `finish_reason` 为 `stop`。单行返回纯译文，多行返回含 `lines` 数组的 JSON 对象。客户端核对条目数、空行位置和条目内的换行，再重建文本。截断、格式不符或超过限制都进入错误状态，用户可重试。[Rust 协议实现](../src-tauri/src/api.rs) · [Java 协议实现](../android/app/src/main/java/top/mossmoss/suiyi/TranslationClient.java)

| 协议约束 | 两端约定 |
| --- | --- |
| 单次翻译 | 原文最多 2000、译文最多 8000 个 UTF-16 代码单元。翻译响应体最多 64 KiB。 |
| 模型发现 | `GET models` 读取 `data[].id`，按 `has_more` 和 `last_id` 分页、去重。每页最多 2 MiB，每次最多 20 页、5000 个模型。查询失败仍可手填模型。 |
| 连接测试 | 用主要语言的单行样例和常用外语的多行样例实际调用翻译，检查两个方向的请求能完成，并验证空行结构。 |

### 翻译偏好与补充说明（工作区）

两端从 `shared/translation-options.json` 读取翻译方式、表达风格、礼貌程度、英语用法和输出形式。Windows 将 JSON 编入 Rust 程序，Android 通过 Gradle 打包为应用资源。设置保存默认项，本次选择覆盖相应默认项。补充说明最多 500 个 UTF-16 代码单元，可指定用词和语气。翻译方向与多行响应结构仍按协议处理。选择双语对照时，客户端在校验译文后，将原文、空行和译文拼接。[Windows 翻译客户端](../src-tauri/src/api.rs) · [Android 翻译客户端](../android/app/src/main/java/top/mossmoss/suiyi/TranslationClient.java)

## 数据边界

- **翻译服务**接收当前翻译所需的原文、模型、提示词和对应地址的凭据。在工作区版本中，已应用的补充说明也随请求发送。Windows 的截图像素在本机识别。选择“截图取字”可全程在本地完成。
- **本地存储**保存配置与加密凭据。Windows 使用当前用户范围的 DPAPI，Android 使用 Keystore 持有的 AES 密钥。草稿和译文没有持久历史。工作区版本另在本地保留最近使用的补充说明，最多 20 条。[Windows 存储设计](design/windows.md#配置与凭据) · [Android 存储设计](design/android.md#服务配置与凭据)
- **剪贴板与宿主**由平台控制。Windows 原生选区读取可能先将选中文字写入剪贴板，回填时会写入译文。Android 划词替换通过 Intent 返回结果，用户选择复制时才将译文写入剪贴板。
- **更新服务**访问仓库的正式 GitHub Release，使用独立的下载地址和附件校验流程。更新请求不携带翻译 Key。[Windows 更新](design/windows.md#安装更新与验证) · [Android 更新](design/android.md#apk-更新与测试)

## 构建与发布

| 平台 | 构建和验证入口 | 交付物 |
| --- | --- | --- |
| Windows x64 | 运行前端与 Rust 测试并构建 EXE，另验证安装、覆盖升级和卸载。[构建脚本](../scripts/build.ps1) · [安装器测试](../scripts/test-installer.ps1) | Inno Setup 安装 EXE、便携 ZIP，以及各自的 SHA-256 文件。 |
| Android | Gradle 定义 SDK 与应用版本。发布时执行 lint、构建、签名和签名校验。[应用模块](../android/app/build.gradle) · [签名脚本](../android/sign-apk.ps1) | 正式签名 APK 及 SHA-256 文件。 |

两个构建任务均成功后，版本标签触发发布，工作流先复核两端附件摘要，再创建同一个 GitHub Release。带后缀的标签标记为预发布，手动运行只生成构建产物。桌面程序从 v0.3.0 起使用 Tauri 和 Rust，仓库里的 WPF 源码供历史对照，图标资源和部分测试夹具仍在构建及验证中使用。[发布工作流](../.github/workflows/release.yml) · [WPF 历史设计](technical-design-wpf.md)
