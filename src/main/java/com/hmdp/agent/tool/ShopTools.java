package com.hmdp.agent.tool;

import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.entity.ShopType;
import com.hmdp.service.IShopService;
import com.hmdp.service.IShopTypeService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.annotation.Resource;
import java.util.*;

/**
 * 店铺相关工具集
 *
 * 面试要点：每个 @Tool 注解的方法就是大模型可以调用的"函数"
 * @P 注解描述参数含义，大模型会根据描述自动从用户输入中提取参数值
 */
@Slf4j
@Component
public class ShopTools {

    @Resource
    private IShopService shopService;

    @Resource
    private IShopTypeService shopTypeService;

    /** 店铺类型名称 → ID 的映射缓存 */
    private final Map<String, Long> typeNameMap = new LinkedHashMap<>();

    /**
     * 搜索餐厅 / 商铺
     * 大模型从用户自然语言中提取参数并调用此方法
     *
     * @param type     餐厅类型名称，如"火锅""日料""咖啡""KTV"，可选
     * @param keyword  搜索关键词，可选
     * @param minPrice 最低人均价格，可选
     * @param maxPrice 最高人均价格，可选
     * @param minScore 最低评分(1-5)，可选
     * @param area     商圈名称，如"运河上街""大关"，可选
     * @return 符合条件的店铺列表（JSON格式文字描述）
     */
    @Tool("搜索餐厅/商铺：根据类型、关键词、价格区间、评分、商圈等条件筛选")
    public String searchRestaurants(
            @P("餐厅类型名称，如火锅、日料、咖啡、KTV。如果不确定类型，传空字符串") String type,
            @P("搜索关键词，用于匹配店铺名称。不确定时传空字符串") String keyword,
            @P("最低人均价格，单位元。用户未提及时传null") Integer minPrice,
            @P("最高人均价格，单位元。用户未提及时传null") Integer maxPrice,
            @P("最低评分，范围1-5。用户未提及时传null") Integer minScore,
            @P("商圈名称，如运河上街、大关。不确定时传空字符串") String area) {

        log.info("[Agent Tool] searchRestaurants called: type={}, keyword={}, minPrice={}, maxPrice={}, minScore={}, area={}",
                type, keyword, minPrice, maxPrice, minScore, area);

        // 1. 类型名称转ID
        Long typeId = resolveTypeId(type);

        // 2. 构建查询条件（使用 MyBatis-Plus 链式查询）
        var query = shopService.query();

        // 按类型筛选（精确匹配）
        if (typeId != null) {
            query = query.eq("type_id", typeId);
        }

        // 按名称关键词搜索（模糊匹配）
        if (keyword != null && !keyword.isEmpty()) {
            query = query.like("name", keyword);
        }

        // 按价格区间筛选
        if (minPrice != null) {
            query = query.ge("avg_price", minPrice);
        }
        if (maxPrice != null) {
            query = query.le("avg_price", maxPrice);
        }

        // 按评分筛选（数据库存的是评分×10，如4.8分存48）
        if (minScore != null) {
            query = query.ge("score", minScore * 10);
        }

        // 按商圈筛选（模糊匹配）
        if (area != null && !area.isEmpty()) {
            query = query.like("area", area);
        }

        // 3. 按评分降序，取前5条
        List<Shop> shops = query.orderByDesc("score").last("LIMIT 5").list();

        // 4. 格式化输出给大模型
        if (shops.isEmpty()) {
            return "未找到符合条件的店铺。建议扩大搜索范围（降低价格/评分要求，或去掉类型限制）。";
        }

        return formatShopList(shops);
    }

    /**
     * 查询单个店铺的详细信息
     */
    @Tool("查询店铺详情：根据店铺ID获取完整信息，包括地址、营业时间、评分、均价")
    public String getShopDetail(
            @P("店铺ID，数字类型") Long shopId) {

        log.info("[Agent Tool] getShopDetail called: id={}", shopId);
        Result result = shopService.queryById(shopId);
        if (!result.getSuccess() || result.getData() == null) {
            return "未找到ID为 " + shopId + " 的店铺";
        }
        Shop shop = (Shop) result.getData();
        String typeName = getTypeNameById(shop.getTypeId());
        return String.format(
                "【%s】\n" +
                "📍 地址：%s\n" +
                "🏷 类型：%s | 商圈：%s\n" +
                "⭐ 评分：%.1f分 | 💬 %d条评论\n" +
                "💰 人均：%d元 | 📦 销量：%d\n" +
                "🕐 营业时间：%s\n" +
                "🆔 店铺ID：%d",
                shop.getName(),
                shop.getAddress(),
                typeName, shop.getArea() != null ? shop.getArea() : "未知",
                shop.getScore() / 10.0, shop.getComments(),
                shop.getAvgPrice(), shop.getSold(),
                shop.getOpenHours() != null ? shop.getOpenHours() : "未知",
                shop.getId()
        );
    }

    /**
     * 查询所有可选的店铺类型（快决定"吃什么"时用）
     */
    @Tool("列出所有可选的餐厅/商铺类型，当用户说'随便''不知道吃什么'时调用")
    public String listShopTypes() {
        Result result = shopTypeService.queryShopTypeList();
        if (!result.getSuccess() || result.getData() == null) {
            return "无法获取店铺类型列表";
        }
        @SuppressWarnings("unchecked")
        List<ShopType> types = (List<ShopType>) result.getData();
        StringBuilder sb = new StringBuilder("可选类型：\n");
        for (int i = 0; i < types.size(); i++) {
            ShopType t = types.get(i);
            sb.append(String.format("%d. %s\n", i + 1, t.getName()));
            typeNameMap.put(t.getName(), t.getId());
        }
        return sb.toString();
    }

    // ===== 内部辅助方法 =====

    private String formatShopList(List<Shop> shops) {
        StringBuilder sb = new StringBuilder("为您找到 " + shops.size() + " 家店铺：\n\n");
        for (int i = 0; i < shops.size(); i++) {
            Shop s = shops.get(i);
            String typeName = getTypeNameById(s.getTypeId());
            sb.append(String.format(
                    "%d. 【%s】[ID:%d]\n" +
                    "   ⭐%.1f分 | 💰人均%d元 | 💬%d评论\n" +
                    "   📍%s | 🏷%s\n\n",
                    i + 1, s.getName(), s.getId(),
                    s.getScore() / 10.0, s.getAvgPrice(), s.getComments(),
                    s.getAddress(), typeName
            ));
        }
        return sb.toString();
    }

    private Long resolveTypeId(String typeName) {
        if (typeName == null || typeName.isEmpty()) return null;
        // 精确匹配
        if (typeNameMap.containsKey(typeName)) {
            return typeNameMap.get(typeName);
        }
        // 模糊匹配
        for (Map.Entry<String, Long> entry : typeNameMap.entrySet()) {
            if (entry.getKey().contains(typeName) || typeName.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private String getTypeNameById(Long typeId) {
        for (Map.Entry<String, Long> entry : typeNameMap.entrySet()) {
            if (entry.getValue().equals(typeId)) return entry.getKey();
        }
        return "未知";
    }
}
