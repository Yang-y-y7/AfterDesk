package com.afterdesk.modules.trade.api;

import com.afterdesk.platform.api.Result;
import com.afterdesk.modules.trade.api.ShipRequest;
import com.afterdesk.modules.trade.api.OrderResponse;
import com.afterdesk.modules.trade.application.OrderCommandService;
import com.afterdesk.modules.trade.application.OrderQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 后台订单管理：列表（可按状态筛）和发货。
 */
@Tag(name = "后台订单")
@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderQueryService orderQueryService;
    private final OrderCommandService orderCommandService;

    /** 订单分页列表，status 为空表示全部；数据访问收回查询服务（ticket #08，原直连 Mapper 移除） */
    @Operation(summary = "订单列表")
    @GetMapping
    public Result<com.afterdesk.platform.api.PageResult<OrderResponse>> list(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return Result.ok(com.afterdesk.platform.api.PageResult.of(orderQueryService.pageAll(status, page, size)));
    }

    /** 发货：只有待发货订单可以发货，写入快递公司与运单号 */
    @Operation(summary = "发货")
    @PostMapping("/{orderNo}/ship")
    public Result<OrderResponse> ship(@PathVariable String orderNo, @RequestBody(required = false) ShipRequest req) {
        return Result.ok(orderCommandService.ship(orderNo, req));
    }
}