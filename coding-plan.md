# HomeLand android 同步相册工具— Coding Plan

## 1. 项目技术基线（Technical Baseline）

本项目是一个 Android 原生应用，用于将 Android 手机中的照片、视频同步到家庭 NAS。服务端使用 Spring Boot 提供 HTTP API，客户端支持文件去重、SHA256 校验、分片上传、断点续传和上传任务管理。

### 1.1 Android 开发环境

| 项目                  | 技术选型 / 版本                              |
| --------------------- | -------------------------------------------- |
| IDE                   | Android Studio（当前稳定版）                 |
| 开发语言              | Kotlin                                       |
| UI 框架               | Jetpack Compose                              |
| UI 组件               | Material 3                                   |
| Android SDK Platform  | Android 15 (API 35)                          |
| compileSdk            | 35                                           |
| targetSdk             | 35                                           |
| minSdk                | 26（Android 8.0）                            |
| Build Tools           | Android SDK Build-Tools 36                   |
| Platform Tools        | Android SDK Platform-Tools（当前稳定版）     |
| Command-line Tools    | Latest                                       |
| 构建系统              | Gradle                                       |
| Gradle 脚本           | Kotlin DSL                                   |
| Android Gradle Plugin | 使用 Android Studio 创建工程时的稳定兼容版本 |
| JDK                   | JDK 17（以 AGP 兼容要求为准）                |

说明：

- 不使用 Android SDK Extensions 专属 API，安装普通 Android 15 API 35 即可。
- 不要求安装 Android Emulator，除非需要模拟器测试。
- 不允许为了使用新 API 而随意提高 minSdk。
- 所有依赖版本必须明确，禁止使用动态版本号。
- 不允许未经评估随意升级 AGP、Gradle、Kotlin 和 Compose 版本。

### 1.2 核心技术栈

| 功能        | 技术                                         |
| ----------- | -------------------------------------------- |
| 开发语言    | Kotlin                                       |
| UI          | Jetpack Compose + Material 3                 |
| 页面导航    | Navigation Compose                           |
| 异步任务    | Kotlin Coroutines                            |
| 本地数据库  | Room                                         |
| 后台任务    | WorkManager                                  |
| 网络请求    | Retrofit + OkHttp                            |
| JSON 序列化 | Kotlinx Serialization                        |
| 图片加载    | Coil                                         |
| 视频播放    | AndroidX Media3 ExoPlayer                    |
| 媒体扫描    | Android MediaStore                           |
| 文件哈希    | Java MessageDigest（SHA-256）                |
| 本地配置    | DataStore                                    |
| 依赖管理    | Gradle Version Catalog（libs.versions.toml） |

### 1.3 服务端技术约束

服务端已经规划采用以下技术：

| 项目          | 技术             |
| ------------- | ---------------- |
| 后端框架      | Spring Boot      |
| 数据库        | MySQL            |
| 媒体存储      | NAS 本地文件系统 |
| HTTP 文件传输 | Nginx            |
| 上传协议      | HTTP 分片上传    |
| 文件完整性    | SHA-256          |
| 文件去重      | SHA-256 完整哈希 |
| 视频播放      | HTTP Range       |

Android 端通过 HTTP API 与 Spring Boot 通信，不直接访问 NAS 文件系统，不使用 FTP、SMB 或 WebDAV 作为主要上传协议。

### 1.4 架构原则

1. Android 使用原生 Kotlin 开发，不使用 Flutter、React Native 或 WebView 作为主应用框架。
2. UI 与业务逻辑分离，采用 MVVM + Repository 架构。
3. 所有耗时文件操作必须异步执行，不允许阻塞主线程。
4. 上传任务必须支持 App 退出、进程被杀、网络中断后的恢复。
5. Room 保存客户端上传任务状态，服务器 MySQL 保存权威上传状态。
6. 服务器返回的已完成分片列表是断点续传的判断依据。
7. 文件 SHA-256 由 Android 计算并提交，服务端必须重新计算验证。
8. 图片和视频不要求服务器预生成缩略图。
9. 图片使用 Coil 按需加载原图，视频使用 Media3 按需播放。
10. 网络请求必须有超时、异常处理和必要的重试机制。
11. 上传任务必须支持幂等，防止重复分片和重复完成操作。
12. 媒体文件与业务元数据分离，MySQL 不存储照片、视频二进制内容。

### 1.5 依赖和代码管理规范

- 使用 Gradle Version Catalog 统一管理依赖版本。
- 优先采用 AndroidX 官方稳定组件。
- 不使用 Alpha、Beta、RC 版本作为正式项目依赖，除非有明确必要。
- 不随意引入第三方库，新增依赖必须说明用途。
- 每个功能模块应具备明确的职责边界。
- 关键业务逻辑必须可测试。
- 不允许在 UI 页面直接编写网络请求、数据库操作和文件哈希计算逻辑。
- 所有权限申请必须适配 Android 不同版本的权限机制。

## 2. 项目开发目标

构建一个家庭 NAS 媒体同步客户端，实现：

1. 扫描手机照片和视频。
2. 按拍摄时间展示本地媒体。
3. 识别服务器已存在的媒体。
4. 计算 SHA-256 并实现内容去重。
5. 通过 HTTP 分片上传照片和视频。
6. 支持断点续传和后台上传。
7. 查看上传任务及进度。
8. 通过 HTTP Range 读取 NAS 中的视频。
9. 直接加载原始图片，不要求服务端生成缩略图。

## 3. 开发原则

采用分阶段开发方式，每个阶段先制定任务清单和验收标准，再开始编码。

AI Coding Agent 不得一次性生成整个项目。每个阶段完成后，必须进行代码检查、构建验证和功能验收，再进入下一阶段。