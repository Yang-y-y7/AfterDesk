package com.afterdesk.modules.knowledge.adapter.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.afterdesk.modules.knowledge.adapter.persistence.KbDocument;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface KbDocumentMapper extends BaseMapper<KbDocument> {

    /**
     * 孤儿候选（ticket #11a）：已逻辑删但外部索引未清干净（chunk_count>0 是「未清干净」标记）。
     * 绕过 @TableLogic 用原生 SQL——被 @TableLogic 过滤掉的行恰恰是要找的。
     */
    @Select("SELECT id FROM kb_document WHERE deleted = 1 AND chunk_count > 0 ORDER BY id LIMIT #{limit}")
    List<Long> selectDeletedWithIndex(@Param("limit") int limit);
}
