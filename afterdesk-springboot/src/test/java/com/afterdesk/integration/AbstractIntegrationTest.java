package com.afterdesk.integration;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

/**
 * 集成测试基座（ticket #02）。
 *
 * 隔离纪律：
 *  - 数据源与 RabbitMQ 连接全部指向 Testcontainers 容器，绝不回落到本地开发库；
 *  - Docker 不可用时用 @EnabledIf 把整个类标记 disabled——不要用 @BeforeAll 里的
 *    Assumptions.assumeTrue（failsafe 会把类级 abort 统计成 error 而非 skipped，
 *    导致 mvn verify 红）；
 *  - schema 由 src/test/resources/sql/test-schema.sql 重建（无库级语句的派生版，21 表）。
 */
@ExtendWith(DockerAvailabilityCondition.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
public abstract class AbstractIntegrationTest {

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4")
            .withDatabaseName("afterdesk_test");

    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");

    /** cancel/restoreStock 的 ProductCache.evict 走 Redis——测试容器必须提供（ticket #14 实测补齐） */
    static final org.testcontainers.containers.GenericContainer<?> REDIS =
            new org.testcontainers.containers.GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @BeforeAll
    static void startContainers() {
        MYSQL.start();
        RABBIT.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }
}
