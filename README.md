# Better Ledger

一个核心记账完全离线的 Android 个人记账 App：账目数据只保存在本机，不需要账号、服务器或云端同步；仅可选的应用内更新检查（默认关闭）访问 GitHub Releases。

An offline-first personal bookkeeping app for Android (Chinese / English). Core bookkeeping is 100% offline; only optional in-app update checks (off by default) connect to GitHub Releases.

## 功能

- 支出 / 收入 / 转账记账，两级分类（可选图标库）、商家、标签、备注
- 多账本；账户（资产）在所有账本间共享，可合并重复账户
- 账单按月浏览、搜索与筛选，长按多选批量删除，回收站可恢复或彻底删除
- 统计：分类构成、近 12 个月趋势（可按同期比较）、每日支出热力图；首页有本月累计曲线，资产页有近六个月净资产曲线
- 预算、定时扣款（本地按周期自动生成支出）
- 备份：默认目录 `Documents/LedgerBackups` 每日自动备份并轮换，备份管理页；导出 CSV / JSON / SQLite，整库恢复
- 归档数据可彻底删除；生物识别 / 设备凭据安全锁；深色模式；简体中文 / English
- 应用内更新（可选，默认关闭）：仅在手动点击或主动开启自动检查后访问 GitHub Releases 官方源，校验包名、签名证书与 SHA-256 后唤起系统安装器覆盖升级；支持浏览器打开 Releases 页兜底

## 技术栈

Kotlin · Jetpack Compose (Material 3) · Room · MVVM · DataStore · WorkManager · kotlinx-serialization。
minSdk 26（Android 8.0），targetSdk 36；只使用标准 Android / Jetpack API，不依赖特定厂商系统。

## 构建

需要 JDK 21 与 Android SDK（platform 36）。

```bash
cd ledger-app
./gradlew assembleDebug testDebugUnitTest   # Windows 用 gradlew.bat
```

- 首次构建前在 `ledger-app/local.properties` 中写入 `sdk.dir=<Android SDK 路径>`，或设置环境变量 `ANDROID_HOME`。
- release 包：`./gradlew assembleRelease`，输出在 `ledger-app/app/build/outputs/apk/release/`。签名方式见下方“正式签名”。
- 仪器测试：`./gradlew connectedDebugAndroidTest`（需真机或模拟器）。debug 包名带 `.debug` 后缀，不会影响已安装的正式版。
- 根目录的 `build.ps1` 是作者本机脚本（依赖仓库外的自带工具链），一般无需使用。

### 正式签名

release 包用发布者自己的密钥签名。密钥文件和密码都不放进仓库，而是写在用户级 Gradle 配置 `~/.gradle/gradle.properties` 中：

```properties
BETTER_LEDGER_STORE_FILE=/密钥文件的绝对路径/better-ledger-release.jks
BETTER_LEDGER_STORE_PASSWORD=…
BETTER_LEDGER_KEY_ALIAS=better-ledger
BETTER_LEDGER_KEY_PASSWORD=…
```

- 第一次发布前运行 `ledger-app/scripts/create-release-key.sh`（macOS / Linux）：它生成密钥并写好上面四行，已有密钥或配置时不会覆盖。之后务必备份密钥文件和密码，丢失后就无法再发布能覆盖升级的版本。
- 换电脑时不要重新生成密钥：复制原来的密钥文件，再写入同样的四行。CI 中可改用同名环境变量 `ORG_GRADLE_PROJECT_BETTER_LEDGER_*`。
- 未配置时，本机 release 包退回本机 debug 签名（构建时会提示）；在 CI 环境（`CI=true`）中执行 Release 构建时，若签名参数不完整或密钥文件不存在则直接报错中止，绝不回退 debug 签名。每台电脑的 debug 密钥都不同，debug 签名的包只能全新安装，不能覆盖升级正式密钥签名的版本。
- Android 只允许同一密钥签名的新版本覆盖升级。从 debug 签名的旧版换到正式签名的版本时，需先在旧版把备份存到公共文件夹，卸载后安装新版，再“从文件恢复”。

## 文档

| 文件 | 内容 |
|---|---|
| [CHANGELOG.md](CHANGELOG.md) | 版本更新记录 |
| [docs/PROJECT.md](docs/PROJECT.md) | 项目定位与原则（初始规划） |
| [docs/MVP.md](docs/MVP.md) | 最初的功能范围（初始规划） |
| [docs/DATA_MODEL.md](docs/DATA_MODEL.md) | 数据模型与约束 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 架构 |
| [docs/UI.md](docs/UI.md) | 界面设计 |
| [docs/DESIGN_NOTES.md](docs/DESIGN_NOTES.md) | 实现中的设计决策与取舍 |

## 关于开发方式

本项目的代码与文档在 AI 编程助手（Anthropic Claude）的协助下编写，所有改动均经作者审阅、构建与测试后提交。

## 许可证

[MIT](LICENSE)
