# 白云钥匙 · 安卓原生版

蓝牙门禁离线开锁，Kotlin + Jetpack Compose，无第三方 BLE 库。

配套 iOS 版：<https://github.com/YiwanGo/BaiyunKeys-iOS>

配套网页版：<https://baiyunkeys-web.pages.dev/>

功能、用法、门禁参数获取方式、URL scheme 等都和 iOS 版一致，三端导入导出格式互通。

> 本项目的协议、数据格式与交互均对齐 iOS 版。

## 社区分支

- iOS 16 适配版：<https://github.com/XiePolice/BaiyunKeys-iOS16> · by [@XiePolice](https://github.com/XiePolice)
- Android 复刻版：<https://github.com/XaviorShen/BaiyunKeys-Android> · by [@XaviorShen](https://github.com/XaviorShen)

## 安装

**系统要求：Android 8.0 及以上。**

> **定位权限是可选的**：如果门禁配置里填的是**真实 MAC 地址**，App 直接按 MAC 连接门锁，不需要定位权限、也不需要打开系统定位服务。只有配置的是由蓝牙名反推的占位 MAC（`00:0X` 开头）、或直连失败回退到扫描时，才需要授予定位权限并打开系统定位服务——这是安卓系统对蓝牙扫描的硬性要求。

下载最新版：[Releases · 最新](https://github.com/YiwanGo/BaiyunKeys-Android/releases/latest)。

所有包由 GitHub Actions 产出，用仓库内固定的 debug keystore 签名，**新版本可以直接覆盖安装、保留数据**。

## 安卓特有的差异

- 能读到外设真实 MAC，配置门禁时蓝牙名可不填；但为三端互通建议照填
- 不进 App 的开锁入口：快捷设置的「开锁」/「后台开锁」磁贴、桌面图标长按快捷方式
- 蓝牙扫描（占位 MAC / 直连失败回退）需要定位权限 + 定位服务开关，否则静默返回空列表；真实 MAC 直连不受此限制（见上文「安装」）
- 部分厂商 ROM 的省电策略会杀后台，可能需要把本 App 加白名单

## 构建环境

| 项 | 版本 |
| --- | --- |
| AGP | 8.7.3 |
| Kotlin | 2.0.21 |
| Gradle | 8.11.1 |
| JDK | 17 |
| compileSdk / targetSdk | 35 |
| minSdk | 26（Android 8.0） |

仓库里**没有 Gradle Wrapper**，CI 用 `gradle/actions/setup-gradle` 装钉死版本的 Gradle。
本地要开发的话，用 Android Studio 打开后让它生成 wrapper 即可。

## 关于安全

门禁 Key 等同实体钥匙，工程层面立了这几条：

- 门禁数据统一用 Android Keystore 里的 AES-GCM 密钥加密后落盘
- `allowBackup=false` + `dataExtractionRules` 全域排除：门禁数据不进云备份、不参与换机直传
- 真实门禁参数任何形式都不进仓库、不进 CI Secrets、不进日志
- 不接任何崩溃上报 / 统计 SDK；扫码全程离线，不依赖 Google Play 服务
- 运行日志只保存在内存供界面查看，不写 logcat

## License

[MIT](LICENSE)
