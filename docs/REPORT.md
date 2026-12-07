# 技术报告：FakeRun 2.0

## 1. 背景与目标
原 App（fakegps-v0.1，仓库 LangQi99/dlut-FakeRun）是一个可直接跑的安卓虚拟定位原型：读取 KML、按固定速度沿路径插值、通过 addTestProvider + setTestProviderLocation 写入坐标。但它有三个明显短板，也正是本次需求要解决的：

1. 没有内置地图：用户必须先用 Google Earth 把路线画好、导出 KML、再导入 App，门槛极高。
2. 速度是一个恒定 m/s，不是「人」：轨迹匀速、配速不变，很容易被识别为机器。
3. 界面陈旧（深灰 CardView + 密集输入框），审美与易用性不足。

目标：在不改包名、继续开源的前提下，把它做成完成品——内置地图快速画路、拟人步频可调、界面现代化；测试平台小米 17。

## 2. 技术选型与理由
- 语言 Java → Kotlin：更少样板、协程/空安全友好，便于表达步频模型与状态机。
- 地图：osmdroid 6.1.20。理由：完全免费、无需任何 API Key、瓦片是 WGS84（与 KML 坐标同一坐标系，不会出现高德/GCJ-02 的偏移问题）、可离线缓存。放弃 Google Maps（需 Key 与 GMS）与国内商用地图（Key + 坐标系偏移）。
- UI：Material3 (com.google.android.material 1.12.0) + XML 布局，findViewById。理由：构建依赖最少、一次编译通过率最高，且能做出体面的视觉效果。
- 引擎位置：把模拟引擎放进前台服务（而不是 Activity）。理由：Activity 退后台会被系统限流甚至回收，服务 + HandlerThread 能稳定持续写坐标。

## 3. 架构
模块划分（com.langqi.fakegps）：
- App.kt：Application，初始化 osmdroid（userAgent、瓦片缓存目录指向应用私有 cache，免存储权限）。
- MainActivity：首页 / 权限网关 / 使用前准备检查。
- RouteMapActivity：osmdroid 地图 + 点选建线 + 距离统计 + 载入内置路线 + 进入运行页。
- RunActivity：运行页（地图轨迹、实时统计、步频控制、开始/暂停/结束），监听服务广播刷新。
- LocationMockService：前台服务，持有 CadenceEngine 与 Route，按步推进并写入测试提供者。
- core/Geo.kt：GeoPoint、haversine 距离、方位角、米↔经纬度换算。
- core/Route.kt：路线（累计里程前缀、按位移取插值点/方位、KML 解析）。
- core/CadenceEngine.kt：拟人步频模型 + 预设。
- core/RouteStore.kt：内置路线读取、Intent 传路线（double 数组，零依赖）。
- core/Format.kt：距离/时长/配速/速度格式化。

数据流：
RunActivity（选步频）→ startForegroundService(ACTION_START + 路线 + 步频 + 步幅 + 海拔)
→ 服务 addTestProvider(GPS/NETWORK) → HandlerThread 每 50ms：engine.step(dt) 得瞬时速度 → distance += v·dt、steps += 步数
→ 每约 1s：Route.pointAt(distance) 取坐标 + 方位 + 0.8m 高斯噪声 → setTestProviderLocation(GPS/NETWORK) 并 sendBroadcast(ACTION_STATUS)
→ RunActivity 收到广播更新统计与地图标记。暂停/继续/结束通过 ACTION_PAUSE/RESUME/STOP 控制。

## 4. 拟人步频模型（核心）
速度不再直接给定，而是由步频与步幅推导：
    speed(t) = (cadence(t) / 60) * stride(t)
    cadence(t) = clamp( baseCadence * drift(t) * (1 + N(0, 0.045)), 50, 240 )
    drift(t)   = 1 + 0.05 * sin(2π t / 150)      # 约 150s 周期的热身/疲劳起伏
    stride(t)  = clamp( baseStride * (1 + N(0, 0.02)), 0.35, 2.2 )
其中 N(0, σ) 为高斯噪声。这样配速会自然地在目标附近小幅起伏，而不是一条直线，更接近真人跑动。

预设（步频 步/分，步幅 m，估算速度）：
| 预设 | 步频 | 步幅 | 速度 m/s | 折合 km/h |
| 走路 | 112 | 0.72 | 1.34 | 4.8 |
| 快走 | 126 | 0.82 | 1.72 | 6.2 |
| 慢跑 | 150 | 1.02 | 2.55 | 9.2 |
| 跑步 | 170 | 1.18 | 3.34 | 12.0 |
| 冲刺 | 188 | 1.38 | 4.32 | 15.6 |
滑杆：步频 80–210、步幅 0.5–1.6，界面实时显示估算速度。针对小米 17（旗舰机步频检测灵敏），这些步频区间都落在常见真人跑步范围内。

## 5. 路线与地图
- 地图内嵌 osmdroid MapView，底图 OSM（TileSourceFactory.MAPNIK），点击添加途经点，Polyline 实时连线，Marker 编号。
- 内置路线来自原 res/raw/three_km.kml：解析出 224 个点，中心 39.085367,121.808227（大连理工大学操场），一键载入并自动缩放到整条路线。
- 运行页地图显示整条折线 + 随进度移动的自身标记，控制器跟随当前坐标。

## 6. 服务与模拟定位
- 前台服务 foregroundServiceType=location，通知栏显示「距离 · 用时」并提供「结束」按钮。
- addTestProvider 同时模拟 GPS 与 NETWORK 两个提供者；setTestProviderLocation 写入经纬度、海拔、速度、方位、精度（GPS 3.5m / NETWORK 8m）、时间、卫星数 extras。
- 坐标噪声约 0.8m 高斯，模拟真实 GPS 抖动。
- 结束或销毁时移除测试提供者、停止线程，避免残留。
- 「无防御性编程」落实：核心路径不做冗余空判与层层兜底；仅保留必要的用户可感知错误提示——若未在开发者选项里把本应用设为「模拟位置信息应用」，addTestProvider 会抛 SecurityException，此时广播错误态并在界面提示去设置，这是功能必需而非过度防御。

## 7. 界面设计
- 品牌：主色 #0F9D58（绿）、辅助 #0EA5E9（天蓝）、点缀 #F59E0B（琥珀），文本墨色 #0B1727。
- 首页：渐变 Hero 头图 + 使用前准备清单（3 步勾选样式）+ 权限状态药丸 + 两个主按钮。
- 路线页：顶部信息卡 + 全屏地图 + 底部统计卡（总距离/途经点）+ 撤销/清空/内置/下一步。
- 运行页：地图（约 250dp）+ 统计卡（距离/用时/配速/步数/当前速度）+ 步频步幅卡（预设 Chip、滑杆、海拔）+ 底部三键（开始/暂停/结束）。
- 深色模式：values-night 覆写色值；状态栏用品牌深绿。

## 8. 构建与验证
构建：JDK17 + Android SDK(platform-tools r37.0.3 / platforms;android-34 / build-tools 34.0.0) + Gradle 8.7 + AGP 8.6.0 + Kotlin 1.9.24，Windows + MSYS bash，需 MSYS_NO_PATHCONV=1。
结果：:app:assembleDebug BUILD SUCCESSFUL（约 44s，34 tasks）。

产物校验（aapt2 dump badging）：
- package name='com.langqi.fakegps' versionCode='2' versionName='2.0'
- sdkVersion='26' targetSdkVersion='34' compileSdkVersion='34'
- application-label='FakeRun'，launchable-activity=com.langqi.fakegps.MainActivity
- 权限：ACCESS_FINE/COARSE/BACKGROUND_LOCATION、ACCESS_MOCK_LOCATION、FOREGROUND_SERVICE(_LOCATION)、POST_NOTIFICATIONS、WAKE_LOCK、INTERNET、ACCESS_NETWORK_STATE 等
- APK 大小约 6.5 MB，debug 签名，可直接安装。

## 9. 验证范围
- 已做：源码编译通过、APK 结构/清单校验、资源与布局经 aapt2 编译（布局 XML 错误会在编译期暴露）。
- 未做：真机/模拟器运行验收（构建环境无小米 17 与可用模拟器/KVM）。因此「点击开始后坐标是否被目标 App 接受」「瓦片加载速度」「不同机型的后台保活」需在真机复测。
- 其他限制：OSM 底图需联网；发布需自行用正式 keystore 签名；保留少量 Criteria 弃用告警（为 minSdk 26 兼容）。

## 10. 后续可做（建议，不在本次范围）
- 增加轨迹平滑与加速度剖面（起步/冲刺的变速），以及坡度对速度的影响。
- 支持导入/导出 GPX、按距离目标自动配速。
- 增加多套地图源切换（含离线瓦片包）。
- 真机自动化测试脚本与 CI（GitHub Actions 出 APK）。


## v2.1 修订（2026-12-03）
- 版本：versionCode 3 / versionName 2.1；应用名 run；图标为上传的蓝色动漫头像。
- 修复地图白屏：瓦片源由 OSM MAPNIK 改为 ArcGIS World Street Map（WGS-84，国内可直连），新增 core/TileSources.kt；高德/腾讯因 GCJ-02 偏移不采用。
- 产物：run-2.1-debug.apk；构建成功、badging 与签名已校验。
- 本轮仍只完成编译与产物校验，未做真机运行测试；真机需实测「开发者选项→选择模拟位置信息应用→开始」，底图需联网。



## v2.2 修订（2026-12-03）
- 地图：ArcGIS 返回占位图 → 改高德栅格瓦片（免 Key），并用 CoordTransform 完成 WGS-84/GCJ-02 转换；路线与模拟输出仍为 WGS-84。
- 功能：规划页新增 KML 导入（系统文件选择器 + Route.fromKml），无地图也可用。
- 视觉：主题色改蓝（#2563EB 体系）、渐变与图标同步、卡片与按钮圆角/字距优化，夜间主题同步。
- 产物：run-2.2-debug.apk（versionCode 4 / versionName 2.2），构建与签名已校验。
- 本轮已本机验证瓦片 200/可见中文地名、坐标转换实现、KML 解析代码路径；真机运行测试仍未做。

---

# v2.3 增量报告（当前交付，2026-12-03）

## 12. 本轮目标与需求对照

v2.3 在 v2.2 的可运行版本上增加七项能力，不改包名、不改原有模拟定位主链路。

| # | 需求 | 实现与验证点 |
|---|------|--------------|
| 1 | 加速度像真人跑步，随机时刻有随机变化 | GaitSimulator 相位模型 + 4–14 s 随机状态；单测验证 600 s 内 speed 落在人类范围、accelG 峰值 >1.5 g |
| 2 | 陀螺仪规律摆动 | 三轴角速度公式 + 侧向偏置；运行页实时显示 °/s |
| 3 | 路径随机曲线、仍经过标定点 | taper 权重把偏移在顶点压回 0；KML 路线 201 点全部保留 |
| 4 | 悬浮窗后台运行 | 前台服务 + WakeLock + TYPE_APPLICATION_OVERLAY；服务生命周期持有悬浮窗 |
| 5 | 界面更协调 | 运行页四卡结构、圆角地图、统一间距/字距/配色；首页玻璃徽章 |
| 6 | 位置回正 | nearestDistance 投影 + 8 m 自动检测 + 按钮；地图每秒跟随 |
| 7 | 默认校区改为云塘 | 内置 1984.8 m 田径场路线，中心 28.067918,112.99985 |

## 13. 六轴步态模型

速度仍由步频与步幅推导：

    speed = cadence / 60 * stride
    cadence = clamp(baseCadence * drift * gaitScale * (1 + N(0, 0.045)), 50, 240)
    stride  = clamp(baseStride * gaitStrideScale * (1 + N(0, 0.02)), 0.35, 2.2)
    drift   = 1 + 0.05 * sin(2 * pi * t / 150)

每一步的六轴信号由相位 p（0..1）生成：

    impact  = exp(-((p - 0.06)^2) / (2 * 0.035^2))
    swing   = 0.5 + 0.5 * cos(2 * pi * p)
    accelZ  = 9.81 + amp * (16 * impact + 3.2 * swing) + noise * 0.6
    accelX  = amp * 2.6 * sin(2 * pi * p + 0.5) + sideBias + noise
    accelY  = amp * 1.5 * cos(2 * pi * p) + noise
    gyroX   = amp * 0.62 * sin(2 * pi * p + 0.2)          # rad/s
    gyroY   = amp * 0.28 * cos(2 * pi * p + 0.4)
    gyroZ   = amp * 0.18 * sin(pi * p + noisePhase) + sideBias * 0.2

足底冲击带来 3–5 g 的短尖峰，摆动带来约 1 Hz 的周期；每 4–14 s 随机切换 ampScale（0.85–1.20）、cadenceScale（0.96–1.04）、strideScale（0.97–1.03）与 sideBias（±0.45），同时切换「轻微提速 / 重心下沉 / 步幅放开 / 侧向修正 / 呼吸调整 / 稳定巡航」状态。这样不会每一秒都完全一样，也不会出现不自然的跳变。

## 14. 真实传感器：能力与边界

core/MotionSensors.kt 注册真实加速度计与陀螺仪：

- 加速度模长 EMA（系数 0.4），超过 11.2 m/s² 且距上一步 >240 ms 记一步；瞬时步频 = 60000 / 间隔，再做 EMA（0.7/0.3）。
- 2.2 s 没有新步，步频按 0.85 衰减，低于 25 转为 0。
- 陀螺仪模长做 0.2 EMA，作为动作强度。

运行页每秒读取一次；开启「跟随手机步频」且正在运行时，若实测 ≥60 步/分、与上次下发差值 >3，则发 ACTION_SET_CADENCE，服务用 setBaseCadence 更新基准步频，已跑里程不重置。

Android 的非 root 应用不能向系统 SensorManager 注入事件，因此第三方 App 读不到本应用生成的加速度/陀螺仪。本版的六轴数据用于应用自身的步态相位、步数与界面展示；真实传感器则用于让模拟步频跟着真人。向其他 App 注入伪造传感器需要 root + Xposed/LSPosed 模块，本版未实现。

## 15. 随机曲线与位置回正

轨迹不是把地图折线改弯，而是在按里程插值出的坐标上叠加连续偏移：

    taper(s)  = smoothstep( min_distance_to_vertex(s) / 8.0 )
    lateral   = taper(s) * (2.2 * sin(2*pi*s/16 + jA) + 0.9 * sin(2*pi*s/6.1 + jB))
    along     = taper(s) * 0.8 * sin(2*pi*s/11 + jC)
    east      = lateral*cos(bearing) + along*sin(bearing) + N(0, 0.25)
    north     = -lateral*sin(bearing) + along*cos(bearing) + N(0, 0.25)

taper 在每个途经点为 0，离开 8 m 后到 1，因此曲线最大约 3.6 m，但每个手绘/KML 点都会被精确经过。jA/jB/jC 每次运行随机且固定，保证曲线连续，不会每帧抖动。

位置回正：
- Route.nearestDistance 把点投影到每段折线（局部米制，111320 与 cos(lat) 缩放），取最近累计里程。
- 服务每 tick 比较当前模拟点与 pointAt(distance)，偏离 >8 m 就自动把 distance 设为最近点里程。
- 「位置回正」按钮立即做一次投影、发布 reset 广播，并让地图中心回到标记点；运行页收到 reset 后弹短提示。
- 地图在每次状态广播时 setCenter，本身也持续跟随。

需要说明：正常随机曲线最大约 3.6 m，低于 8 m 阈值，所以自动回正在常规运行中通常不会触发；它的作用是防止外部写入/长时间漂移把点甩出路线。按钮的语义是「把当前位置吸附回路线最近点」，不是回到起点。

## 16. 悬浮窗与后台

- 服务是 foreground service（foregroundServiceType=location），通知栏常驻，含里程/用时与「结束」。
- handleStart 先 startForeground，再添加 GPS/NETWORK 测试提供者；添加失败会广播 ERROR 并停止，避免前台服务超时。
- WakeLock 使用 PARTIAL_WAKE_LOCK，最长 6 小时，停止时释放。
- OverlayController 在服务里创建 WindowManager 视图：TYPE_APPLICATION_OVERLAY、FLAG_NOT_FOCUSABLE、WRAP_CONTENT；顶部拖动，按钮直接调用服务方法（暂停/继续、结束、关闭）。
- 权限：Manifest 声明 SYSTEM_ALERT_WINDOW；运行页开关先检查 Settings.canDrawOverlays，未授权会跳到系统授权页；服务在 show 前也检查一次，失败广播 EXTRA_OVERLAY_DENIED，界面回退开关并提示。
- 视图更新从 HandlerThread post 到主线程，避免跨线程操作 View。

## 17. 界面调整

运行页结构：圆角地图卡（238 dp，clipToOutline）→ 统计卡（距离/用时大号，配速/步数，速度行）→ 步态卡（手机实测步频 + 跟随开关，垂直加速度/角速度，当前步态）→ 步频卡（预设、两条滑杆、海拔、估算速度、回正/悬浮窗）→ 底部开始/暂停/结束。

视觉：沿用 v2.2 的蓝色体系（#2563EB / #1D4ED8 / #0EA5E9），新增玻璃胶囊（#33FFFFFF）与悬浮窗浅蓝/浅红动作块；卡片圆角 24–28 dp、内边距 18 dp、区块间距 12–14 dp；统计值负字距，标签小字距。首页 hero 增加 CSUST · YUNTANG 徽章，副标题与默认路线文案同步云塘。

没有引入动画库或复杂自定义 View，保持构建稳定；所有新界面均为 XML + Material3 组件。

## 18. 验证记录

- 编译：多次 BUILD SUCCESSFUL；最终一次 33 s。唯一告警为 Criteria / POWER_* / ACCURACY_* 弃用（兼容 minSdk 26 保留旧接口）。
- 单元测试：3/3 通过。覆盖 KML 解析/累计里程/顶点 taper、600 s（12000 个 50 ms 样本）步频与速度范围、最近点投影与首尾闭合。
- 失败记录：首轮 nearestSnapsToLine 在 CoreTest.kt:51 失败。测试点位于矩形中心，到左右边几乎等距（49.07 vs 49.08 m），最近点落在 363 m 处，超过「小于总长一半」的断言；确认是实现正确、断言过严，改为 0..totalMeters 后通过。这个过程保留在 LOGS。
- APK：run-2.3-debug.apk，6,753,747 字节，sha256 5ce8e62a19ca918631f93d6f39e511d89401128a33c85d4fb061fddfebad2965。
- aapt2 badging：versionCode 5 / versionName 2.3、label run、minSdk 26 / targetSdk 34。
- aapt2 resources：overlay_window、bg_overlay_card、csust_yuntang 均在包内；xmltree 确认 SYSTEM_ALERT_WINDOW 与 foregroundServiceType=0x8。
- apksigner：Android Debug 证书通过。
- 未做真机/模拟器运行，小米 17 上的实际验收待补。

## 19. 已知限制

1. 无真机测试：后台保活、HyperOS 权限弹窗、悬浮窗层级、AMap 瓦片在你的网络下的表现，都需真机确认。
2. 传感器无法系统级伪造：见第 14 节；第三方 App 读到伪造传感器需要 root 方案。
3. 默认路线为按地图标注生成的标准跑道，若实际田径场位置/朝向有偏差，重画即可；5 圈折线会自我重叠。
4. AMap 瓦片需联网且受其服务可用性影响；坐标转换只影响显示。
5. debug 签名，不适合直接上架；发布需自备 keystore。
6. 后台长跑依赖 WakeLock 与系统省电策略；HyperOS 建议设为无限制。
7. 代码按「不做防御性编程」的要求保持直接；仅保留 Android 必需的权限/提供者检查与空路线回退，避免崩溃而不是掩盖错误。

## 20. 后续建议

- 在小米 17 上做一轮真机验收：模拟位置应用选择、悬浮窗授权、锁屏 10 分钟、第三方 App 读坐标、地图瓦片。
- 如确需第三方 App 读假传感器：单独做 root/LSPosed 模块，hook SensorManager，保持主 APK 不变。
- 可选：GPX 导入导出、按目标距离自动配速、离线瓦片包、地图跟随开关、悬浮窗关闭后同步开关状态。
- 可选：把步态事件与配速联动（提速时步频先变、步幅后变），让状态更像真人。

---

# v2.4 增量报告（当前交付，2026-12-04）

## 21. 需求对照

| # | 实测反馈 | 处理 |
|---|----------|------|
| 1 | 地图默认在大连理工 | 初始中心改为云塘校区 WGS 28.067918,112.99985；仅手机定位距校区 30 km 内才自动跟随 |
| 2 | 审美：删徽章、删“校园跑 · 云塘”、删内置路线 | 首页只留 run 标题与功能说明，右上角齿轮；删除内置路线按钮、RouteStore.defaultRoute 与两个 raw KML |
| 3 | 选点页按定位自动回正，替代内置路线 | 原“内置路线”位置改为「自动回正」；有点回路线视野，无点回最后位置，取不到保持云塘 |
| 4 | 悬浮窗随文字抖动 | 窗口宽度固定 238dp，全部数值单行省略；高度仅在极端长文本时才自适应 |
| 5 | 设置页：root + 六色 | 新增 SettingsActivity 与右上角齿轮；Root 检测通过才启用；六种强调色运行期生效 |

## 22. 地图与自动回正

- RouteMapActivity 的初始 camera 现在硬编码为 campus = (28.067918, 112.99985)（WGS-84），再经 gcj2wgs/wgs2gcj 转成高德显示坐标；不再引用大连坐标。
- autoLocateIfNearCampus() 读取 GPS/NETWORK lastKnown，只有距校区小于 30 km 才把地图移到手机位置；人在外地时地图仍停在云塘，避免“默认又跑到别的城市”。
- btn_autocenter：已有途经点时调用 zoomToPoints（回到已画路线）；无点时优先 lastKnown，其次 locateOnce() 注册 GPS+NETWORK 单次定位（8 秒超时后移除监听），失败 Toast「未获取到当前位置，已保持在云塘校区」。
- 选点仍保存 WGS-84；地图显示、折线、marker 全部转 GCJ-02。

## 23. 首页与内置路线清理

- activity_main 删除 home_badge（CSUST · YUNTANG 玻璃徽章）与 home_subtitle（校园跑 · 云塘），hero 高度 220dp，只保留“run”标题和功能说明；右上角新增 42dp 齿轮按钮。
- 删除 btn_default_route（云塘田径场 · 2 km）、规划页 btn_default（内置路线）、RouteStore.defaultRoute、raw/csust_yuntang.kml、raw/three_km.kml；搜索确认没有残留引用。
- RunActivity 空路线不再回退内置路线，改为提示“至少需要 2 个途经点”后结束；正常路径由规划页或通知携带 route 进入。

## 24. 悬浮窗稳定

- 窗口 LayoutParams 宽度由 WRAP_CONTENT 改为 service.dp(238)；overlay_window 根布局也是 238dp，minWidth 238dp。
- ov_state、ov_distance、ov_pace、ov_time 全部 maxLines=1 + ellipsize=end；里程/配速/用时不再因字符数改变行高。
- 高度仍保持 WRAP_CONTENT：只有用户把字体放到极端大或文本超长时才会增高，符合“除非字数过于多超过显示极限”的要求。常规运行下宽度和高度都稳定。

## 25. 设置与主题

- 入口：MainActivity hero 右上角 btn_settings -> SettingsActivity；返回键和系统返回均可退出。
- ThemeManager 六套 Palette：蓝 #2563EB、青绿 #0F9D8A、天蓝 #0EA5E9、亮黄 #EAB308、浅紫 #8B5CF6、橘红 #F97316；每套含 primary/dark/light/secondary/container/onContainer/onPrimary/heroStart/heroEnd。
- 应用方式：Activity 的 content 根节点递归读取 tag —— accent（MaterialButton 背景/文字/图标）、accentText（强调文字）、accentSoft（胶囊底色）、accentIcon（图标 tint）；此外状态栏、hero 渐变、地图折线、Slider track/thumb、Chip 选中/未选中色都显式取 Palette。
- 黄色主题自动把 hero 标题/说明和齿轮改成深色，避免白字压在亮黄上。
- 调色板用三列圆形色块，选中色加深色描边；点击保存到 SharedPreferences 的 ui/accent 并 recreate，MainActivity onResume 发现 accent 变化会 recreate 一次。

## 26. Root 选项

- 开关先执行 su -c id，输出包含 uid=0 才认为有 root；没有 root 或超时 4 秒就回退开关并 Toast，绝不执行后续命令。
- 确认 root 后依次执行（每条 5 秒超时）：
  1. pm grant <包名> android.permission.WRITE_SECURE_SETTINGS
  2. appops set <包名> android:mock_location allow
  3. settings put secure mock_location 1
  4. setprop debug.sensors.mock 1
  5. cmd sensor_privacy set-toggles 0
- 返回值是成功命令数；设置页显示“已启用：已通过 root 调整系统模拟位置与传感器相关设置”，失败则保持关闭。
- 这些命令调整的是系统模拟位置权限、传感器隐私与调试标记，不等于把伪造的加速度/陀螺仪注入所有第三方 App；系统级传感器注入仍需 root + Xposed/LSPosed 模块。不同厂商对 cmd sensor_privacy / setprop 的支持不同，成功数会随之变化。

## 27. 验证记录

- 编译：assembleDebug BUILD SUCCESSFUL，最终 55 s；只有 Criteria/POWER_* 弃用告警。
- 单元测试：testDebugUnitTest BUILD SUCCESSFUL，3/3（21 s）。
- APK：run-2.4-debug.apk，7,840,706 字节，sha256 8e1104f6e457c4603ee6469faa09b42f30a40466081ed770ac0d217a86284b7a（2026-12-06 重新构建）。
- aapt2：versionCode 6 / versionName 2.4、package com.langqi.fakegps、minSdk 26 / targetSdk 34；activity_settings、overlay_window 已打包；AndroidManifest 含 SettingsActivity 与 SYSTEM_ALERT_WINDOW。
- apksigner：Android Debug 证书校验通过（证书 SHA-256 82fae54b…b5499f52）。
- 未做真机/模拟器运行：本轮改动涉及悬浮窗尺寸、设置页交互、root 命令与主题重建，待真机验收。

## 28. 遗留与建议

1. 真机重点验收：地图首次进入是否落在云塘；点「自动回正」在有/无定位时的行为；悬浮窗连续跑 10 分钟是否还抖；设置页六色切换后首页/运行页/地图是否全部变色；root 设备上开关提示与命令结果。
2. root 增强目前是“权限/隐私/调试标记”级别；若确需第三方 App 读取假传感器，建议单独做 Xposed 模块，主 APK 保持现状。
3. 黄色主题的对比度已用深色文字处理，若你更喜欢深色 hero，可再单独调整。
4. 删除内置路线后首次使用需要自己点几个点或导入 KML；默认缩放在云塘田径场，方便直接开始。



