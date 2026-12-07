# CHANGELOG

## v2.4（2026-12-04）

地图初始点位 / 首页精简 / 自动回正 / 悬浮窗稳定 / 设置页。

### 修复
- 地图初始点位从大连理工大学改为长沙理工大学云塘校区（WGS 28.067918,112.99985）；仅在手机定位距校区 30 km 内时自动跟随。
- 首页删除玻璃徽章与「校园跑 · 云塘」副标题，hero 只保留标题与功能说明，右上角新增齿轮入口。
- 删除内置路线：移除首页与规划页的内置路线按钮、`RouteStore.defaultRoute`、`raw/csust_yuntang.kml`、`raw/three_km.kml`；空路线进入运行页改为提示后退出。
- 规划页原「内置路线」位置改为「自动回正」：有已画点时回到路线视野，无点时回到手机最后位置，取不到则保持在云塘校区。
- 悬浮窗固定宽度 238dp，里程/配速/用时/状态全部单行省略，窗口不再随文字变化抖动。

### 新增
- 设置页 `SettingsActivity`：右上角齿轮进入。
- `RootManager`：先用 `su -c id` 检测 root，确认后依次执行 `pm grant WRITE_SECURE_SETTINGS`、`appops set android:mock_location allow`、`settings put secure mock_location 1`、`setprop debug.sensors.mock 1`、`cmd sensor_privacy set-toggles 0`，返回成功命令数；未检测到 root 时回退开关，不执行任何命令。
- `ThemeManager`：六种强调色（蓝 #2563EB、青绿 #0F9D8A、天蓝 #0EA5E9、亮黄 #EAB308、浅紫 #8B5CF6、橘红 #F97316），运行期应用到状态栏、主按钮、地图折线、滑杆、Chip、提示胶囊与 hero 渐变；黄色主题自动用深色文字。
- 新增 `drawable/ic_settings.xml`、`layout/activity_settings.xml`；Manifest 注册 `SettingsActivity`。
- versionCode 6 / versionName 2.4。

## v2.3（2026-12-03）

六轴步态 / 随机曲线 / 悬浮窗 / 云塘校区。

### 新增
- `core/GaitSimulator.kt`：按步态相位生成三轴加速度/角速度。垂直方向有足底冲击尖峰（约 3–5 g）与摆动周期，水平方向有左右偏移；每 4–14 秒随机切换冲击强度（0.85–1.20）、步频系数（0.96–1.04）、步幅系数（0.97–1.03）与侧向偏置（±0.45），并输出「轻微提速 / 重心下沉 / 步幅放开 / 侧向修正 / 呼吸调整 / 稳定巡航」状态。
- `core/MotionSensors.kt`：读取手机真实加速度计与陀螺仪；加速度模长 EMA 过 11.2 m/s² 且间隔 >240 ms 记一步，步频 EMA 平滑、2.2 s 无步后衰减为 0。运行页可开启「跟随手机步频」，实测 ≥60 步/分且变化 >3 时通过 `ACTION_SET_CADENCE` 下发给服务。
- `OverlayController.kt` + `res/layout/overlay_window.xml`：`TYPE_APPLICATION_OVERLAY` 悬浮窗，可拖动，显示里程/配速/用时，支持暂停/继续、结束、关闭。
- `Route.nearestDistance`：把任意坐标投影到折线，返回累计里程；`Route.vertexTaper`：到最近顶点的 smoothstep 权重。
- 运行页步态卡：手机实测步频、跟随开关、垂直加速度（g）、角速度（°/s）、当前步态。
- 运行页「位置回正」按钮 + 自动偏离回正（>8 m）；地图每秒跟随模拟点。

### 变更
- `LocationMockService`：50 ms 步进、1 s 上报；在路线法向叠加连续随机曲线（横向 2.2 m + 0.9 m 双频、纵向 0.8 m、0.25 m GPS 噪声），途经点处偏移归零；新增 `ACTION_RESET` / `ACTION_SET_CADENCE` / `ACTION_SHOW_OVERLAY` / `ACTION_HIDE_OVERLAY`；`PARTIAL_WAKE_LOCK` 最长 6 h。
- `RunActivity`：重写为圆角地图卡 + 统计卡 + 步态卡 + 步频卡；新增悬浮窗开关、位置回正、真实传感器采集。
- 主题保持蓝色体系，新增 `bg_pill_glass`、`bg_overlay_*`、`bg_dot_live`；卡片 24–28dp 圆角。
- versionCode 5 / versionName 2.3。

### 修复
- 运行页广播接收器 `EXTRA_RESET` 默认值误写为 true，导致每次状态刷新都弹「已回正」；改为 false。
- 服务在 `addTestProvider` 失败时未先 `startForeground`；改为先 `startForeground`，失败再 `stopForeground` + `stopSelf`。
- 悬浮窗被拒时的广播缺少统计字段，会把界面数字清零；改为完整 `broadcastStatus` 并附 `EXTRA_OVERLAY_DENIED`。
- 通知在 Activity 销毁后重开进入空路线会崩溃；通知 `PendingIntent` 现在携带路线。

## v2.2（2026-12-03）

地图二次修复 / KML 导入 / 蓝色主题。

### 修复
- ArcGIS 瓦片在国内返回占位图，改用高德栅格底图（webrd01–04.is.autonavi.com，style=8，免 Key、国内直连）。
- 新增 `core/CoordTransform.kt` 做 WGS-84 ↔ GCJ-02 互转：路线与模拟定位全部保存/输出 WGS-84，只在画到地图和从地图取点时转换。

### 新增
- 规划页「导入 KML」：系统文件选择器读取 .kml，复用 `Route.fromKml` 解析 `<coordinates>`。
- 底部动作区改为两行两列。

### 变更
- 主题色由绿改蓝：主色 #2563EB、深蓝 #1D4ED8、亮蓝 #60A5FA；Hero 渐变改深蓝→蓝→天蓝；夜间主题同步。
- versionCode 4 / versionName 2.2。

## v2.1（2026-12-03）

地图修复 / 品牌更名。

### 修复
- 地图白屏：v2.0 用 osmdroid MAPNIK，国内网络加载不出瓦片。改用 ArcGIS World Street Map，新增 `core/TileSources.kt` 自定义瓦片源（z/y/x 顺序）。

### 变更
- 应用名称由 FakeRun 改为 run。
- 启动图标换为蓝色动漫头像，生成五档 `ic_launcher.png` 与 `ic_launcher_round.png`；移除原自适应图标与 webp。
- versionCode 3 / versionName 2.1。

## v2.0（2026-12-03）

基于 v0.1 原型重构，语言由 Java 迁移到 Kotlin，包名 `com.langqi.fakegps` 保持不变。

### 新增
- 内置地图：集成 osmdroid 6.1.20。
- `RouteMapActivity`：地图点选添加途经点、自动连线、实时总距离、撤销/清空/下一步。
- 人类步频模型 `core/CadenceEngine.kt`：速度 = (步频/60) × 步幅；叠加 150 s 周期、5% 幅度正弦漂移 + 高斯抖动；预设 走路 112·0.72、快走 126·0.82、慢跑 150·1.02、跑步 170·1.18、冲刺 188·1.38；滑杆步频 80–210、步幅 0.5–1.6 m。
- 全新运行页 `RunActivity`：实时地图轨迹 + 自身位置标记，显示距离/用时/配速/步数/当前速度，开始/暂停/结束。
- 前台服务重写 `LocationMockService`：50 ms 步进、约 1 s 上报；同时写 GPS 与 NETWORK 两个测试提供者；坐标叠加高斯噪声、随机精度、卫星数 extras。
- 首页 `MainActivity`：使用前准备清单、权限状态、入口。
- 文档：README / CHANGELOG / REPORT / LOGS。

### 变更
- 构建配置：AGP 8.6.0 + Kotlin 1.9.24 + Gradle 8.7，Java/Kotlin 目标 17；versionCode 2 / versionName 2.0。
- 权限：新增 INTERNET、ACCESS_NETWORK_STATE、POST_NOTIFICATIONS、FOREGROUND_SERVICE_LOCATION、WAKE_LOCK。
- 界面：Material3 深/浅色主题，新增 colors/themes/strings 与一整套矢量图标与圆角背景 drawable。

### 移除
- 旧 Java 类 `MainActivity.java` / `FakeGPSActivity.java` / `LocationMockService.java` 及旧布局 `activity_fake_gps.xml`。
- 必须先用 Google Earth 导出 KML 才能跑的限制。
