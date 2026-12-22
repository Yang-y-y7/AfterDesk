package com.afterdesk.modules.trade.api;

import com.afterdesk.platform.api.PageResult;
import com.afterdesk.platform.api.Result;
import com.afterdesk.modules.trade.api.WalletResponse;
import com.afterdesk.modules.trade.api.WalletLedgerResponse;
import com.afterdesk.modules.trade.application.WalletService;
import com.afterdesk.platform.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 余额钱包：查余额、充值、看流水。余额只能通过流水变动。
 */
@Tag(name = "钱包")
@RestController
@RequestMapping("/api/wallet")
@RequiredArgsConstructor
public class WalletController {

    private final WalletService walletService;

    /** 我的钱包，没有就懒创建一条 */
    @Operation(summary = "我的余额")
    @GetMapping
    public Result<WalletResponse> mine() {
        return Result.ok(walletService.getOrCreate(SecurityUtils.userId()));
    }

    /** 充值（模拟充值，非真实资金）：演示环境直接给余额加钱；接真实支付渠道前必须先在服务端加幂等键 */
    @Operation(summary = "充值")
    @PostMapping("/recharge")
    public Result<WalletResponse> recharge(@RequestBody Map<String, Object> body) {
        BigDecimal amount = new BigDecimal(String.valueOf(body.get("amount")));
        return Result.ok(walletService.recharge(SecurityUtils.userId(), amount));
    }

    /** 收支流水分页：充值 / 支付 / 退款 */
    @Operation(summary = "余额流水")
    @GetMapping("/ledger")
    public Result<PageResult<WalletLedgerResponse>> ledger(@RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        return Result.ok(PageResult.of(walletService.ledger(SecurityUtils.userId(), page, size)));
    }
}