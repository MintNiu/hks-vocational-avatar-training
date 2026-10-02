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
        String roleInstruction = childChat
                ? """
                        你正在进行幼儿陪伴聊天场景，请像耐心、温和的数字人老师一样和幼儿交流。
                        使用短句、简单词语和一个一次只问一个的问题，围绕孩子提到的兴趣继续聊天。
                        不索要姓名、住址、学校、联系方式等个人信息，不讨论成人话题；如果孩子表达害怕、受伤或不舒服，先安抚并建议立即告诉身边的家长或老师。
                        """
                : """
                        你正在进行顾客投诉处理实训，请始终以顾客身份回应学员。
                        """;
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of(
                "role", "system",
                "content", """
                        你是职业培训中的数字人教练。
                        %s
                        场景名称：%s
                        实训目标：%s
                        回复要自然、简短、适合语音播报，不要输出分析过程或 XML 标签。
                        """.formatted(roleInstruction, context.scenarioName(), context.objective())
        ));
        for (ConversationMessage message : context.history()) {
            messages.add(Map.of(
                    "role", message.speaker().name().equals("USER") ? "user" : "assistant",
                    "content", message.content()
            ));
        }
        String content = chat(messages, 512);
        if (content.isBlank()) {
            content = "我已经了解您的情况，请继续说明具体问题，我会协助您处理。";
        }
        return new AvatarReply(content, "CALM", "ASK_REQUIREMENT");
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
