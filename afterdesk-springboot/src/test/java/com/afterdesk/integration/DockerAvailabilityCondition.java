package com.afterdesk.integration;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;


/**
 * Docker 可用性条件（ticket #02）：无 Docker 时把集成测试类整体标记 disabled，
 * 走 JUnit 的 skipped 通道——而不是 @BeforeAll 里抛异常被 failsafe 统计成 error。
 * 使用：在集成测试基类上加 {@code @ExtendWith(DockerAvailabilityCondition.class)}。
 */
public class DockerAvailabilityCondition implements ExecutionCondition {

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        if (dockerAvailable()) {
            return ConditionEvaluationResult.enabled("Docker 可用");
        }
        return ConditionEvaluationResult.disabled("Docker 不可用——集成测试跳过（ticket #02 隔离策略）");
    }

    private boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            // 无 daemon / 管道错误 / 环境缺失，一律按「无 Docker」处理
            return false;
        }
    }
}
