package com.afterdesk.knowledge.mapper;

import com.afterdesk.knowledge.entity.LowConfidenceQuestion;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/** 低置信问题池数据访问（ticket #14），BaseMapper 提供 CRUD */
@Mapper
public interface LowConfidenceQuestionMapper extends BaseMapper<LowConfidenceQuestion> {
}
