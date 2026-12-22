package com.afterdesk.modules.trade.application;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.afterdesk.platform.api.Pages;
import com.afterdesk.platform.exception.BizException;
import com.afterdesk.modules.trade.adapter.persistence.Wallet;
import com.afterdesk.modules.trade.adapter.persistence.WalletLedger;
import com.afterdesk.modules.trade.adapter.mapper.WalletLedgerMapper;
import com.afterdesk.modules.trade.adapter.mapper.WalletMapper;
import com.afterdesk.modules.trade.api.WalletLedgerResponse;
import com.afterdesk.modules.trade.api.WalletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 余额钱包。余额只能通过流水变动，每笔都记 balance_after 快照。
 * 扣款用 balance >= amount 的条件更新，避免并发扣成负数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WalletService {

    private final WalletMapper walletMapper;
    private final WalletLedgerMapper ledgerMapper;

    /** 取钱包，没有就建一个余额为 0 的 */
    public WalletResponse getOrCreate(Long userId) {
        Wallet w = walletMapper.selectOne(Wrappers.<Wallet>lambdaQuery().eq(Wallet::getUserId, userId));
        if (w != null) return TradeAssembler.wallet(w);
        Wallet created = new Wallet();
        created.setUserId(userId);
        created.setBalance(BigDecimal.ZERO);
        walletMapper.insert(created);
        return TradeAssembler.wallet(walletMapper.selectById(created.getId()));
    }

    /** 收支流水分页 */
    public IPage<WalletLedgerResponse> ledger(Long userId, Integer page, Integer size) {
        return ledgerMapper.selectPage(Pages.of(page, size),
                Wrappers.<WalletLedger>lambdaQuery()
                        .eq(WalletLedger::getUserId, userId)
                        .orderByDesc(WalletLedger::getId))
                .convert(TradeAssembler::walletLedger);
    }

    /**
     * 充值（模拟充值，非真实资金，PRD T3.2）：加余额并记一条 RECHARGE 流水。
     * 前置条件：接真实支付渠道前必须先加幂等键——支付回调可能重复投递，
     * 本方法当前无防重入键，重复请求会重复到账，不能直接暴露给真实资金。
     */
    @Transactional
    public WalletResponse recharge(Long userId, BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw BizException.conflict("充值金额必须大于 0");
        }
        if (amount.compareTo(new BigDecimal("50000")) > 0) {
            throw BizException.conflict("单次充值不能超过 50000");
        }
        return change(userId, amount, "RECHARGE", null, "余额充值");
    }

    /** 扣款：余额不足返回 false，不写流水 */
    @Transactional
    public boolean pay(Long userId, BigDecimal amount, String bizNo, String remark) {
        getOrCreate(userId);
        // 扣款用条件更新：只有 balance >= 金额才更新成功，并发下不会扣成负数
        int rows = walletMapper.update(null, Wrappers.<Wallet>lambdaUpdate()
                .setSql("balance = balance - " + amount.toPlainString())
                .eq(Wallet::getUserId, userId)
                .ge(Wallet::getBalance, amount));
        if (rows == 0) return false;
        // 每次余额变动都写一条流水，并记下变动后的余额（balance_after），可回溯
        writeLedger(userId, amount.negate(), "PAY", bizNo, remark);
        return true;
    }

    /** 退款入账：加余额并记一条 REFUND 流水 */
    @Transactional
    public WalletResponse refund(Long userId, BigDecimal amount, String bizNo, String remark) {
        return change(userId, amount, "REFUND", bizNo, remark);
    }

    private WalletResponse change(Long userId, BigDecimal amount, String type, String bizNo, String remark) {
        getOrCreate(userId);
        walletMapper.update(null, Wrappers.<Wallet>lambdaUpdate()
                .setSql("balance = balance + " + amount.toPlainString())
                .eq(Wallet::getUserId, userId));
        writeLedger(userId, amount, type, bizNo, remark);
        return getOrCreate(userId);
    }

    private void writeLedger(Long userId, BigDecimal amount, String type, String bizNo, String remark) {
        Wallet w = walletMapper.selectOne(Wrappers.<Wallet>lambdaQuery().eq(Wallet::getUserId, userId));
        WalletLedger l = new WalletLedger();
        l.setUserId(userId);
        l.setChangeType(type);
        l.setAmount(amount);
        l.setBalanceAfter(w.getBalance());
        l.setBizNo(bizNo);
        l.setRemark(remark);
        ledgerMapper.insert(l);
    }
}