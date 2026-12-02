# HomeLand Android

家庭 NAS 媒体同步客户端。当前完成阶段 1 的可运行 MVP：扫描本机照片和视频、计算 SHA-256、使用 Room 保存上传任务、通过 WorkManager 模拟分片上传，并在任务页展示断点进度和模拟成功结果。

## 当前能力

- Jetpack Compose + Material 3，MVVM + Repository 分层。
- MediaStore 读取照片和视频，按拍摄时间倒序分组展示。
- 相册中可见的媒体会异步计算 SHA-256，并查询服务端是否已有上传记录。
- Android 13/14 媒体权限和 Android 12 及以下存储权限适配。
- 选中媒体后异步计算 SHA-256，用 Room 任务表做客户端去重。
- 8 MiB 分片模型，任务记录总分片数、已上传字节和远端任务 ID。
- WorkManager 唯一任务调度，进程重启后重新接续未完成任务。
- Coil 图片/视频缩略图，Media3 ExoPlayer 全屏视频播放。
- 上传任务进度、暂停/失败重试、完成记录清理和模拟成功提示。
- DataStore 保存占位远端地址和上传人；上传任务会固定记录创建时的上传人。

## 模拟模式

文件上传仍由本地模拟流程完成，不会发送真实上传请求。设置页的 `http://192.168.1.100:8080/` 是默认占位地址；浏览相册时会用它调用 SHA-256 查询接口。上传人留空时不能创建上传任务。地址不可达时，缩略图会显示查询失败，不影响相册浏览。任务完成时界面会明确显示“模拟成功”；这**不代表**文件已经写入 NAS。

## SHA-256 查询接口

相册滚动到可见项时，客户端计算该媒体的 SHA-256，并发送：

```http
GET /api/v1/uploads/check?sha256={sha256}
```

预期响应：

```json
{ "exists": true, "mediaId": "server-media-id" }
```

`exists=false` 或 HTTP 404 表示服务端没有记录。查询最多并发 8 个。媒体 SHA-256 按 URI、大小和修改时间持久化在 Room 中；服务端存在状态只在当前 App 进程内缓存，进程退出后自动失效，不设置 24 小时 TTL。

## 上传初始化参数

上传任务创建时会读取设置页中的上传人，并保存到 Room 任务记录。真实上传接入后，初始化请求体包含：

```json
{
  "fileName": "example.jpg",
  "sizeBytes": 102400,
  "mimeType": "image/jpeg",
  "sha256": "…",
  "totalChunks": 1,
  "uploader": "爸爸"
}
```

## 构建

环境：JDK 17、Android SDK Platform 35、Build Tools 36.0.0。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

APK 输出：`app/build/outputs/apk/debug/app-debug.apk`

## 结构

```text
app/src/main/java/com/homeland/sync/
├── core/             # 字节/时间格式化、SHA-256
├── data/local/       # Room 实体、DAO、数据库
├── data/media/       # MediaStore 扫描
├── data/remote/      # Retrofit 接口与 DTO 骨架
├── data/settings/    # DataStore 配置
├── data/upload/      # 上传仓库、WorkManager、模拟传输
└── ui/               # Compose 页面与 ViewModel
```

阶段任务和验收标准见 `docs/development-phases.md`，完整需求见 `coding-plan.md`。
