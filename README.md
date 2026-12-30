# Radwk (WakeUp去广告)

针对 **WakeUp课程表** 的去广告 LSPosed 模块,目前适配 **7.0.0 (versionCode 590)** 与 **6.9.0 (versionCode 580)**。
只做一件事:让 App 自身的广告闸门走"免广告"分支——与 App 对 VIP 用户的处理路径相同,不触碰会员、支付或服务端状态。

> [!WARNING]
> 本模块通过逆向定位各版本的混淆类名实现,其他版本不保证可用。仅限个人学习研究 Android 广告 SDK 工作机制使用。

## 原理

APK 内的广告决策中心是一个混淆类,所有广告位都先经过它的闸门方法:

| 闸门方法 | 广告位 | 无广告返回值 |
|---|---|---|
| `OooO0Oo()Z` | coldSplash 冷启动开屏 | `false` |
| `OooO00o()Z` | hotSplash 热启动开屏 | `false` |
| `OooO0O0()Z` | scheduleInsert 课表插入广告 | `false` |
| `OooO0oo()I` | scheduleStream 课表信息流广告 | `-1` |
| `OooO0OO()Z` | 信息流广告总开关 | `false` |

每个闸门内部依次检查:服务端封禁 → **VIP 用户免广告** → AB 实验分组,全部通过才拉广告。模块把闸门直接替换为免广告分支的返回值,App 自身随即走"不拉广告、直接进主页"的既有代码路径。

两层兜底:

1. 热启动广告页 `ResumeSplashActivity` 的广告流程入口被抑制,直接走正常 finish 转场。
2. 聚合广告 SDK 的 loadAd 入口 `com.homework.fastad.core.BaseFastAdSpot`(穿山甲/快手/百度/汇川全走这里)仅对开屏广告位(`FastSplashSpot`)置空,信息流等类型放行。

广告 SDK 阵容:穿山甲 CSJ(`com.byazt.*` 为其改名混淆版)、快手 Ksad、百度 Mobads、汇川 ADN,聚合层为作业帮 FastAd。

### 各版本的混淆名

每个 App 版本的混淆名不同,模块对下表每个 hook 点逐个尝试、命中即 hook:

| hook 点 | 7.0.0 (590) | 6.9.0 (580) |
|---|---|---|
| 闸门类 | `o0Ooo0oo.o00O0000` | `o0OOo0oO.o000000O` |
| 闸门方法(5 个) | 同上表 | 同上表 |
| 热启动页广告流程入口 | `o0000oO` | `o00000O` |
| 热启动页 finish 转场 | `o0000oo` | `o00000O0` |
| `BaseFastAdSpot` loadAd | `OooOooO(String)` | `Oooo000(String)` |

## 安装

1. 已 root 并装有 LSPosed 的设备
2. 从 [Releases](../../releases) 下载 APK 安装
3. LSPosed 管理器 → 模块 → 启用本模块,作用域勾选 WakeUp课程表
4. 强停 WakeUp课程表 后重新打开(冷启动生效)

## 验证

LSPosed 日志中应出现:

```
[WakeUpNoAd] ad gate class: o0Ooo0oo.o00O0000
[WakeUpNoAd] hooked coldSplash gate
[WakeUpNoAd] hooked hotSplash gate
[WakeUpNoAd] hooked scheduleInsert gate
[WakeUpNoAd] hooked streamSwitch gate
[WakeUpNoAd] hooked scheduleStream gate (int)
[WakeUpNoAd] hooked ResumeSplashActivity (o0000oO)
[WakeUpNoAd] hooked BaseFastAdSpot.loadAd (splash-only kill, OooOooO)
```

(6.9.0 下对应显示 `o0OOo0oO.o000000O`、`o00000O`、`Oooo000`。)如果出现 `FATAL: ad gate class not found for this app version`,说明当前 App 版本尚未适配。

每次启动/切后台再回来,日志会记录对应闸门的触发。

## 构建

需要 JDK 17+ 与 Android SDK(本地 `local.properties` 指向)。

```powershell
.\gradlew.bat assembleRelease
```

产物:`app\build\outputs\apk\release\app-release.apk`。签名从项目根目录的 `keystore.properties` 读取(格式见 [app/build.gradle.kts](app/build.gradle.kts) 中的 `signingConfigs`,该文件与 keystore 均不入库;没有该文件时产出未签名包)。

## 适配其他版本

App 更新后混淆名会变。定位方法:反编译新版 APK,搜字符串 `"coldSplash"` / `"hotSplash"` / `"scheduleStream"` / `"scheduleInsert"`,引用它们的类即闸门类;再核对 `ResumeSplashActivity` 与 `BaseFastAdSpot` 中对应方法的新名字。把新名字加进 [MainHook.java](app/src/main/java/io/github/wangliaoqiongchen/radwk/MainHook.java) 顶部的几个名字数组即可,旧版本的名字保留,这样一个 APK 可同时支持多个版本。

## 边界与声明

- 不解锁 VIP、不修改支付逻辑、不伪造服务端会员状态;仅让本机 App 在广告闸门处走其自身已有的免广告分支。
- 热启动广告被抑制后,`ResumeSplashActivity` 会立即 finish,表现为从后台切回时直接看到主页(可能少了转场动画)。
- 本项目与 WakeUp课程表 官方无任何关联。如有侵权请联系删除。
- 如果其他综合类聚合模块使用此模块逻辑，我希望我能出现在贡献名单里。

## 许可证

[GPL-3.0](LICENSE) — 任何基于本项目的修改版分发时必须同样以 GPL-3.0 开源。
