package com.afterdesk.modules.agent.application;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Agent 的可调参数：工具最大迭代次数、每轮注入的历史条数等。
 * classifierShadow：意图分类旁路开关（T8.1/#13a）——默认开启观察（结果只进日志与审计，
 * 不驱动路由）；关闭后单轮零额外分类调用。
 */
@Data
@Component
@ConfigurationProperties(prefix = "afterdesk.agent")
public class AgentProperties {

    private int maxToolIterations = 6;

    private int chunkSize = 12;

    private boolean classifierShadow = true;
}
