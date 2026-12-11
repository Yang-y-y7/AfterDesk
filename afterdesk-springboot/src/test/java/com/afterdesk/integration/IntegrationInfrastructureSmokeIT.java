package com.afterdesk.integration;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 测试基建冒烟（ticket #02 验收）：容器化 MySQL 装载 21 张表、RabbitMQ 连接工厂可用。
 * 证明 05/08/09 的并发集成用例有可跑的地基；无 Docker 时整类 skipped。
 */
class IntegrationInfrastructureSmokeIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ConnectionFactory rabbitConnectionFactory;

    @Test
    void mysqlContainerServesFullSchema() {
        Integer tables = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE()",
                Integer.class);
        assertThat(tables).isGreaterThanOrEqualTo(21);
    }

    @Test
    void rabbitConnectionFactoryIsAvailable() {
        assertThat(rabbitConnectionFactory).isNotNull();
        assertThat(rabbitConnectionFactory.getHost()).isNotBlank();
    }

    @Test
    void adminSeedRowExists() {
        Integer admins = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username = 'admin'", Integer.class);
        assertThat(admins).isEqualTo(1);
    }
}
