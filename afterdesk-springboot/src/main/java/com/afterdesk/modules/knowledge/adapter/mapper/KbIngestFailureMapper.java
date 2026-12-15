package com.afterdesk.modules.knowledge.adapter.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.afterdesk.modules.knowledge.adapter.persistence.KbIngestFailure;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface KbIngestFailureMapper extends BaseMapper<KbIngestFailure> {
}
