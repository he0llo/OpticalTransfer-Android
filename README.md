# OpticalTransfer

![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?logo=jetpackcompose&logoColor=white)
![Protocol](https://img.shields.io/badge/Protocol-Wire_v3-58D5E8)
![Offline](https://img.shields.io/badge/Network-Zero_Permissions-34D399)

基于 **Decimen Optical Transfer（Wire v3）** 协议的原生 Android 光学文件与文本传输应用。

无需网络、无需配对、无需蓝牙——仅依靠**屏幕与摄像头**，通过系统化轮播喷泉码（Systematic-Carousel LT Fountain Code）驱动动态二维码流，实现空气隔离（Air-Gapped）的单向高速传输，并与 [decimen.app](https://decimen.app/)（v0.5.0+）网页端及其他 OpticalTransfer Android 设备 **100% 协议级互通**。

---

## 核心特性

- **系统级完全离线**
  - 清单未声明 `INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_WIFI_STATE` 或 `BLUETOOTH` 等任何网络权限。
  - 所有传递依赖注入的网络权限均通过 `tools:node="remove"` 显式剔除。
- **高速喷泉码光学通道**
  - 采用 Wire v3 22 字节小端帧头 + DCF2 容器 + 系统化轮播 LT 喷泉码（Systematic Sweep + Mid-Degree Repair）。
  - 无需握手、任意顺序恢复，丢帧只损失少量时间而不影响数据完整性。
  - 支持最高 `64 MB` 文件（智能 Gzip 压缩、防溢出流式解压）与 `4 MB` UTF-8 文本片段。
  - 交付前执行容器级 **FNV-1a** 与原始文件级 **SHA-256** 双重校验。
- **原生发送体验**
  - 支持文件选择、文本输入以及系统 `ACTION_SEND` 分享直达。
  - 顶部一键切换 **稳健远距 / 均衡推荐 / 极速近距** 三档预设，同时支持完整手动调参（帧率、帧载荷、ECC、1/2/4/6 多码交错布局、显示缩放）。
  - 点击二维码进入沉浸全屏，自动提亮至最大亮度并保持常亮，退出后自动恢复原始亮度。
  - 支持将当前流导出为无限循环 **APNG** 或编号 **PNG 序列 ZIP**（1-bit 调色板 PNG，兼容 FFmpeg 视频管线）。
- **原生接收体验**
  - 集成预编译 [`zxing-cpp`](https://github.com/zxing-cpp/zxing-cpp)（`3.2.2`）多核解码池，直接消费 CameraX Y-plane 与区域裁剪 `ALPHA_8` 位图。
  - 实时多码 AR 追踪角标、点击对焦、多镜头热切换（切换镜头不断流）。
  - 悬浮进度 HUD、实时诊断面板、8s/15s 无信号排障建议、Wire v3 版本兼容横幅。
  - 隐私「自动显示」开关（关闭后遮罩媒体与文本，音视频临时缓存按需写入并可一键清除）。
  - 内置图片双指缩放、Media3 本地音视频播放、文本一键复制、SAF 原名保存与系统分享。
- **Material Design 3 界面**
  - 默认启用 Material You 动态取色，支持深色 / 浅色 / 跟随系统切换。
  - 悬浮底部胶囊导航栏，具备 Spring 滑动高亮指示与方向感知页面切换动画。
  - 定制 **Photon Gate（光棱折跃门）** 自适应图标及 Android 13+ 单色主题图标。

---

## 默认发送档位

| 预设 | 每帧载荷 | 发送帧率 | 多码布局 | 适用场景 |
| :--- | :---: | :---: | :---: | :--- |
| **稳健远距** | `1465 B` | `24 fps` | 1 码 | 显示器远拍、光线一般或老旧设备 |
| **均衡推荐**（默认） | `1465 B` | `30 fps` | 1 码 | 日常跨设备传输，兼容与速度兼顾 |
| **极速近距** | `2953 B` | `60 fps` | 1 码 | 高刷屏幕手机近距离直拍 |

> 发送参数面板中还可自由组合 `[10, 15, 20, 24, 30, 55, 60] fps`、`[500, 1000, 1465, 1850, 2331, 2953] B`、`L/M/Q/H` 纠错及 `1 / 2 / 4 / 6` 码布局。

---

## 项目结构

```text
app/src/main/java/he/opticaltransfer/llo/
├── app/                   # 入口 Activity、Application 与悬浮胶囊导航
├── core/
│   ├── protocol/          # 纯 Kotlin：Wire v3 帧头、LT 喷泉码、DCF2 容器、进度与无信号状态机
│   ├── qr/                # Nayuki 二维码编码、网格光栅化、区域追踪与 zxing-cpp 解码池
│   ├── export/            # 1-bit 调色板 PNG、APNG 与 Store-Mode ZIP 流式导出器
│   ├── camera/            # CameraX 多镜头枚举、帧率/对焦控制与热切换
│   └── storage/           # DataStore 偏好、SAF 文件读写、FileProvider 与临时媒体缓存
├── feature/
│   ├── send/              # 发送页、参数面板与动画导出面板
│   ├── receive/           # 接收取景器、设置面板与 SHA-256 验证结果页
│   └── settings/          # 设置页与关于应用详情页
└── ui/
    ├── theme/             # Material 3 色彩、排版（tabular nums）、圆角与动效
    └── components/        # 悬浮胶囊栏、QR 光学舞台、AR 追踪角标、进度 HUD 与遥测网格
```

---

## 环境要求与构建

- **JDK**：21
- **Android Gradle Plugin**：9.3.3（`compileSdk 37` / `minSdk 24` / `targetSdk 36`）
- **Kotlin**：2.4.20
- **无需 NDK / CMake**（`zxing-cpp` 使用 Maven Central 预编译 AAR）

### 常用命令

```powershell
# 运行全套单元测试（含 Wire v3 黄金向量、喷泉码指纹与 300 KB 丢包往返测试）
.\gradlew.bat :app:testDebugUnitTest

# 运行 Android Lint 校验
.\gradlew.bat :app:lintDebug

# 构建 Debug 测试包
.\gradlew.bat :app:assembleDebug
```

---

## 协议与安全说明

- **协议版本**：`Wire v3` · `DCF2` · `Systematic-Carousel LT`（与 `decimen.app` v0.5.0+ 互通）。
- **无加密提示**：光学信道本身**不加密**，任何对准发送屏幕的摄像头均可读取内容；本应用提供的是**无网络链路**与**端到端完整性校验（FNV-1a + SHA-256）**，请勿在不可信环境中展示敏感信息。

---

## 作者与仓库

- **作者**：`he0llo`
- **仓库**：<https://github.com/he0llo/OpticalTransfer-Android>
