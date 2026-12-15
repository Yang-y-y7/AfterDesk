package com.afterdesk.modules.knowledge.adapter.mapper;

import com.afterdesk.modules.knowledge.adapter.persistence.LowConfidenceQuestion;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 低置信问题池数据访问（ticket #14），BaseMapper 提供 CRUD；只做数据访问，业务判断在 application */
@Mapper
public interface LowConfidenceQuestionMapper extends BaseMapper<LowConfidenceQuestion> {
}
