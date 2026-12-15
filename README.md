# 123AV Android Application

123AV 的非官方 Android 客户端，基于 Kotlin 与 Jetpack Compose 构建。应用通过 OkHttp 请求第三方站点页面、使用 Jsoup 解析 HTML，并通过 AndroidX Media3（ExoPlayer）播放视频。本仓库 fork 自 [Discover999/123AV_app](https://github.com/Discover999/123AV_app)。

> 本项目与 123AV 及其关联方不存在隶属、合作、授权或代言关系，应用内展示的数据均来自公开的第三方平台。项目仅供个人学习与技术交流使用，请勿用于商业用途。

## 功能特性

- **首页与分类**：推荐内容展示、分类切换、下拉刷新与分页加载
- **搜索**：关键词搜索，并保存搜索历史
- **视频播放**：基于 Media3/ExoPlayer，支持 HLS、DASH、播放控制与画中画（PiP）
- **收藏与个人中心**：登录状态管理、收藏列表、观看历史
- **下载管理**：M3U8 下载、下载任务与视频详情缓存（Room）
- **设置与诊断**：主题、下载路径、画中画等设置，以及内置网络测试页面
- **状态持久化**：Cookie、登录状态、搜索历史、观看历史与主题偏好保存在本地

应用底部导航包含「首页」「其他」「收藏」「我的」四个入口；播放、登录、分类、设置、下载、观看历史、帮助和网络测试等页面由独立的 Activity 承载。

## 技术栈

| 类别 | 技术 / 版本 |
| --- | --- |
| 开发语言 | Kotlin 2.0.21 |
| UI | Jetpack Compose（Compose BOM 2024.09.00）、Material 3 |
| 构建 | Android Gradle Plugin 8.13.2、Gradle Wrapper 8.13、KSP 2.0.21-1.0.27 |
| Android 版本 | minSdk 30（Android 11）；compileSdk / targetSdk 36 |
| 应用版本 | versionName 1.0.1（versionCode 2） |
| 网络与解析 | OkHttp 4.12.0、Jsoup 1.17.2、Gson 2.13.2 |
| 图片加载 | Coil 2.7.0 |
| 视频播放 | Media3 ExoPlayer / HLS / DASH 1.3.1、Media3 UI 1.9.0 |
| 本地存储 | Room 2.8.4 |
| 异步 | Kotlin Coroutines、StateFlow |

项目为单模块工程（`:app`），应用包名为 `com.android123av.app`。依赖版本统一维护在 `gradle/libs.versions.toml`。

## 项目结构

```text
app/src/main/java/com/android123av/app/
├── MainActivity.kt          # 应用入口与底部导航
├── MainApplication.kt       # Application 初始化
├── Navigation.kt            # 底部导航目的地定义
├── *Activity.kt             # 播放、登录、分类、设置、下载、历史等页面入口
├── cache/                   # 视频会话缓存
├── components/              # 分类标签、导航、分页、视频列表项等可复用组件
├── constants/               # 应用、播放器与日志常量
├── download/                # M3U8 下载、下载数据库与详情缓存
├── examples/                # 画中画功能示例
├── models/                  # 视频、播放器状态与错误类型等数据模型
├── network/                 # OkHttp 请求、HTML 解析、Cookie 持久化与站点管理
├── player/                  # ExoPlayer 管理
├── repository/              # 视频数据仓库
├── screens/                 # 首页、分类、收藏、个人中心、播放器等 Compose 页面
├── state/                   # 用户、主题、搜索历史、观看历史等状态管理
├── ui/                      # 播放器控件、状态组件与主题
├── utils/                   # 时间、震动、画中画动画与异常处理等工具
└── viewmodel/               # 视频播放器 ViewModel
```

数据流大致为：Compose 页面发起请求 → `repository` / `network` 层通过 OkHttp 获取页面 → Jsoup 解析为 `models` 中的数据模型 → 页面以 StateFlow / Compose State 呈现；播放由 `player` 与播放器 ViewModel 协调，下载任务与缓存由 `download` 层和 Room 管理。

## 环境要求

- Android Studio（建议使用与 AGP 8.13.2 兼容的较新版本）
- JDK 17（CI 使用 Temurin 17；应用代码的 Java/Kotlin 目标版本为 11）
- Android SDK 36

## 快速开始

```bash
git clone https://github.com/jjking466/123AV_app.git
cd 123AV_app

# 构建 Debug APK
./gradlew assembleDebug

# 代码检查
./gradlew lint

# 单元测试
./gradlew test

# 安装到已连接的设备或模拟器
./gradlew installDebug
```

也可以用 Android Studio 打开项目，等待 Gradle 同步完成后选择设备运行。

### Release 构建与签名

Release 构建启用了代码压缩（minify）与资源压缩。签名信息从 `app/keystore.properties` 或环境变量读取，仓库中不包含密钥文件：

```properties
storePassword=...
keyAlias=...
keyPassword=...
```

对应的环境变量为 `KEY_STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`，密钥文件路径固定为 `app/release.keystore`。请勿将 `keystore.properties`、密钥文件或密码提交到仓库。

```bash
./gradlew assembleRelease
```

### CI

仓库包含 GitHub Actions 工作流 `.github/workflows/build-apk.yml`，目前仅支持手动触发（`workflow_dispatch`）：可选择构建 Debug 或 Release APK、运行 Lint，并可选择在 Release 构建时创建 GitHub Release。Release 签名优先通过仓库 Secrets（`RELEASE_KEYSTORE_BASE64`、`KEY_STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`）注入；如果 Secrets 未配置完整，工作流会在 CI 中临时生成一次性签名密钥完成构建，但这样产出的 APK 与后续构建签名不一致，用户无法覆盖升级，只适合测试，正式分发前务必配置正式签名 Secrets。

## 权限说明

应用在 `AndroidManifest.xml` 中声明了以下权限：

- `INTERNET`、`ACCESS_NETWORK_STATE`：网络请求与网络状态检测
- `READ_EXTERNAL_STORAGE`（最高 API 32）、`WRITE_EXTERNAL_STORAGE`（最高 API 29）、`MANAGE_EXTERNAL_STORAGE`：下载文件与下载路径相关功能
- `POST_NOTIFICATIONS`：通知
- `VIBRATE`：点击震动反馈
- `PICTURE_IN_PICTURE`：画中画播放

## 开发说明

- 当前自动化测试覆盖有限；提交改动前请至少运行 `./gradlew lint`，并在真机或模拟器上手动验证受影响的页面与播放流程。欢迎补充单元测试与 UI 测试。
- 站点页面结构变化可能导致 HTML 解析失效；遇到列表、详情或播放地址解析异常时，优先检查 `network/HtmlParser.kt`、`network/NetworkService.kt` 与 `network/ImprovedVideoUrlFetcher.kt`。
- 修改依赖版本时请同步更新 `gradle/libs.versions.toml` 与本 README 的技术栈表格。

## 免责声明

1. **数据来源**：本应用展示的全部数据均来源于公开的第三方平台 [123AV.com](https://123av.com)，本项目不拥有任何原始数据内容。
2. **无关联关系**：本项目与 123AV 及其关联方不存在任何形式的隶属、合作、授权或代言关系，也未获得其官方认可或背书。
3. **使用限制**：本软件仅供个人学习研究和技术交流使用，严禁用于任何商业用途；用户应自行承担使用本软件的一切法律责任。
4. **知识产权**：本软件涉及的知识产权归原始权利人所有。如您认为本软件侵犯了您的权益，请通过 GitHub Issues 联系处理。
5. **风险提示**：本软件按「原样」提供，不提供任何明示或暗示的保证；对于因使用本软件产生的任何损失，作者不承担责任。

## 许可证

本仓库中的代码采用 [MIT License](LICENSE) 开源。MIT 许可证仅适用于本仓库的代码，不适用于第三方站点的内容、商标或其他权利；使用第三方数据时仍须遵守上文的免责声明及相关法律法规。
