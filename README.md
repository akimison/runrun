[README.md](https://github.com/user-attachments/files/35985225/README.md)[Uploading # run

安卓虚拟定位 App：在地图上手绘路线或导入 KML，按拟人步频沿路线推进位置，支持悬浮窗后台运行。

- 包名 `com.langqi.fakegps`，应用名 run
- 当前版本 2.4（versionCode 6），minSdk 26 / targetSdk 34
- Kotlin，AGP 8.6.0 + Gradle 8.7 + JDK 17

## 功能

| 模块 | 说明 |
|---|---|
| 路线规划 | 高德栅格底图（免 Key）上点选途经点自动连线，实时显示总距离与点数；撤销、清空、自动回正、导入 KML |
| 步频模型 | 速度 = 步频 × 步幅；预设 走路 / 快走 / 慢跑 / 跑步 / 冲刺；滑杆步频 80–210、步幅 0.5–1.6 m；叠加 150 s 周期 5% 漂移与高斯抖动 |
| 六轴步态 | 按步态相位生成三轴加速度（足底冲击尖峰约 3–5 g）与三轴角速度；每 4–14 s 随机切换强度、步频、步幅、侧向偏移与状态名 |
| 真实传感器 | 读取手机加速度计/陀螺仪估计实测步频，可开启「跟随」让模拟步频跟着真人 |
| 随机曲线轨迹 | 在路线法向叠加连续随机偏移（横向 2.2 m + 0.9 m、纵向 0.8 m、0.25 m GPS 噪声），途经点处偏移归零 |
| 位置回正 | 偏离路线超过 8 m 自动吸附回最近点；也可手动点「位置回正」 |
| 后台运行 | 前台服务 + WakeLock + 通知栏；悬浮窗显示里程/配速/用时，可暂停、继续、结束 |
| 设置 | Root 系统增强开关（检测到 root 才执行系统级调整）；六种强调色运行期切换 |

坐标：路线与模拟输出全程 WGS-84，只在绘制到底图和从底图取点时用 `CoordTransform` 转 GCJ-02。

## 安装与使用

1. 编译或取 `app-debug.apk`，传到手机安装（允许「安装未知应用」）。
2. 打开开发者选项：设置 → 我的设备 → 全部参数 → 连点版本号 7 次（不同机型入口略有差异）。
3. 开发者选项 →「选择模拟位置信息应用」→ 选中 run。
4. 打开 run，授予位置与通知权限；需要悬浮窗时再授予「显示在其他应用上层」。
5. 首页点「在地图上规划路线」：在地图上点选至少 2 个途经点，或点「导入 KML」选 .kml 文件。
6. 点「下一步：设置步频」进入运行页：选预设或拖滑杆，需要后台看数据就打开「悬浮窗」。
7. 点「开始」。通知栏可看进度并结束；「位置回正」把模拟点拉回路线最近点。

首次进入规划页时地图中心在长沙理工大学云塘校区；手机定位在 30 km 内时自动跟到当前位置。

## 构建

需要 JDK 17、Android SDK（platform 34、build-tools 34.0.0）、Gradle 8.7（Wrapper 已附）。

    ./gradlew :app:assembleDebug        # 产物 app/build/outputs/apk/debug/app-debug.apk
    ./gradlew :app:testDebugUnitTest    # 单元测试

Windows + MSYS / Git Bash 下路径含空格时加 `MSYS_NO_PATHCONV=1`。

## 源码结构

    app/src/main/java/com/langqi/fakegps/
      App.kt                     Application，osmdroid 初始化
      MainActivity.kt            首页：准备清单、权限、入口
      RouteMapActivity.kt        规划页：点选、撤销/清空、自动回正、KML 导入
      RunActivity.kt             运行页：统计、步态、步频、悬浮窗、回正
      SettingsActivity.kt        设置页：Root 增强、强调色
      LocationMockService.kt     前台服务：步进、随机曲线、回正、广播
      OverlayController.kt       悬浮窗
      RootManager.kt             root 检测与系统设置调整
      ThemeManager.kt            六套强调色调色板
      core/
        CadenceEngine.kt         步频/步幅/速度、漂移、抖动、预设
        GaitSimulator.kt         六轴步态信号
        MotionSensors.kt         真实传感器步频估计
        Route.kt                 累计里程、插值、方位、KML 解析、最近点投影
        RouteStore.kt            Intent 传路线
        CoordTransform.kt        WGS-84 ↔ GCJ-02
        TileSources.kt           高德瓦片源
        Geo.kt / Format.kt       几何与格式化

## 版本

见 [CHANGELOG.md](CHANGELOG.md)。当前 2.4：设置页（Root 增强 + 六种强调色）、规划页「自动回正」、悬浮窗固定宽度、地图初始落在云塘校区、移除内置路线。

## 上游

基于 [LangQi99/dlut-FakeRun](https://github.com/LangQi99/dlut-FakeRun) 的 v0.1 原型继续开发，包名保持不变。
README.md…]()
