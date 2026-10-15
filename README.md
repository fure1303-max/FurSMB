# Android 应用开发项目与环境指南

本项目为原生 Android 应用开发工程（采用 **Kotlin + Android Gradle Plugin + ViewBinding** 架构）。本文档记录了当前系统已配置好的 Android 开发工具链、环境变量、项目结构以及常用操作与调用命令，供开发者和后续 AI 对话直接查阅与调用。

---

## 一、开发环境与工具链配置

所有体积较大的工具与 SDK 均已遵循规范安装配置在 **D 盘**（空间充足）：

| 组件名称 | 版本 | 安装路径 / 位置 | 说明 |
| :--- | :--- | :--- | :--- |
| **JDK (Java)** | Microsoft OpenJDK 17.0.20.1 | `C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot` | Android 构建工具链基准 JDK |
| **Android SDK Root** | API 34 (Android 14) | `D:\Android\sdk` | SDK 核心目录，包含 platforms、build-tools 等 |
| **Android Build-Tools**| 34.0.0 | `D:\Android\sdk\build-tools\34.0.0` | aapt2、d8、zipalign、apksigner 等构建工具 |
| **Platform-Tools** | 37.0.1 (ADB 1.0.41) | `D:\Android\sdk\platform-tools` | adb 调试工具、fastboot |
| **Command-line Tools** | 12.0 (latest) | `D:\Android\sdk\cmdline-tools\latest\bin` | 官方命令行工具：`sdkmanager`、`avdmanager` |
| **Gradle** | 8.7 | `D:\Android\gradle-8.7` | 独立 Gradle 构建系统 |
| **Android Studio** | 2026.2 (官方 IDE) | `D:\Android\Android Studio\bin\studio64.exe` | 桌面快捷方式：`C:\Users\FuRE\Desktop\Android Studio.lnk` |

---

## 二、环境变量与终端初始化

### 1. 系统/用户环境变量（已持久化写入 Windows 注册表）
- `JAVA_HOME` = `C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot`
- `ANDROID_HOME` = `D:\Android\sdk`
- `ANDROID_SDK_ROOT` = `D:\Android\sdk`
- `PATH` 已包含：
  - `%JAVA_HOME%\bin`
  - `D:\Android\sdk\platform-tools`
  - `D:\Android\sdk\cmdline-tools\latest\bin`
  - `D:\Android\gradle-8.7\bin`

### 2. 在新终端会话中快速激活环境（供脚本/AI 命令调用）
在开启新命令行或在未重新加载系统环境变量的子进程中执行操作时，可直接运行以下命令预热环境变量：

```powershell
$env:JAVA_HOME = "C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot"
$env:ANDROID_HOME = "D:\Android\sdk"
$env:ANDROID_SDK_ROOT = "D:\Android\sdk"
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\cmdline-tools\latest\bin;D:\Android\gradle-8.7\bin;$env:Path"
```

---

## 三、项目结构与网络镜像优化

### 1. 核心目录与文件索引
```text
d:\Gemini\Android application development\
├── local.properties                   # 指定 Android SDK 路径 (sdk.dir=D:\\Android\\sdk)
├── gradle.properties                  # Gradle 内存配置 (-Xmx2048m) 与 AndroidX 设置
├── settings.gradle.kts                # 仓库源配置（已配置阿里云镜像加速）
├── build.gradle.kts                   # 根构建配置 (AGP 8.5.2 + Kotlin 1.9.24)
├── gradlew / gradlew.bat              # Gradle Wrapper 启动脚本
├── gradle/wrapper/
│   ├── gradle-wrapper.jar
│   └── gradle-wrapper.properties      # 配置使用腾讯镜像下载 Gradle 8.7
└── app/                               # 主应用模块
    ├── build.gradle.kts               # 应用模块依赖、minSdk(24)、targetSdk(34)、ViewBinding
    └── src/main/
        ├── AndroidManifest.xml        # 应用清单文件、组件声明、权限
        ├── java/com/example/myandroidapp/
        │   └── MainActivity.kt        # 主界面逻辑代码
        └── res/                       # 资源目录 (layout, drawable, values, mipmap)
            ├── layout/activity_main.xml
            ├── drawable/ic_launcher.xml
            └── values/strings.xml, colors.xml, themes.xml
```

### 2. 国内镜像源配置说明
为了确保构建与依赖下载畅通无阻，已在配置中内嵌国内高速镜像：
- **Gradle 分发包**：配置了腾讯云镜像 `https://mirrors.cloud.tencent.com/gradle/gradle-8.7-bin.zip`
- **Maven 依赖库**：在 `settings.gradle.kts` 中配置了阿里云公共代理源：
  - `https://maven.aliyun.com/repository/google`（加速 Google 官方库与 AndroidX）
  - `https://maven.aliyun.com/repository/public`（加速 MavenCentral 与 JCenter）
  - `https://maven.aliyun.com/repository/gradle-plugin`（加速 Gradle 插件）

---

## 四、常用命令与调用指南

### 1. 编译与打包 APK

在项目根目录下执行以下命令：

- **构建 Debug 测试包**：
  ```powershell
  .\gradlew.bat assembleDebug
  ```
  产物生成路径：`app\build\outputs\apk\debug\app-debug.apk`

- **构建 Release 正式包**：
  ```powershell
  .\gradlew.bat assembleRelease
  ```
  产物生成路径：`app\build\outputs\apk\release\app-release-unsigned.apk`

- **清理构建缓存**：
  ```powershell
  .\gradlew.bat clean
  ```

- **停止后台 Gradle Daemon 进程**（释放内存）：
  ```powershell
  .\gradlew.bat --stop
  ```

---

### 2. 设备连接与 ADB 调试

- **查看已连接的设备/模拟器**：
  ```powershell
  adb devices
  ```

- **安装 APK 到连接的手机或模拟器**（`-r` 表示覆盖安装）：
  ```powershell
  adb install -r app\build\outputs\apk\debug\app-debug.apk
  ```

- **启动应用的主 Activity**：
  ```powershell
  adb shell am start -n com.example.myandroidapp/.MainActivity
  ```

- **卸载应用**：
  ```powershell
  adb uninstall com.example.myandroidapp
  ```

- **查看应用日志**（过滤标签或包名）：
  ```powershell
  adb logcat -s MainActivity
  # 或查看崩溃日志
  adb logcat *:E
  ```

- **无线无线调试配对/连接**（Android 11+）：
  ```powershell
  adb pair <IP>:<PORT>
  adb connect <IP>:<PORT>
  ```

---

### 3. SDK 管理工具 (sdkmanager)

- **查看已安装与可更新的 SDK 组件**：
  ```powershell
  sdkmanager.bat --list
  ```

- **安装新版本的 Android 编译平台或工具**（例如 Android 15 / API 35）：
  ```powershell
  sdkmanager.bat "platforms;android-35" "build-tools;35.0.0"
  ```

- **自动同意并签署所有 SDK 协议许可**：
  ```powershell
  ("y`n" * 10) | sdkmanager.bat --licenses
  ```

---

### 4. 启动 Android Studio

- **从命令行唤起当前项目**：
  ```powershell
  Start-Process "D:\Android\Android Studio\bin\studio64.exe" "d:\Gemini\Android application development"
  ```
- **从桌面启动**：双击桌面的 `Android Studio` 快捷方式即可。

---

## 五、后续开发最佳实践指南

1. **添加页面 (Activity / Fragment)**：
   - 在 `app/src/main/java/com/example/myandroidapp/` 下创建新的 Kotlin 文件。
   - 在 `app/src/main/res/layout/` 下添加对应布局 XML。
   - 如新增 Activity，务必在 `AndroidManifest.xml` 中使用 `<activity android:name=".NewActivity" />` 注册。

2. **添加权限 (网络、定位、文件读写等)**：
   - 在 `app/src/main/AndroidManifest.xml` 的 `<manifest>` 根节点下声明：
     ```xml
     <uses-permission android:name="android.permission.INTERNET" />
     ```

3. **引入第三方开源库**：
   - 打开 `app/build.gradle.kts`，在 `dependencies { ... }` 闭包中追加依赖，例如：
     ```kotlin
     implementation("com.squareup.okhttp3:okhttp:4.12.0")
     implementation("com.google.code.gson:gson:2.10.1")
     ```
   - 保存后执行 `.\gradlew.bat build` 或在 Android Studio 中点击 **Sync Now**。

---

## 六、Git 版本控制与忽略规则

项目已完成 Git 初始化，主分支为 `main`，并配置了标准安全的 [.gitignore](file:///d:/Gemini/Android%20application%20development/.gitignore)：
- **自动忽略项**：编译产物（`build/`、`*.apk`）、本地配置（`local.properties`）、IDE 缓存（`.idea/`、`*.iml`）、敏感密钥（`*.jks`、`.env*`）。
- **常用 Git 操作**：
  ```powershell
  git status                  # 查看改动状态
  git diff                    # 查看未暂存的代码改动
  git add .                   # 暂存代码
  git commit -m "feat/fix: 提交说明" # 规范化提交
  ```
- **Android Studio 集成**：IDE 底部左侧已自动激活 **Git** 工具窗口，支持代码变更行颜色高亮（Gutter）、可视化 Diff 对比和一键 Commit / Rollback。

