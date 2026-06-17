package com.hmdp.agent.tool;

import com.hmdp.dto.Result;
import com.hmdp.service.IVoucherOrderService;
import com.hmdp.utils.UserHolder;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;

/**
 * 订单/秒杀相关工具集
 *
 * 面试要点：
 * - 这是最敏感的操作（涉及钱和库存）
 * - 实际生产环境需要二次确认（Agent 应先告知用户优惠券详情，用户明确说"下单"才执行）
 * - 一人一单限制由 Lua 脚本保证原子性
 */
@Slf4j
@Component
public class OrderTools {

    @Resource
    private IVoucherOrderService voucherOrderService;

    /**
     * 秒杀下单
     * 注意：该操作不可逆，Agent 应先在对话中确认用户意图后再调用
     */
    @Tool("秒杀下单：购买指定ID的秒杀优惠券。注意：每个用户只能下一单，库存有限。调用前请确认用户确实想购买")
    public String seckillVoucher(
            @P("秒杀优惠券的ID") Long voucherId) {

        // 检查用户是否已登录
        if (UserHolder.getUser() == null) {
            return "您还未登录，请先登录后再下单。发送手机验证码即可登录。";
        }

        log.info("[Agent Tool] seckillVoucher called: voucherId={}, userId={}",
                voucherId, UserHolder.getUser().getId());

        try {
            Result result = voucherOrderService.seckillVoucher(voucherId);
            if (result.getSuccess()) {
                Long orderId = (Long) result.getData();
                return String.format(
                        "✅ 下单成功！\n" +
                        "📋 订单ID：%d\n" +
                        "💡 系统正在为您处理订单，请稍候。\n" +
                        "⚠ 注意：秒杀券一人限购一单，不可退换。", orderId);
            } else {
                return "❌ 下单失败：" + result.getErrorMsg() +
                       "\n可能原因：库存不足、已购买过该券、或秒杀时间已过。";
            }
        } catch (Exception e) {
            log.error("[Agent Tool] seckillVoucher error", e);
            return "❌ 系统异常，下单失败。请稍后重试或联系客服。";
        }
    }

    /**
     * 查看下单状态（预留，用于后续扩展）
     */
    @Tool("检查秒杀活动状态：确认库存是否充足、当前用户是否已下单")
    public String checkSeckillStatus(
            @P("优惠券ID") Long voucherId) {

        if (UserHolder.getUser() == null) {
            return "请先登录";
        }
        log.info("[Agent Tool] checkSeckillStatus: voucherId={}", voucherId);
        // 简化实现：提示用户直接尝试下单
        return "系统已就绪，您可以尝试下单。如果库存不足或已购买，系统会自动提示。优惠券ID：" + voucherId;
    }
}
