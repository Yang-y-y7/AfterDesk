package com.afterdesk.modules.agent;

import com.afterdesk.modules.agent.application.IntentClassifier;
import com.afterdesk.modules.agent.application.IntentDecision;
import com.afterdesk.modules.agent.application.IntentLabel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 意图分类离线评测（ticket #13a / T8.1，R6 数据收集）：标注样本集 → 逐条分类 →
 * 混淆矩阵 + 准确率 + 单次耗时统计，报告写 target/intent-eval-report.md。
 *
 * <p>门控：仅当环境变量 AI_API_KEY（可配 AI_BASE_URL / AI_MODEL 覆盖默认）存在时运行，
 * 否则按 02 的隔离策略「跳过而非失败」——评测需要真实 LLM，单测环境无 key。
 * 只收集数据不做准确率断言（R6：准确率观察期，红线归 13b 上线决策）。
 *
 * <p>#12 已上线：样本分类读取的是同一条管线产物口径（消解后文本的语义），
 * 诚实折扣不再适用；13b 上线前无需复测旧口径。
 */
@ExtendWith(IntentClassifierOfflineEval.Gated.class)
class IntentClassifierOfflineEval {

    /** 有 AI_API_KEY 才运行；与 DockerAvailabilityCondition 同模式（跳过而非失败） */
    static class Gated implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext ctx) {
            String key = System.getenv("AI_API_KEY");
            return key == null || key.isBlank()
                    ? ConditionEvaluationResult.disabled("AI_API_KEY 未设置，离线评测跳过（需真实 LLM）")
                    : ConditionEvaluationResult.enabled("AI_API_KEY 已设置");
        }
    }

    record Sample(String text, String expected) {}

    private static final ObjectMapper M = new ObjectMapper();
    private static final IntentLabel[] CLASSES = IntentLabel.values();

    @Test
    void eval() throws IOException {
        List<Sample> samples = loadSamples();
        ChatModel model = buildModel();
        IntentClassifier classifier = new IntentClassifier(model, new com.afterdesk.modules.agent.application.AgentProperties());

        int[][] confusion = new int[CLASSES.length][CLASSES.length];
        List<Long> latencies = new ArrayList<>();
        Map<IntentLabel, List<Long>> perClassLatency = new java.util.LinkedHashMap<>();
        for (IntentLabel c : CLASSES) perClassLatency.put(c, new ArrayList<>());

        for (Sample s : samples) {
            long t0 = System.currentTimeMillis();
            IntentDecision d = classifier.classify(s.text());
            long cost = System.currentTimeMillis() - t0;
            latencies.add(cost);
            confusion[IntentLabel.valueOf(s.expected()).ordinal()][d.intent().ordinal()]++;
            // expected 是字符串，perClassLatency 的 key 是枚举——必须先 valueOf（此前无 key 时跳过从未暴露）
            IntentLabel expected = IntentLabel.valueOf(s.expected());
            perClassLatency.get(expected).add(cost);
        }

        StringBuilder report = new StringBuilder();
        report.append("# 意图分类离线评测报告\n\n");
        report.append("- 样本数：").append(samples.size()).append('\n');
        int correct = 0;
        for (int i = 0; i < CLASSES.length; i++) correct += confusion[i][i];
        double accuracy = samples.isEmpty() ? 0 : (double) correct / samples.size();
        report.append("- 总体准确率：").append(String.format(Locale.ROOT, "%.1f%%", accuracy * 100)).append('\n');
        report.append(String.format(Locale.ROOT, "- 耗时 ms：min=%d avg=%d max=%d%n",
                latencies.stream().mapToLong(Long::longValue).min().orElse(0),
                (long) latencies.stream().mapToLong(Long::longValue).average().orElse(0),
                latencies.stream().mapToLong(Long::longValue).max().orElse(0)));
        report.append("\n## 混淆矩阵（行=期望，列=预测）\n\n");

        report.append("| 期望\\预测 |");
        for (IntentLabel c : CLASSES) report.append(' ').append(c.name()).append(" |");
        report.append('\n');
        report.append("|---|");
        for (int i = 0; i < CLASSES.length; i++) report.append("---|");
        report.append('\n');
        for (int i = 0; i < CLASSES.length; i++) {
            report.append("| ").append(CLASSES[i].name()).append(" |");
            for (int j = 0; j < CLASSES.length; j++) report.append(' ').append(confusion[i][j]).append(" |");
            report.append('\n');
        }
        report.append("\n## 各类耗时\n\n| 类别 | 条数 | 平均 ms |\n|---|---|---|\n");
        for (IntentLabel c : CLASSES) {
            List<Long> ls = perClassLatency.get(c);
            if (!ls.isEmpty()) {
                report.append("| ").append(c.name()).append(" | ").append(ls.size()).append(" | ")
                        .append((long) ls.stream().mapToLong(Long::longValue).average().orElse(0)).append(" |\n");
            }
        }

        Path out = Path.of("target", "intent-eval-report.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report.toString(), StandardCharsets.UTF_8);
        System.out.println(report);

        // 只做结构性断言：每条样本都产生了决策（无异常中断）；准确率不做红线（R6 观察期）
        org.junit.jupiter.api.Assertions.assertEquals(samples.size(),
                latencies.stream().mapToInt(x -> 1).sum());
    }

    private List<Sample> loadSamples() throws IOException {
        try (var in = getClass().getResourceAsStream("/intent-eval-samples.json")) {
            JsonNode root = M.readTree(in);
            List<Sample> samples = new ArrayList<>();
            for (JsonNode n : root) {
                samples.add(new Sample(n.get("text").asText(), n.get("expected").asText()));
            }
            return samples;
        }
    }

    private ChatModel buildModel() {
        String baseUrl = env("AI_BASE_URL", "https://dashscope.aliyuncs.com/compatible-mode");
        String apiKey = System.getenv("AI_API_KEY");
        String model = env("AI_MODEL", "qwen-plus");
        OpenAiApi api = OpenAiApi.builder().baseUrl(baseUrl).apiKey(apiKey).build();
        return OpenAiChatModel.builder().openAiApi(api)
                .defaultOptions(OpenAiChatOptions.builder().model(model).build())
                .build();
    }

    private static String env(String name, String def) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? def : v;
    }
}
