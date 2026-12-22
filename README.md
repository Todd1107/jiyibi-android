# 记一笔

许愿式 **VIBE SLOP**

基于 Kotlin、Jetpack Compose 和 [Miuix](https://github.com/compose-miuix-ui/miuix) 的 Android 本地记账应用，支持 Android 7.0 及以上版本。

支持账单管理、收支统计、最近删除、支付通知识别和离线 OCR。识别结果需经用户确认后入账。通知和图片在设备本地处理，通知监听默认关闭，需用户授权并选择来源。

## 构建

使用 Android Studio、JDK 17 和 Android SDK 36，配置本机 Android SDK 后运行：

```shell
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 下使用 `gradlew.bat`。OCR 模型随源码提供，构建时校验 SHA-256。Release 构建会校验原项目签名，只有持有原签名密钥才能覆盖安装现有版本。请勿提交密钥或本机配置。

## 许可证

本项目原创代码版权所有 © 2026 Todd1107，采用 [Apache License 2.0](LICENSE)。第三方组件、模型和相关声明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 及应用内“关于”页面，其各自许可证继续适用。
