# 屏幕实时翻译 App（Android 优先）

把手机屏幕上出现的**英文、日文**内容自动翻译成**中文**，以**穿透触摸的悬浮气泡**显示在原文附近，不遮挡点击/滑动/输入等正常操作。

- 纯原生 Android：**Kotlin + Gradle（Kotlin DSL）**，无任何 HTML/H5 混合方案。
- 首选**无障碍服务**读取屏幕文本节点，文本节点不可用时用 **MediaProjection + ML Kit OCR** 兜底。
- 翻译引擎三选一：**设备端 ML Kit（默认，离线）** / Google 云翻译 / 离线词典（演示兜底）。

---

## 1. 功能清单

| 需求 | 实现方式 | 状态 |
|------|----------|------|
| 自动识别屏幕英文/日文 | 无障碍文本节点 + OCR 兜底 | ✅ |
| 翻译成中文，显示在原文附近 | 悬浮气泡（定位到原文 bounds） | ✅ |
| 不遮挡点击/滑动/输入 | 译文气泡窗口 `FLAG_NOT_TOUCHABLE` 完全穿透触摸 | ✅ |
| 半透明可拖动悬浮窗 | 控制球可拖动、气泡可调不透明度 | ✅ |
| 手动开关 / 暂停 | 主界面「开始/停止」+ 控制球单击暂停/继续 | ✅ |
| 翻译模式：全文/选区/仅悬浮 | 三种模式（RadioGroup 选择） | ✅ |
| 语言检测：英/日/中英混排/日英混排 | 文字系统启发式 + ML Kit 语言识别 | ✅ |
| 场景：网页/聊天/系统设置 | 无障碍覆盖；受限场景见 §7 | ✅ |
| 隐私：本地 vs 云端取舍 | 默认本地、云端需显式开启，见 §9 | ✅ |

---

## 2. 技术选型

| 模块 | 选型 | 理由 |
|------|------|------|
| 屏幕文本读取（首选） | **AccessibilityService（无障碍服务）** | 直接拿到 `AccessibilityNodeInfo.text` 与屏幕坐标，无需截屏、低延迟、低耗电，能覆盖大部分原生/WebView 文本 |
| 屏幕文本读取（兜底） | **MediaProjection + ImageReader + ML Kit Text Recognition v2** | 图片、游戏、视频、Canvas 自绘内容没有文本节点，只能靠 OCR |
| OCR | **ML Kit `text-recognition`（设备端）** | 离线、免费、速度快，支持拉丁/日文/中文混排 |
| 翻译（默认） | **ML Kit `translation`（设备端）** | 完全离线，屏幕内容不出设备；英→中直连，日→中走「日→英→中」两跳 |
| 翻译（可选） | **Google Cloud Translation v2** | 质量更高、语言对更全；但屏幕内容会出网 |
| 翻译（兜底） | 内置离线词典 | 无网/无 Key/模型未下载时的演示级兜底 |
| 语言检测 | 文字系统正则启发式 + **ML Kit `language-id`** | 日文含假名是可靠判据；纯拉丁→英文；再叠加设备端语言识别 |
| 缓存 | 内存 LRU（**不落盘**） | 减少重复翻译/流量，同时避免屏幕敏感文本写入磁盘 |
| 悬浮窗 | `TYPE_APPLICATION_OVERLAY` + `SYSTEM_ALERT_WINDOW` | Android 8.0+ 标准悬浮窗 |
| 常驻运行 | **前台服务**（Overlay + MediaProjection 两个 FGS） | 防止被系统回收；Android 14 需声明 FGS 类型 |
| 异步 | Kotlin 协程 + `kotlinx-coroutines-play-services` | 统一处理 ML Kit Task 与网络请求 |

---

## 3. 架构与数据流

```
┌───────────────┐   text + bounds    ┌────────────────────┐
│ 无障碍服务      │ ─────────────────▶│                    │
│ (文本节点首选)  │                    │   TranslationEngine │   ┌──────────────┐
└───────────────┘                    │   (编排单例)        │──▶│ 语言检测/分段  │
┌───────────────┐   bitmap           │   ·去重             │   └──────────────┘
│ CaptureService │ ─────────────────▶│   ·翻译             │        │
│ (MediaProjection│                    │   ·气泡渲染         │   ┌──────────────┐
│   OCR 兜底)     │                    │                    │──▶│  Translator   │
└───────────────┘                    └─────────┬──────────┘   │ (MLKit/云/词典)│
                                               │              └──────────────┘
                              ┌────────────────▼────────────┐
                              │ OverlayController           │
                              │  ·控制球窗口（可触摸）        │
                              │  ·译文气泡窗（穿透触摸）      │
                              │  ·选区翻译层（可触摸）        │
                              └─────────────────────────────┘
```

**单条文本处理流水线**：

1. 无障碍事件防抖 800ms → 提取可见文本节点（`text` + `getBoundsInScreen`）。
2. `LanguageDetector` 判断是否含英文/日文；`Segmenter` 按「文字系统」把混排切成片段。
3. 内存去重（相同原文 30s 内不重复翻译）。
4. 逐片段送 `Translator`（中文/标点片段原样保留）。
5. 合并译文 → `OverlayController` 按原文坐标定位气泡（优先原文下方，越界则上方）。

---

## 4. 工程结构

```
ScreenTranslator/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/
        │   ├── layout/activity_main.xml
        │   ├── values/{strings,colors,themes}.xml
        │   ├── drawable/{ic_app_icon,ic_translate}.xml
        │   └── xml/accessibility_service_config.xml
        └── java/com/screentranslate/
            ├── App.kt
            ├── MainActivity.kt
            ├── accessibility/ScreenReaderAccessibilityService.kt
            ├── service/{OverlayService,CaptureService}.kt
            ├── engine/TranslationEngine.kt
            ├── overlay/{OverlayController,ControlBallView,SelectionOverlayView}.kt
            ├── ocr/MlKitOcr.kt
            ├── capture/ScreenCaptureManager.kt
            ├── translate/{Translator,MlKitTranslator,GoogleCloudTranslator,OfflineDictionaryTranslator,CachingTranslator}.kt
            ├── detect/LanguageDetector.kt
            └── core/{AppContext,AppConstants,Language,Models,Segmenter,SettingsStore,Notifications}.kt
```

---

## 5. 编译运行

> 本仓库未内置 `gradle-wrapper.jar`（二进制文件）。用以下任一方式即可：

**方式 A（推荐）：Android Studio**

1. `File → Open` 选择 `ScreenTranslator/` 目录。
2. 等待 Gradle Sync（AS 会用自身 Gradle 版本；或按提示下载 8.2）。
3. 连接真机（模拟器无法真正截取第三方应用，且无障碍/悬浮窗体验不完整），Run。

**方式 B：命令行**

```bash
cd ScreenTranslator
gradle wrapper --gradle-version 8.2   # 首次生成 wrapper
./gradlew :app:assembleDebug
```

**首次运行需要开启 3 类权限**（主界面已做引导）：
1. 悬浮窗权限（`SYSTEM_ALERT_WINDOW`）；
2. 无障碍服务（在系统设置中开启「屏幕翻译」）；
3. 屏幕采集（仅 OCR 兜底/选区翻译需要，每次授权一次）。

> 首次使用 ML Kit 翻译会**下载语言模型**（数十 MB），之后完全离线。

---

## 6. Android 各版本权限差异

| 版本 | API | 关键差异 |
|------|-----|----------|
| 8.0 (Oreo) | 26 | `TYPE_APPLICATION_OVERLAY` 取代 `TYPE_PHONE`；通知必须走通知渠道；前台服务标准化 |
| 10 (Q) | 29 | 对悬浮窗权限的来源有更严限制；后台启动 MediaProjection 受限（本应用用前台服务规避） |
| 11 (R) | 30 | 包可见性；部分敏感 API 需额外声明 |
| 12 (S) | 31 | 从后台**启动前台服务受限**（需用户在前台交互触发，主界面点击启动满足要求） |
| 13 (T) | 33 | **POST_NOTIFICATIONS 运行时权限**（前台服务常驻通知不受其阻断，但普通通知受） |
| 14 (U) | 34 | **前台服务必须声明类型**（本应用用 `mediaProjection` + `specialUse`）；**MediaProjection 令牌一次授权只能用于一次采集会话**；每次采集需重新弹窗同意 |

---

## 7. 场景覆盖与系统限制

| 场景 | 无障碍 | OCR | 说明 |
|------|:---:|:---:|------|
| 网页（Chrome/内置 WebView） | ✅ | ✅ | 文本节点丰富，无障碍效果最好 |
| 聊天软件（微信/QQ/Telegram 等） | ✅ | ✅ | 文本节点可读；个别自绘聊天气泡需 OCR |
| 系统设置 / 应用内文字 | ✅ | ✅ | 无障碍可覆盖 |
| 图片、截图里的文字 | ❌ | ✅ | 无文本节点，只能 OCR |
| 游戏 / 视频字幕 / Canvas 自绘 | ❌ | ✅ | 只能 OCR，且帧率/延迟受限 |
| 支付、密码、银行类**安全输入/防截屏界面** | ⚠️ | ❌ | 系统标记 `FLAG_SECURE` 的界面**禁止截屏**，OCR 完全不可用；无障碍可能也拿不到明文（这也是系统刻意保护） |
| DRM 视频（Netflix 等） | ⚠️ | ❌ | 防截屏，OCR 不可用 |
| 系统通知栏 / 下拉栏 / 状态栏 | ❌ | ❌ | 属 SystemUI，已主动跳过（避免翻译无关系统元素） |

**结论**：文本节点路径覆盖最广；OCR 是必要的兜底，但受 `FLAG_SECURE` 与 DRM 硬限制，这是**系统安全机制，应用无法绕过，也不应绕过**。

---

## 8. 上架与合规风险

1. **无障碍服务是高危权限**：Google Play 对使用 AccessibilityService 的应用审查极严，要求**功能必须与无障碍强相关**，并在申请 `android.accessibilityservice` 时说明。纯“翻译截图/悬浮”用途可能被拒或下架。建议在 Play Console 提交 AccessibilityService 使用说明，并让用户明确知情同意。
2. **悬浮窗（SYSTEM_ALERT_WINDOW）**：属敏感权限，Play 要求有正当理由。本应用用于“在不离开当前应用时显示译文”，理由成立，但需在商店说明。
3. **MediaProjection**：每次授权都会显示系统级“开始录制/投射”提示，属于强感知能力；配合“静默后台抓屏”会被判定为间谍软件风险，务必**前台服务常驻通知**明示运行状态。
4. **组合风险**：无障碍 + 悬浮窗 + 截屏三者叠加，容易被误判为键盘记录/屏幕窃取类应用。缓解：默认本地处理、不落盘、明示通知、提供立即停止开关、隐私政策完整披露。
5. **目标 API 34 必须**：正确声明 FGS 类型，否则 Android 14 直接崩溃；`specialUse` 类型需填写 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`（已在 manifest 中声明）。

---

## 9. 隐私合规（本地处理 vs 云端翻译的取舍）

> 屏幕内容**天然高度敏感**（聊天、邮件、密码、支付信息可能同时出现）。本应用的设计原则是：**默认本地、最小化收集、绝不落盘、云端显式可选**。

| 维度 | 设备端（默认） | 云端（可选） |
|------|----------------|--------------|
| 屏幕文本去向 | 仅在本机内存流转，进程退出即清空 | 发送至 Google Cloud Translation 服务器 |
| 是否落盘 | ❌ 不持久化（缓存仅内存 LRU） | ❌ 本地仍不落盘 |
| 质量 | 通用文本尚可，专业/长句一般 | 更好、语言对更全 |
| 网络 | 首次下载模型后无需网络 | 每句都需网络 |
| 适用 | 默认，适合敏感场景 | 仅在用户明确知情并开启时 |

**本应用已做到的隐私保护**：
- 屏幕文本**不写 SharedPreferences/数据库/文件/日志**，只在内存中处理。
- 缓存用内存 LRU，进程结束即消失（`CachingTranslator`）。
- 云端后端默认关闭，切换为 `Google 云翻译` 才可能出网；`googleApiKey` 仅本地保存。
- 无障碍服务**只读不写**：不 `performAction`、不注入文本。
- 前台服务常驻通知，用户随时可停止。

**建议（生产化时）**：在首次开启时弹“隐私告知”勾选同意；提供“一键清空缓存/立即停止”；如需更强合规，可提供「本地完全离线模式」开关（强制禁用云端选项）。

---

## 10. iOS 可行性

**结论：iOS 上做“跨应用实时屏幕翻译悬浮层”基本不可行**，原因：

1. **无法读取其它 App 的屏幕内容**：iOS 没有 Android 无障碍服务这类能读取第三方应用 UI 文本的公开 API；App 间严格沙盒隔离。
2. **无法在其它 App 上覆盖悬浮窗**：iOS 没有 `SYSTEM_ALERT_WINDOW` 等价物，不能在其他应用之上绘制悬浮层。
3. **无法静默/周期截屏**：`UIScreen` 仅能截取**本应用自身**画面；系统级录屏（ReplayKit）需用户主动发起且不能程序化 OCR 他人界面。
4. 唯一可行的“屏幕翻译”只有系统内建能力或受限入口。

**iOS 替代方案**（降级目标）：
- **系统「翻译」App + Live Text（实况文本）**：相机对准屏幕，用系统内置识别+翻译（用户手动，非实时悬浮）。
- **截图 + 快捷指令**：截图 → 快捷指令自动 OCR（Live Text）→ 翻译 → 显示，半自动。
- **Safari 网页扩展**：仅限网页内翻译（类似系统“翻译网页”），覆盖范围窄。
- 结论：若需“跨应用实时悬浮翻译”，**Android 是唯一现实平台**；iOS 只能做网页/相机/截图等降级形态。

---

## 11. 已知限制与可优化方向

- **去重与气泡合并**：当前按“原文”去重，长列表滚动时会批量更新气泡，偶有闪烁；可加位置平滑过渡。
- **OCR 兜底轮询**：默认 4s 轮询抓帧，耗电较高；生产版可改为“无障碍无文本时触发 + 自适应节流”。
- **文本遍历**：节点遍历在主线程且设 3000 节点预算；复杂页面可移到后台线程并增加缓存。
- **翻译质量**：日→中为两跳中转，长句质量有限；可用云翻译或更强的本地模型提升。
- **选区交互**：当前为单矩形拖动+右下角缩放，可扩展为任意多边形/滚动静止后自动选区。

---

## 12. 免责声明

本项目仅用于**技术学习与个人辅助**。请勿用于窃取他人屏幕内容、绕过支付/DRM 等安全机制。上架应用商店前务必完成隐私政策、合规审查，并取得用户明确的知情同意。
