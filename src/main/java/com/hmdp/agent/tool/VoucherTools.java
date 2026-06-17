package com.hmdp.agent.tool;

import com.hmdp.dto.Result;
import com.hmdp.entity.Voucher;
import com.hmdp.service.IVoucherService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.List;

/**
 * 优惠券相关工具集
 *
 * 面试要点：
 * - 用户最终目的是"下单消费"，优惠券是促成转化的关键
 * - 普通券 vs 秒杀券：普通券随时用，秒杀券有库存和时间限制
 * - Agent 需要能帮用户找到"最划算的优惠券"
 */
@Slf4j
@Component
public class VoucherTools {

    @Resource
    private IVoucherService voucherService;

    /**
     * 查询某个店铺的可用优惠券
     */
    @Tool("查询某店铺的可用优惠券：包括普通券和秒杀券，显示每张券的优惠金额和使用规则")
    public String queryVouchersByShop(
            @P("店铺ID，数字类型") Long shopId) {

        log.info("[Agent Tool] queryVouchersByShop called: shopId={}", shopId);
        Result result = voucherService.queryVoucherOfShop(shopId);
        if (!result.getSuccess() || result.getData() == null) {
            return "该店铺暂无可用优惠券";
        }

        @SuppressWarnings("unchecked")
        List<Voucher> vouchers = (List<Voucher>) result.getData();
        if (vouchers.isEmpty()) {
            return "该店铺暂无可用优惠券";
        }

        StringBuilder sb = new StringBuilder("🎫 该店铺可用优惠券（" + vouchers.size() + "张）：\n\n");
        for (int i = 0; i < vouchers.size(); i++) {
            Voucher v = vouchers.get(i);
            // type==1 为秒杀券
            String typeLabel = (v.getType() != null && v.getType() == 1) ? "⚡秒杀" : "📋普通";
            // 库存信息
            String stockInfo = "";
            if (v.getStock() != null) {
                stockInfo = v.getStock() > 0 ? "库存:" + v.getStock() : "已抢光";
            }
            sb.append(String.format(
                    "%d. %s %s\n" +
                    "   💰 支付%d元 | 抵扣%d元 | %s\n",
                    i + 1, v.getTitle(), typeLabel,
                    v.getPayValue() != null ? v.getPayValue() : 0,
                    v.getActualValue() != null ? v.getActualValue() : 0,
                    stockInfo
            ));
            // 秒杀时间窗口
            if (v.getBeginTime() != null && v.getEndTime() != null) {
                sb.append(String.format("   ⏰ %s ~ %s\n",
                        v.getBeginTime().toString(), v.getEndTime().toString()));
            }
            sb.append("\n");
        }
        return sb.toString();
    }
}
