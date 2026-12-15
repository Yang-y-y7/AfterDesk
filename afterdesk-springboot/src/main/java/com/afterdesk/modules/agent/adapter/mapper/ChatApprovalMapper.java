package com.afterdesk.modules.agent.adapter.mapper;

import com.afterdesk.modules.agent.adapter.persistence.ChatApproval;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/** 审批单数据访问，BaseMapper 提供 CRUD；只做数据访问，业务判断在 application（票 06 承诺随 #09 收口） */
public interface ChatApprovalMapper extends BaseMapper<ChatApproval> {
}
