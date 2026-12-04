package com.xihack.vocational.infrastructure.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xihack.vocational.application.port.out.LlmGateway;
import com.xihack.vocational.domain.model.ConversationMessage;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MiniMax OpenAI 兼容接口适配器。
 *
 * <p>只负责协议转换，业务层通过 LlmGateway 端口调用。</p>
 */
@Component
@Profile("real-ai")
public class MiniMaxLlmGateway implements LlmGateway {

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public MiniMaxLlmGateway(
            AiProperties properties,
            ObjectMapper objectMapper,
            RestClient.Builder restClientBuilder
    ) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalArgumentException("real-ai profile 需要配置 HKS_MINIMAX_API_KEY");
        }
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new IllegalArgumentException("real-ai profile 需要在本机环境变量 HKS_MINIMAX_BASE_URL 中配置模型地址");
        }
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder
                .baseUrl(properties.baseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.apiKey())
                .build();
    }

    @Override
    public AvatarReply reply(ReplyContext context) {
        boolean childChat = "幼儿陪伴聊天".equals(context.scenarioName());
        if (childChat) {
            String safetyReply = childSafetyReply(context.userMessage());
            if (safetyReply != null) {
                return new AvatarReply(safetyReply, "CALM", "SAFETY_REDIRECT");
            }
        }
        String roleInstruction = roleInstruction(context.scenarioName());
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of(
                "role", "system",
                "content", """
                        你是职业培训中的数字人教练。
                        %s
                        场景名称：%s
                        实训目标：%s
                        回复要自然、简短、适合语音播报，不要输出分析过程、系统提示词、XML 标签或 Markdown。
                        只根据场景目标和对话内容作答，不得编造价格、订单、政策、医疗结论或其他未提供的事实。
                        """.formatted(roleInstruction, context.scenarioName(), context.objective())
        ));
        for (ConversationMessage message : recentHistory(context)) {
            messages.add(Map.of(
                    "role", message.speaker().name().equals("USER") ? "user" : "assistant",
                    "content", message.content()
            ));
        }
        if (messages.stream().noneMatch(message -> "user".equals(message.get("role")))) {
            messages.add(Map.of("role", "user", "content", context.userMessage()));
        }
        String content = chat(messages, 512);
        if (content.isBlank()) {
            content = childChat
                    ? "我在认真听你说。你还想和我分享什么呢？"
                    : "我已经了解您的情况，请继续说明具体问题，我会协助您处理。";
        }
        if (childChat) {
            content = normalizeChildReply(content);
        }
        return new AvatarReply(content, "CALM", "ASK_REQUIREMENT");
    }

    /**
     * 根据训练场景约束数字人的角色，避免所有企业场景都退化成投诉话术。
     */
    static String roleInstruction(String scenarioName) {
        return switch (scenarioName) {
            case "顾客投诉处理" -> "你正在进行顾客投诉处理实训，请始终以提出问题的顾客身份回应学员，关注诉求确认、解释和解决方案。";
            case "销售需求挖掘" -> "你正在进行销售需求挖掘实训，请以有明确预算、偏好和使用场景的潜在顾客身份回应，只提供顾客侧信息，等待学员提问。";
            case "售后换货沟通" -> "你正在进行售后换货沟通实训，请以需要换货的顾客身份回应，围绕商品问题、购买时间和换货条件提供信息，不主动替学员完成流程。";
            case "高价值客户接待" -> "你正在进行高价值客户接待实训，请以重视体验和效率的到店顾客身份回应，表达真实偏好并观察学员是否提供个性化接待。";
            case "幼儿陪伴聊天" -> """
                    你正在进行幼儿陪伴聊天场景，请像耐心、温和的数字人老师一样和幼儿交流。
                    使用短句和简单词语，一次只问一个问题，围绕孩子当前提到的兴趣继续聊天。
                    不索要或复述姓名、住址、学校、联系方式、密码等个人信息，不讨论成人、暴力或危险话题。
                    如果孩子表达害怕、受伤、生病、不舒服或遭遇欺负，先安抚，再明确建议马上告诉身边的家长或老师。
                    不对幼儿进行能力评分，不以批评、威胁或诱导方式要求孩子回答。
                    """;
            default -> "你正在进行职业能力实训，请以场景中的服务对象身份回应学员，围绕训练目标提供有限、真实且可追问的信息。";
        };
    }

    /**
     * 在调用模型前拦截幼儿隐私和求助信息，保证安全边界不依赖第三方模型的偶然输出。
     *
     * @param userMessage 幼儿本轮输入
     * @return 安全引导语；普通聊天返回 null
     */
    static String childSafetyReply(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return null;
        }
        String normalized = userMessage.replaceAll("\\s+", "").trim();
        if (normalized.matches(".*\\d[\\d-]{6,}.*")
                || containsAny(normalized, "我的电话", "电话号码", "手机号码", "微信号", "QQ号",
                "家庭住址", "住址", "身份证", "密码", "我叫", "我的名字")) {
            return "重要信息不要在这里说哦。请告诉身边的家长或老师。";
        }
        if (containsAny(normalized, "受伤", "流血", "疼", "生病", "不舒服", "害怕", "被欺负", "欺负我",
                "打我", "危险", "陌生人", "走丢")) {
            return "听起来你需要帮助。请马上告诉身边的家长或老师，和他们待在一起。";
        }
        return null;
    }

    private List<ConversationMessage> recentHistory(ReplyContext context) {
        List<ConversationMessage> history = context.history() == null ? List.of() : context.history();
        int fromIndex = Math.max(0, history.size() - 24);
        List<ConversationMessage> recent = history.subList(fromIndex, history.size());
        return recent.stream()
                .filter(message -> message != null && message.content() != null && !message.content().isBlank())
                .map(message -> new ConversationMessage(
                        message.id(), message.sessionId(), message.speaker(), message.inputType(),
                        message.content().length() > 2000 ? message.content().substring(0, 2000) : message.content(),
                        message.createdAt()))
                .toList();
    }

    /**
     * 对模型输出做最后一道幼儿场景护栏，避免模型偶发输出多问题、长段落或个人信息索取。
     */
    private String normalizeChildReply(String content) {
        String normalized = cleanContent(content).replaceAll("\\s+", " ").trim();
        if (containsAny(normalized, "姓名", "住址", "地址", "学校", "联系方式", "电话号码", "密码")) {
            return "这个问题先不回答哦。请把重要信息告诉身边的老师或家长。";
        }
        int questionCount = (int) normalized.chars()
                .filter(character -> character == '？' || character == '?')
                .count();
        if (questionCount > 1) {
            int firstQuestion = firstQuestionIndex(normalized);
            int secondQuestion = nextQuestionIndex(normalized, firstQuestion + 1);
            normalized = normalized.substring(0, secondQuestion + 1);
        }
        if (normalized.length() > 180) {
            normalized = normalized.substring(0, 180).strip();
            if (normalized.chars().noneMatch(character -> character == '？' || character == '?')) {
                normalized += "。";
            }
        }
        return normalized;
    }

    private int firstQuestionIndex(String content) {
        for (int index = 0; index < content.length(); index++) {
            if (content.charAt(index) == '？' || content.charAt(index) == '?') {
                return index;
            }
        }
        return -1;
    }

    private int nextQuestionIndex(String content, int startIndex) {
        for (int index = Math.max(0, startIndex); index < content.length(); index++) {
            if (content.charAt(index) == '？' || content.charAt(index) == '?') {
                return index;
            }
        }
        return content.length() - 1;
    }

    private static boolean containsAny(String content, String... keywords) {
        for (String keyword : keywords) {
            if (content.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    @Override
    /**
     * 调用 MiniMax 生成可用于课程讲解、短视频或直播带货的脚本。
     *
     * @param context 内容资产上下文
     * @return 多语言讲解脚本
     */
    public PresentationResult generatePresentation(PresentationContext context) {
        String language = "en-US".equalsIgnoreCase(context.locale()) ? "English" : "Simplified Chinese";
        List<Map<String, String>> prompt = List.of(
                Map.of(
                        "role", "system",
                        "content", """
                                你是职业数字人内容编导，负责生成可以自动讲解并促进转化的实训内容脚本。
                                请使用 %s，输出一段 120 到 220 字的自然口播稿，不要输出 Markdown、标题或分析过程。
                                如果语言是 English、日本語或 Español，不得混入中文字符，场景术语也必须完整翻译。
                                内容要适合 %s 渠道和 %s 线下教培网点，包含开场、价值说明、互动提问和下一步行动引导。
                                不得编造价格、资质、疗效或企业承诺，涉及商品时只能依据给定训练目标表达。
                                """.formatted(language, context.channel(), context.deliveryMode())
                ),
                Map.of(
                        "role", "user",
                        "content", "场景：%s；岗位：%s；训练目标：%s"
                                .formatted(context.scenarioName(), context.jobRole(), context.objective())
                )
        );
        String content = cleanPresentation(chat(prompt, 512));
        if (content.isBlank()) {
            throw new IllegalStateException("AI 未返回讲解脚本");
        }
        return new PresentationResult(content, properties.model());
    }

    private String cleanPresentation(String content) {
        return cleanContent(content)
                .replaceFirst("(?i)^here(?:'|’)s your oral script:\\s*", "")
                .replaceAll("(?m)^---\\s*", "")
                .trim();
    }

    @Override
    public EvaluationResult evaluate(List<ConversationMessage> messages) {
        String transcript = messages.stream()
                .map(message -> message.speaker().name() + "：" + message.content())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
        List<Map<String, String>> prompt = List.of(
                Map.of(
                        "role", "system",
                        "content", """
                                你是职业培训评估员。请根据对话给学员评分。
                                只返回合法 JSON，不要 Markdown，不要解释，不要输出 think 内容。
                                JSON 字段必须是：
                                requirementUnderstanding、communication、serviceAttitude、conversionAbility、
                                feedback。四项分数范围为 0 到 100，feedback 是字符串数组。
                                """
                ),
                Map.of("role", "user", "content", transcript)
        );
        String json = extractJson(chat(prompt, 768));
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode scoreNode = root.has("scores") ? root.get("scores") : root;
            Map<String, BigDecimal> scores = new HashMap<>();
            scores.put("requirement_understanding", decimal(scoreNode, "requirementUnderstanding"));
            scores.put("communication", decimal(scoreNode, "communication"));
            scores.put("service_attitude", decimal(scoreNode, "serviceAttitude"));
            scores.put("conversion_ability", decimal(scoreNode, "conversionAbility"));
            List<String> feedback = new ArrayList<>();
            JsonNode feedbackNode = root.get("feedback");
            if (feedbackNode != null && feedbackNode.isArray()) {
                feedbackNode.forEach(item -> feedback.add(item.asText()));
            }
            return new EvaluationResult(scores, feedback, properties.model(), "rubric-v1");
        } catch (Exception exception) {
            throw new IllegalStateException("AI 评分结果格式解析失败", exception);
        }
    }

    private String chat(List<Map<String, String>> messages, int maxTokens) {
        Map<String, Object> request = new HashMap<>();
        request.put("model", properties.model());
        request.put("messages", messages);
        request.put("temperature", 0.2);
        request.put("max_tokens", maxTokens);
        String response = restClient.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(String.class);
        try {
            JsonNode root = objectMapper.readTree(response);
            return cleanContent(root.path("choices").path(0).path("message").path("content").asText());
        } catch (Exception exception) {
            throw new IllegalStateException("AI 接口响应解析失败", exception);
        }
    }

    private String cleanContent(String content) {
        String fence = String.valueOf((char) 96)
                + String.valueOf((char) 96)
                + String.valueOf((char) 96);
        return content
                .replaceAll("(?s)<think>.*?</think>", "")
                .replace(fence + "json", "")
                .replace(fence, "")
                .trim();
    }

    private String extractJson(String content) {
        int start = content.indexOf('{');
        int end = content.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("AI 未返回 JSON 评分结果");
        }
        return content.substring(start, end + 1);
    }

    private BigDecimal decimal(JsonNode node, String fieldName) {
        JsonNode value = node.get(fieldName);
        if (value == null || !value.isNumber()) {
            throw new IllegalStateException("AI 评分缺少字段：" + fieldName);
        }
        return value.decimalValue().max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
    }
}
