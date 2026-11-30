# 参与随心剧场

## 反馈问题

使用 [Issue 表单](https://github.com/weizuo909/suixin-theatre/issues/new/choose) 提交可复现的问题。请写清设备型号、Android 版本、应用版本、手机或电视及相应操作，尽量用内置样片复现。截图和日志中请遮盖账号、连接地址和本机路径。

## 提交改动

1. Fork 仓库，从 `main` 创建分支。按 [构建指南](docs/build.md) 本地运行。
2. 一个 PR 解决一件事。播放或界面改动请列出手机触控和电视遥控器上的验证结果。新增目录实现请遵循 [目录接口](docs/catalog.md)。
3. 优先运行相关测试，例如 `./gradlew :app:testDebugUnitTest --tests '*TvNavigationRegressionTest'`。PR 中注明运行的命令和结果。
4. 提交你有权按本仓库许可证分发的内容，独立许可的素材请注明来源和许可。复现媒体问题可使用仓库内的原创样片。
