# LiquidDroid（中文汉化版）

把苹果的液态玻璃（Liquid Glass）视觉效果带到安卓 Jetpack Compose 的 UI 组件库，基于 Kotlin Compose、Rust 与 Rune 渲染。

这是 `zh-cn` 汉化分支，基于原项目 [NiladriHazra/LiquidDroid](https://github.com/NiladriHazra/LiquidDroid) 复刻后汉化：

- 演示应用（gallery）的界面文字已全部换成简体中文，包括设置页（降低透明度、自适应颜色、显示帧率、折射、HDR 高光、震动反馈等）、组件目录和原生场景；
- 库里用户可见的默认文案（全选/剪切/复制/粘贴、返回、取消、展开标签、减小/增大、搜索、底部面板等）已汉化；
- 示例应用（examples）界面已汉化；
- 增加了中文语言包 `values-zh-rCN`；
- 搜索关键词追加了中文，用中文也能搜到组件；
- 代码结构、变量名、协议标识符和日志标签保持不变，原 README 不动。

## 系统要求

- arm64 设备，安卓 12 或更高版本（推荐安卓 15 以上才有实时背景效果）；
- 构建需要 JDK 21 与 Android SDK 37.1。

## 说明

- 本分支的汉化未经编译验证，界面文字为逐条替换，如发现残留英文或翻译不准，欢迎提 issue。
- 部分文字来自外部依赖（如颜色选择器、字号角色名），不在本仓库内，暂时仍是英文。
- 原项目采用 Apache License 2.0 许可证，详见 [LICENSE](LICENSE)。
