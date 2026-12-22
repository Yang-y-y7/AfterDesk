package com.afterdesk.modules.knowledge.api;

import com.afterdesk.platform.api.PageResult;
import com.afterdesk.platform.api.Result;
import com.afterdesk.modules.knowledge.api.LowConfidenceQuestionResponse;
import com.afterdesk.modules.knowledge.application.LowConfidencePoolService;
import com.afterdesk.platform.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 低置信池审核（ticket #14）：管理员查看弱证据问题、通过后走知识库摄取管道补录。
 * 只返回 application 层的审核视图，不暴露持久化实体（R2）。
 */
@Tag(name = "低置信池")
@RestController
@RequestMapping("/api/admin/lcq")
@RequiredArgsConstructor
public class LowConfidenceAdminController {

    private final LowConfidencePoolService poolService;

    /** 弱证据问题分页，status 为空表示全部；默认按出现次数优先展示 */
    @Operation(summary = "低置信问题列表")
    @GetMapping
    public Result<PageResult<LowConfidenceQuestionResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(PageResult.of(poolService.page(status, page, size)));
    }

    /** 审核通过：生成知识文档走既有摄取管道回写 */
    @Operation(summary = "审核通过并补录知识库")
    @PostMapping("/{id}/approve")
    public Result<LowConfidenceQuestionResponse> approve(@PathVariable Long id) {
        return Result.ok(poolService.approve(id, SecurityUtils.userId()));
    }

    /** 审核拒绝：问题不入知识库 */
    @Operation(summary = "审核拒绝")
    @PostMapping("/{id}/reject")
    public Result<LowConfidenceQuestionResponse> reject(@PathVariable Long id) {
        return Result.ok(poolService.reject(id, SecurityUtils.userId()));
    }
}
