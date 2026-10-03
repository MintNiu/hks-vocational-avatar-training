# MediaPipe 本地运行时资源

本目录用于路演和部署时离线加载 MediaPipe 运行时，避免姿态识别和面部监看依赖外部 CDN。

- Pose：`@mediapipe/pose@0.5.1675469404`
- Face Mesh：`@mediapipe/face_mesh@0.4.1633559619`
- 许可证：Apache-2.0（上游包已在 `frontend/package-lock.json` 锁定）
- 来源：<https://www.npmjs.com/package/@mediapipe/pose>、<https://www.npmjs.com/package/@mediapipe/face_mesh>

组件会优先请求 `/vendor/mediapipe/...` 下的本地脚本和 WASM/数据文件；本地资源加载失败时才回退到相同版本的 jsDelivr CDN。目录只保留浏览器运行所需的 JS、WASM、数据包和 graph 配置，不包含未使用的 TFLite 原始模型。
