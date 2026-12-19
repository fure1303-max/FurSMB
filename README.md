# FurSMB

基于 **Kotlin + Jetpack Compose + Material 3** 的原生 Android SMB2/SMB3 客户端，面向局域网 NAS 与自建共享服务器，提供高性能文件传输、自动增量备份、轻量化微缩略图画廊与本地流式视频播放。

![Version](https://img.shields.io/badge/version-v4.3.0-blue)
![Android](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-green)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-purple)
![License](https://img.shields.io/badge/license-MIT-lightgrey)

## 核心特性

- **高性能 SMB2/SMB3 传输引擎**
  - 基于 `smbj` 实现 SMB2/SMB3 连接，自定义 `HighPerfSocketFactory` 启用 `TCP_NODELAY`、4 MB 读写缓冲区与 KeepAlive。
  - 内置 `PipelinedTransferEngine`：支持 1 MB 分块、8 通道并发滑动窗口读写与临时文件原子重命名，降低网络 RTT 影响并避免中断损坏。
- **自动增量备份与前台保活**
  - 分类备份：图片、视频、音频、文档、安装包、压缩包。
  - 通过 WorkManager (`AutoBackupScheduler`) 按周期调度（6/12/24h 等），支持仅 Wi-Fi / 允许任意网络（含 Tailscale）、仅充电、仅空闲等约束。
  - 结合 `TransferForegroundService` (`foregroundServiceType="dataSync"`)、CPU `WakeLock` 与 Wi-Fi 锁保障后台持续传输。
- **轻量化微缩略图与远程相册**
  - 优先提取 JPEG/HEIC/RAW 文件头内嵌 EXIF 缩略图，按需采样并缩放至 ~160px、WebP 压缩。
  - 单一磁盘 LRU 缓存池（`MicroThumbnailCache`），上限 120 MB、水位线回收至 100 MB，避免双重缓存膨胀。
  - 支持按年/月时间线分组浏览（正确处理闰年与跨年边界）。
- **本地流式媒体代理与播放**
  - 内置 `NanoHTTPD` 本地代理服务（`127.0.0.1:8998`），为 ExoPlayer (Media3) 及外部播放器提供 HTTP 流与缩略图代理。
  - 缩略图生成并发限流（Semaphore = 3），避免高并发下 SMB Socket 拥塞。
- **局域网设备发现与安全配置**
  - 并发扫描当前私网子网 445 端口，并通过 NetBIOS Name Service (UDP 137) 解析主机名。
  - 支持连接配置、凭据加密存储（`EncryptedSharedPreferences`）及 Tailscale 地址识别（`100.x` / `*.ts.net`）。

## 项目结构

```text
app/src/main/java/com/fur/fursmb/
├── core/
│   ├── backup/      # 增量备份引擎、本地媒体扫描与远端路径解析
│   ├── download/    # 下载任务管理
│   ├── service/     # 前台传输服务 (dataSync, WakeLock, WifiLock)
│   ├── smb/         # SMB2/3 连接管理、局域网发现、HTTP 流媒体代理
│   ├── thumbnail/   # EXIF 缩略图提取、WebP 压缩与 LRU 磁盘缓存
│   ├── transfer/    # 1MB x 8 通道并发流水线传输引擎
│   └── worker/      # WorkManager 自动备份调度
├── data/
│   ├── local/       # 本地备份数据库、缓存管理与加密偏好设置
│   └── model/       # 数据模型
└── ui/
    ├── components/  # 播放器等通用组件
    ├── navigation/  # 底部导航（相册备份 / 备份中心 / 文件管理 / 连接设置）
    ├── screens/     # 各功能页面
    └── theme/       # Material 3 主题
```

## 技术栈

- **UI**: Jetpack Compose (BOM `2024.06.00`), Material 3, Navigation Compose
- **SMB 协议**: [`com.hierynomus:smbj:0.14.0`](https://github.com/hierynomus/smbj)
- **媒体与图片**: Media3 ExoPlayer `1.3.1`, Coil `2.6.0` (含 video)
- **本地代理**: NanoHTTPD `2.3.1`
- **后台任务**: WorkManager `2.9.0`
- **安全存储**: AndroidX Security Crypto (`EncryptedSharedPreferences`)
- **最低版本**: Android 9.0 (API 28) / 目标版本: Android 14 (API 34)

## 构建与测试

### 环境要求

- JDK 17
- Android SDK (API 34)
- Gradle 8.7（已内置 Wrapper）

### 常用命令

```bash
# 运行单元测试
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```

产物输出路径：`app/build/outputs/apk/debug/FurSMB-v4.3.0-<yyyyMMdd>-debug.apk`

> **提示**：当前仓库未内置正式签名 keystore；Release 分发包默认提供可直接安装的 Debug 签名 APK。如需自行打包正式签名版，请在本地 `app/build.gradle.kts` 中通过环境变量或本地 `keystore.properties` 配置 `signingConfigs`（切勿提交任何密钥文件）。

## 许可协议

本项目基于 [MIT License](./LICENSE) 开源。
