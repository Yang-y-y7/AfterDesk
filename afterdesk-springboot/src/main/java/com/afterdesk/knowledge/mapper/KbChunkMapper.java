package com.afterdesk.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.afterdesk.knowledge.entity.KbChunk;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;

public interface KbChunkMapper extends BaseMapper<KbChunk> {

    @Delete("DELETE FROM kb_chunk WHERE document_id = #{documentId}")
    int hardDeleteByDocument(@Param("documentId") Long documentId);
}
