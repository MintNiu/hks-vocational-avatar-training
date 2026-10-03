# MediaPipe 本地运行时资源

本目录用于路演和部署时离线加载 MediaPipe 运行时，避免姿态识别和面部监看依赖外部 CDN。

- Pose：`@mediapipe/pose@0.5.1675469404`
- Face Mesh：`@mediapipe/face_mesh@0.4.1633559619`
- 许可证：Apache-2.0（上游包已在 `frontend/package-lock.json` 锁定）
- 来源：<https://www.npmjs.com/package/@mediapipe/pose>、<https://www.npmjs.com/package/@mediapipe/face_mesh>

组件会优先请求 `/vendor/mediapipe/...` 下的本地脚本、WASM、数据包、graph 配置和 Pose TFLite 模型；本地资源加载失败时才回退到相同版本的 jsDelivr CDN。Pose 的模型复杂度可以在运行时切换，因此 lite、full、heavy 三个模型都随前端发布。

老师介入页面会把 33 个 Pose 关键点叠加到本地视频，并提供放大预览；动作映射默认使用 lite 模型和 640×360 输入，数字人渲染侧进行短时插值以降低动作延迟。
