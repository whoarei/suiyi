---
name: suiyi-release
description: "准备、发布或检查随译。按规则定版，同步 Windows、Android 和 Git 标签，通过 GitHub Actions 发布并提供下载链接。"
---

# 随译版本发布

**任一端有软件改动需要发版时，所有正式端都随同一个版本号一起发布。** 当前正式端为 Windows 和 Android。两端显示的版本号、安装包文件名和 Git 标签使用同一个 `X.Y.Z`，发布标签写作 `vX.Y.Z`。即使只有 Android 改动，Windows 也随本次版本重新构建和发布，反之亦然。Android 的 `versionCode` 作为系统内部升级序号单独递增。

## 确定范围和版本

- 在 `whoarei/suiyi` 检出目录执行。核对 `origin`、Git 状态、`.github/workflows/release.yml`、`android/README.md` 和已有仓库指引。检查本次发布的提交范围及两端变化，保留无关的本地修改。
- 普通修改、代码提交、构建、发布检查和技能编辑属于各自的任务范围。正式发布包括定版、提交、推送、建标签、跟进 CI 及在线确认 Release。手动运行工作流只生成构建产物。
- 读取 GitHub 正式 Release 与对应标签，从带标签的源码或已核实的发布元数据确认上次公开的 Windows 版本、Android `versionName` 与 `versionCode`。两端历史版本不同时，以已公开的较高版本为基线。新版本须高于两端，Android `versionCode` 独立高于已发 APK 的序号。
- 用户明确指定版本时校验并采用。未指定时，以最高已公开稳定版本和本次完整差异为基线，按下列规则直接定版，说明两端基线、实际改动及选定版本的理由。正式版用三段数字，显式要求预发布时另查工作流与两端更新规则。

- **补丁 `PATCH`**。问题修复、性能与稳定性改进、布局或文案调整、例行维护，补丁号加一。
- **次版本 `MINOR`**。新增向后兼容的功能或扩展工作流，次版本号加一，补丁号归零。`0.x` 的不兼容变更也升次版本，并在发布说明中写明影响。
- **主版本 `MAJOR`**。从 `1.0.0` 起，遇到不兼容变更时主版本号加一，次版本和补丁号归零。首次进入 `1.0.0` 采用用户明确指定的版本。

同次发布包含多类改动时取最高级别。目标标签已存在时先核对提交、CI 和 Release。确需新标签且自动选定的版本被其他提交占用时，在该主次版本下递增补丁号。用户已指定的版本发生冲突时，报告冲突并保留其选择。

## 同步并预检

1. 同步 Windows 的 `package.json`、`package-lock.json` 的顶层和根包版本、`src-tauri/Cargo.toml`、`src-tauri/Cargo.lock` 中的 `suiyi` 包及 `src-tauri/tauri.conf.json`。同步 `android/app/build.gradle` 的 `versionName`，并将 `versionCode` 提升到高于所有已发 APK 的序号。同一候选版本重试时沿用已完成的提升。
2. 沿用仓库的 `docs/releases/vX.Y.Z.md` 记录本次用户可见的变化。检查目标标签和 Release 是否已存在，并核对 CI 的 Android 签名配置。必填 Secret 是 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`。自定义别名可用 `ANDROID_KEY_ALIAS`，独立私钥密码可用 `ANDROID_KEY_PASSWORD`。沿用既有发布证书，只核对配置名和公共证书指纹。
3. 在仓库根目录用 Python 3.11 或更新版本运行下面的只读脚本。`--previous` 选上一正式发布的 Git 标签。同步版本前可先用它确认当前差异，同步后必须通过。提交后用 `--candidate HEAD` 再核对将打标签的提交。

   ```powershell
   py -3 "<技能目录>/scripts/check-release-versions.py" 1.0.4 --previous v0.8.1
   py -3 "<技能目录>/scripts/check-release-versions.py" 1.0.4 --previous v0.8.1 --candidate HEAD
   ```

   用实际目标和上一正式标签替换示例值。脚本校验选定前一标签和候选版本，本地及远程标签占用、较早发行的异常版本号和签名仍以实际发布记录为准。项目 CI 负责完整构建及检查，可复用同一候选代码已有的本地测试。

## 发布和核验

1. 提交本次发布涉及的改动，记录发布提交 SHA。在已授权正式发布时，推送发布分支和指向该 SHA 的新注解标签 `vX.Y.Z`。精确推送本次标签。`.github/workflows/release.yml` 会并行构建 Windows 和 Android，两边成功且校验和通过后创建同一个 Release。正常流程由 CI 创建 Release。
2. 以仓库、标签、推送事件和提交 SHA 定位相应 Actions 运行，跟进构建与发布结束。遇到基础设施或配置故障，诊断后可重跑同一提交的失败任务。源码需要修复时用新候选版本重新发布，避免移动已有标签或覆盖已发布附件。恢复旧发布时以该标签实际版本为准。
3. 确认 Release 是对应标签的正式发布，附件包含以下三个包和各自的 `.sha256`。如仓库维护了该版本的发布说明，用 `gh release edit <标签> --notes-file docs/releases/<标签>.md` 填入说明并回读核对。

   - `suiyi-X.Y.Z-windows-x64-setup.exe`
   - `suiyi-X.Y.Z-windows-x64-portable.zip`
   - `suiyi-X.Y.Z-android.apk`

4. 通过 Release 元数据取得三个包实际的 `browser_download_url`。APK 签名和产物摘要由 CI 校验，版本与 `versionCode` 在发布前核对。
5. 正式发布成功后只汇报统一版本、Windows 安装包、Windows 便携 ZIP 和 Android APK 的下载链接。仍在等待或失败时说明当前阶段和具体原因。
