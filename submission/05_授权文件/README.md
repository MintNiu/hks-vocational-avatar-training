# 05 授权文件

提交前请将实际使用的第三方模型、字体、图标、音乐、图片、人物肖像和开源代码许可证或授权凭证放入本目录。

当前代码使用的主要开源组件及其许可证可从 Maven Central、npm 包的官方许可证文件和项目依赖清单核对。

## 数字人模型

- 文件：`frontend/public/assets/avatar-anime-girl.vrm`
- 来源：[GY19A/jev-stage](https://github.com/GY19A/jev-stage) 中的 `static/vrm/anime_girl.vrm`，上游 NOTICE 记录其来源为 VRoid Studio legacy base model（pixiv Inc.）。
- 许可证：CC0 1.0 Universal。模型内 VRM 元数据的 `licenseName` 为 `CC0`，允许商业使用；上游 NOTICE 也明确记录该模型为 CC0，可用于再分发和修改。
- 用途：同一个本地 VRM 运行时用于 2D Vtuber、3D 全息和真人数字人三种模式，不上传模型文件或用户画面。

渲染依赖 `three` 和 `@pixiv/three-vrm`，均按各自 npm 官方许可证使用。上游代码仓库本身为 MIT；本项目只使用其中单独标明 CC0 的 VRM 资产，不把上游仓库代码作为本项目代码提交。

语音使用 MiniMax 官方系统音色，不使用真人声音克隆。现场说明和提交材料应保留 MiniMax 系统音色清单及服务条款链接，当前音色来源为：[MiniMax 系统音色列表](https://platform.minimax.io/docs/faq/system-voice-id)。如比赛方要求单独提供供应商授权或合规凭证，请将对应账号授权范围、服务条款版本和取得日期补充到本目录。

如现场使用新增素材，请在此补充来源 URL、许可证名称、授权范围、授权主体和取得日期。
