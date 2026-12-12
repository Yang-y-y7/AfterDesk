package com.afterdesk.modules.agent.adapter.mapper;

import com.afterdesk.modules.agent.adapter.persistence.AgentToolLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 工具调用审计 Mapper（T5.3 接线：表已存在，本 Mapper 为首个 Java 写入方）。
 */
@Mapper
public interface AgentToolLogMapper extends BaseMapper<AgentToolLog> {
}
