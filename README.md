知小课 · AI 教育普惠生态作品 - 职训镜：职业数字人 AI 实训与内容生态平台 - 逐梦数字人

# 职业数字人 AI 实训平台

面向线下教培网点的零售导购与客服实训平台，同时覆盖幼儿陪伴聊天。首版闭环为：

创建实训 → 学员与数字人对话 → MiniMax TTS 播报 → AI 评分 → 生成学习报告

同时提供 P6 生态工作台：数字人自动讲解脚本、多语言内容资产、线下网点交付标记、MCN 分发码、内容哈希确权和平台权益结算。

## 技术栈

- Java 21
- Spring Boot 3.3
- MySQL 8
- Spring JDBC
- Spring 虚拟线程
- Redis 11 号逻辑库缓存
- 本地文件存储

## 架构

项目采用 DDD 分层和模块化单体：

- interfaces：REST 控制器、请求响应 DTO 和异常适配
- application：应用服务、用例和端口
- domain：聚合、实体、值对象、领域仓储接口
- infrastructure：MySQL 仓储适配、AI 适配器和本地文件存储
- common：错误码和公共响应对象

代码遵循阿里 Java 开发规范，公开类和方法提供必要的 JavaDoc，业务状态变更集中在领域对象中，基础设施实现通过端口接入应用层。

## 本地启动

1. 数据库默认只连接本机 `127.0.0.1:3306` 的 `vocational_training` 库，表结构和演示场景由 `schema.sql` 初始化；远程地址不会写入仓库。
2. 启动前设置数据库和 Redis 环境变量：

   export HKS_DB_PASSWORD='你的数据库密码'

   export HKS_REDIS_PASSWORD='你的 Redis 密码'

3. 如需使用真实 MiniMax 模型，设置模型环境变量并启用 `real-ai` profile：

   export HKS_MINIMAX_BASE_URL='本机配置的模型服务地址'

   export HKS_MINIMAX_API_KEY='你的 MiniMax API Key'

   export SPRING_PROFILES_ACTIVE=real-ai

4. 使用本地 Maven 启动后端：

   /Users/mintniu/Documents/05development/maven/apache-maven-3.9.16/bin/mvn spring-boot:run

默认使用本地 `MockLlmGateway`，不会访问外部模型服务；只有同时提供本机环境变量并启用 `real-ai` profile 时才会发起外部模型请求。

5. 启动前端开发服务器：

   cd frontend

   npm install

   npm run dev -- --host 127.0.0.1

前端默认地址为 `http://127.0.0.1:5173`，开发服务器会把 `/api` 请求代理到 `http://127.0.0.1:8080`。

后端打包：

   /Users/mintniu/Documents/05development/maven/apache-maven-3.9.16/bin/mvn -DskipTests package

后端测试：

   /Users/mintniu/Documents/05development/maven/apache-maven-3.9.16/bin/mvn test

上传文件默认保存到 ./data/uploads，并按 category 分目录。

Redis 默认只连接本机 `127.0.0.1:6379` 的 11 号逻辑库；如需使用其他环境，必须在本机通过环境变量显式配置。

   `HKS_REDIS_DATABASE=11`

后端默认监听 `127.0.0.1`，数据库和 Redis 默认只连接本机服务；外部地址、账号和密钥只允许放在本机未提交的环境变量中。

## 核心 API

创建实训：

POST /api/v1/training-sessions

请求体：

{"userId": 1, "scenarioId": 1}

幼儿场景可关联班级中的幼儿档案，`scenarioId` 使用 5：

{"userId": 1, "scenarioId": 5, "childId": 1}

发送学员消息：

POST /api/v1/training-sessions/{sessionId}/messages

请求体：

{"content": "我买的商品有问题，想退货", "inputType": "TEXT"}

浏览器支持 Web Speech API 时，学员端可使用语音输入，接口将 `inputType` 记录为 `VOICE`。

完成并评分：

POST /api/v1/training-sessions/{sessionId}/evaluate

查询单次学习报告：

GET /api/v1/training-sessions/{sessionId}/report

查询学员历史实训：

GET /api/v1/users/{userId}/training-history

学员端场景目录：

GET /api/v1/training-scenarios

P6 生态工作台：

GET /api/v1/ecosystem/overview

POST /api/v1/ecosystem/assets（生成数字人讲解/售卖脚本，支持 zh-CN、en-US、ja-JP、es-ES）

PATCH /api/v1/ecosystem/assets/{assetId}/copyright（一键内容哈希确权）

POST /api/v1/ecosystem/assets/{assetId}/distribution-links（生成 MCN 达人分发码）

POST /api/v1/ecosystem/distribution-links/{distributionId}/settlements（登记订单并计算达人权益）

教师工作台概览：

GET /api/v1/teacher/dashboard

教师端场景目录：

GET /api/v1/teacher/scenarios

启用或停用实训场景：

PATCH /api/v1/teacher/scenarios/{scenarioId}/enabled

请求体：

{"enabled": true}

教师新增场景：

POST /api/v1/teacher/scenarios

教师编辑场景：

PUT /api/v1/teacher/scenarios/{scenarioId}

请求体：

{"name":"销售需求挖掘","jobRole":"零售导购","objective":"识别客户预算和使用场景并完成推荐","avatarName":"小宁"}

幼教班级与家长报告：

- `POST /api/v1/classes`、`GET /api/v1/classes`：创建和查看班级。
- `POST /api/v1/classes/{classId}/children`、`GET /api/v1/classes/{classId}/children`：维护幼儿档案。
- `GET /api/v1/children/{childId}/chat-records`：查看幼儿与数字人的聊天记录。
- `GET /api/v1/children/{childId}/reports?guardianId=...`：按家长编号校验并查看成长报告。

幼儿场景的异常动作只会写入报告反馈，不参与分数扣减；企业训练的真人监看事件仍按规则扣分。

上传课程或数字人素材：

POST /api/v1/assets

表单字段为 file 和 category。

## 演示流程

1. 打开学员端，选择一个启用场景。
2. 输入文字或点击“语音输入”与数字人对话。
3. 点击“结束实训并查看报告”，查看四项能力评分和教练建议。
4. 进入“我的学习档案”，回看历史实训和报告详情。
5. 进入“教师工作台”，查看训练统计、维护场景和启停场景。
6. 在教师工作台的“幼儿教学管理”中创建班级和幼儿，选择幼儿后查看聊天记录与家长报告。

浏览器语音输入需要 Chrome 或 Edge 的 Web Speech API，并需要用户在浏览器中允许当前页面使用麦克风。

语音输入采用明确的开始/结束双态，按钮再次点击即可停止，单次最长 60 秒并显示计时。未启用 `real-ai` 或 MiniMax TTS 不可用时，数字人播报才会回退到系统中文语音，页面会按浏览器实际提供的音色进行选择。

启用 `real-ai` 后，数字人播报通过后端调用 MiniMax 官方同步 TTS 接口生成 MP3，前端只接收音频二进制，不暴露 API 密钥。默认使用 `speech-2.8-hd` 和 `Chinese (Mandarin)_Warm_Girl`，可通过 `HKS_MINIMAX_TTS_MODEL`、`HKS_MINIMAX_TTS_VOICE_ID`、`HKS_MINIMAX_TTS_SPEED`、`HKS_MINIMAX_TTS_VOLUME`、`HKS_MINIMAX_TTS_PITCH` 调整。接口只接受当前目录中的 MiniMax 系统音色，不接入声音克隆。TTS 音色目录接口为 `GET /api/v1/tts/voices`，合成接口为 `POST /api/v1/tts/synthesize`。未启用 `real-ai` 或 TTS 暂不可用时，前端自动回退到浏览器语音。

MiniMax 音频播放时，浏览器通过 Web Audio API 在本地计算 RMS 音频能量，并传给当前数字人渲染器驱动口型；Web Audio 不可用时保留节奏口型动画。页面状态按“理解回答 → 数字人回复 → 准备播报 → 正在播报 → 等待回答”变化。

幼儿场景数字人卡片提供“AI 动作”和“老师介入”两个状态。2D Vtuber、3D VRM 和真人风格 Three.js 使用三套独立渲染器，均有手臂和腿部动作。AI 动作使用本地动画；老师介入会在独立窗口申请老师摄像头和麦克风，页面分别显示摄像头、麦克风、姿态识别和动作同步状态，MediaPipe 在浏览器本地识别全身关键点并映射到数字人，老师语音经 Web Speech 转写后由 MiniMax TTS 播报。首版先完成本地闭环，视频帧不上传，WebRTC 远程房间作为后续扩展。

MediaPipe Pose 和 Face Mesh 的运行时脚本、WASM 和数据包已随前端发布在 `frontend/public/vendor/mediapipe`，优先本地加载，网络可用但本地资源缺失时才回退到同版本 jsDelivr。资源来自 Apache-2.0 许可的官方 npm 包，来源和版本记录在 `frontend/public/vendor/mediapipe/README.md`，路演不依赖外网即可完成姿态和面部识别。

P6 确权适配器当前使用内容哈希派生的可复现模拟链交易号，作为现场演示和验收证据；接入企业真实区块链或版权存证服务时替换 `CopyrightRegistry` 实现即可。权益结算当前落库为可审计演示台账，不直接触发真实支付。

比赛提交材料模板位于 `submission/`，其中包含五个官方要求的子目录说明；现场验收冒烟脚本为 `scripts/p6-smoke.sh`，脚本会生成演示数据，执行前请确认使用的是测试库。
