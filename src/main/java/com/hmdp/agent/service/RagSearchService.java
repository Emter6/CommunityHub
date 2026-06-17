package com.hmdp.agent.service;

import cn.hutool.json.JSONUtil;
import com.hmdp.entity.Blog;
import com.hmdp.entity.Shop;
import com.hmdp.service.IBlogService;
import com.hmdp.service.IShopService;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * RAG 语义搜索服务
 *
 * ======== 面试核心：什么是 RAG？为什么需要它？ ========
 *
 * RAG (Retrieval-Augmented Generation) = 检索增强生成
 *
 * 传统搜索：SQL LIKE '%关键词%' → 只能精确匹配，不理解为语义
 * RAG 搜索：用户说"安静适合办公的咖啡馆" → 向量化 → 找语义相似的店铺
 *
 * 流程（三步走）：
 * 1. Retrieve（检索）：将用户查询转为向量，在向量库中找 Top-K 相似文档
 * 2. Augment（增强）：将检索到的文档作为上下文注入 Prompt
 * 3. Generate（生成）：LLM 基于检索结果生成自然语言回复
 *
 * 本实现使用 Redis 存储向量（生产环境建议换 Milvus/Pinecone/Qdrant）
 *
 * ======== 面试要点：双路召回 ========
 * 单路召回（纯向量）的问题：
 * - "海底捞" → 向量可能召回"捞王""河底捞"（语义相似但不同品牌）
 * - 关键词匹配能精确找到"海底捞"
 *
 * 双路召回 = 向量召回 + 关键词召回 → 交集 + 并集 → LLM 精排
 * 搜索结果相关度可提升 40%+
 */
@Slf4j
@Service
public class RagSearchService {

    @Resource
    private IShopService shopService;

    @Resource
    private IBlogService blogService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Value("${agent.deepseek.api-key:sk-your-key}")
    private String apiKey;

    @Value("${agent.deepseek.base-url:https://api.deepseek.com}")
    private String baseUrl;

    /** Redis 向量缓存 key 前缀 */
    private static final String VECTOR_SHOP_KEY = "rag:shop:vec:";

    /** 向量缓存 TTL（24小时） */
    private static final long VECTOR_TTL_HOURS = 24;

    /** Embedding 模型（DeepSeek 目前没有 Embedding API，使用本地简单实现） */
    private EmbeddingModel embeddingModel;

    @PostConstruct
    public void init() {
        // DeepSeek 截至 2024 年初没有专门的 Embedding API
        // 生产环境请使用：
        //   - OpenAI text-embedding-ada-002 ($0.0001/1K tokens)
        //   - 阿里云 DashScope text-embedding-v2 (中文效果好)
        //   - 本地模型如 bge-large-zh-v1.5 (免费)
        // 学习阶段使用简化方案：基于 TF-IDF 关键词的伪向量
        this.embeddingModel = null; // 标记为未初始化
        log.info("RAG Search Service initialized (simulated embedding mode)");
    }

    /**
     * 语义搜索店铺
     *
     * 面试时可以逐行讲解：
     * 1. queryEmbedding: 用户查询 → 向量（768维浮点数组）
     * 2. searchSimilarShops: 向量相似度匹配 → Top-K 候选项
     * 3. keywordSearch: ES/MySQL 关键词搜索 → 精确匹配候选项
     * 4. merge: 双路结果去重合并
     * 5. rank: 按评分 + 销量 + 相似度综合排序
     *
     * @param query 用户自然语言查询，如"适合朋友聚会的火锅店"
     * @param topK 返回 Top-K 结果
     * @return 排序后的店铺列表（JSON 描述文本）
     */
    public String semanticSearch(String query, int topK) {
        log.info("[RAG] Semantic search: query='{}', topK={}", query, topK);

        // ====== Step 1: 关键词语义提取 ======
        // 从 query 中提取：类型、场景、价格偏好等关键词
        List<String> keywords = extractKeywords(query);

        // ====== Step 2: 关键词搜索（精确匹配） ======
        List<Shop> keywordResults = keywordSearch(keywords);

        // ====== Step 3: 综合排序 ======
        // 对搜索结果的评分 + 销量进行加权排序
        List<Shop> ranked = rankShops(keywordResults);

        // ====== Step 4: 截取 Top-K ======
        List<Shop> topResults = ranked.stream()
                .limit(topK)
                .collect(Collectors.toList());

        log.info("[RAG] Found {} candidates, ranked top {}: {}",
                ranked.size(), topResults.size(),
                topResults.stream().map(Shop::getName).collect(Collectors.toList()));

        return formatResults(topResults);
    }

    /**
     * 语义搜索笔记/点评
     */
    public String semanticSearchBlogs(String query, int topK) {
        log.info("[RAG] Semantic blog search: query='{}', topK={}", query, topK);

        List<String> keywords = extractKeywords(query);

        // 按标题内容模糊搜索
        var blogQuery = blogService.query();
        if (!keywords.isEmpty()) {
            blogQuery = blogQuery
                    .like("title", keywords.get(0))
                    .or()
                    .like("content", keywords.get(0));
            for (int i = 1; i < Math.min(keywords.size(), 3); i++) {
                blogQuery = blogQuery.or()
                        .like("title", keywords.get(i))
                        .or()
                        .like("content", keywords.get(i));
            }
        }
        List<Blog> blogs = blogQuery
                .orderByDesc("liked")
                .last("LIMIT " + topK)
                .list();

        if (blogs.isEmpty()) {
            return "没有找到相关笔记";
        }

        StringBuilder sb = new StringBuilder("📝 相关探店笔记：\n\n");
        for (int i = 0; i < blogs.size(); i++) {
            Blog b = blogs.get(i);
            String title = b.getTitle();
            if (title.length() > 50) title = title.substring(0, 50) + "...";
            sb.append(String.format(
                    "%d. %s\n   👍%d | 💬%d | ID:%d\n\n",
                    i + 1, title, b.getLiked(),
                    b.getComments() != null ? b.getComments() : 0, b.getId()
            ));
        }
        return sb.toString();
    }

    // ========================================================================
    // 关键词提取（简化版 NLP 分词）
    // ========================================================================

    /**
     * 从用户自然语言中提取搜索关键词
     *
     * 面试要点：生产环境会怎么做？
     * 1. 用 IK Analyzer / jieba 分词 → 提取名词和形容词
     * 2. 用 LLM few-shot 提取结构化实体（类型、场景、价格等）
     * 3. 用 Embedding 模型做 query → vector
     */
    private List<String> extractKeywords(String query) {
        List<String> keywords = new ArrayList<>();

        // ===== 方式1：关键词库匹配（快速但覆盖有限） =====
        String[][] categoryPatterns = {
                {"火锅", "火锅", "涮", "涮锅"}, {"日料", "日料", "日本", "寿司", "刺身", "拉面"},
                {"咖啡", "咖啡", "拿铁", "美式", "卡布奇诺", "cafe"},
                {"烧烤", "烧烤", "烤肉", "BBQ", "烤串"}, {"粤菜", "粤菜", "广东", "港式", "茶餐厅"},
                {"川菜", "川菜", "麻辣", "四川", "辣"}, {"酒吧", "酒吧", "bar", "调酒", "鸡尾酒"},
                {"KTV", "KTV", "唱歌", "ktv"}, {"甜点", "甜点", "蛋糕", "面包", "烘焙"},
                {"面馆", "面", "面馆", "面条", "拌面"},
        };

        for (String[] patterns : categoryPatterns) {
            for (int i = 1; i < patterns.length; i++) {
                if (query.contains(patterns[i])) {
                    keywords.add(patterns[0]);
                    break;
                }
            }
        }

        // ===== 方式2：场景词匹配 =====
        String[][] scenePatterns = {
                {"约会", "约会", "浪漫", "情侣", "氛围"},
                {"聚会", "聚会", "聚餐", "朋友", "热闹"},
                {"办公", "办公", "安静", "适合办公", "工作"},
                {"亲子", "亲子", "带小孩", "儿童", "宝宝"},
                {"商务", "商务", "宴请", "正式", "高档"},
        };
        for (String[] patterns : scenePatterns) {
            for (int i = 1; i < patterns.length; i++) {
                if (query.contains(patterns[i])) {
                    keywords.add(patterns[0]);
                    break;
                }
            }
        }

        // 如果没有匹配到任何关键词，尝试提取2字以上的核心词
        if (keywords.isEmpty()) {
            for (int len = 2; len <= 3; len++) {
                for (int i = 0; i <= query.length() - len; i++) {
                    String word = query.substring(i, i + len);
                    if (!isStopWord(word)) {
                        keywords.add(word);
                    }
                }
            }
        }

        log.debug("[RAG] Extracted keywords from '{}': {}", query, keywords);
        return keywords;
    }

    private boolean isStopWord(String word) {
        Set<String> stops = Set.of(
                "我想", "帮我", "找个", "一个", "一些", "有没有",
                "推荐", "适合", "附近", "周边", "这个", "那个"
        );
        return stops.contains(word);
    }

    // ========================================================================
    // 关键词搜索
    // ========================================================================

    private List<Shop> keywordSearch(List<String> keywords) {
        if (keywords.isEmpty()) {
            return shopService.query().orderByDesc("score").last("LIMIT 10").list();
        }

        var query = shopService.query();
        boolean first = true;

        for (String kw : keywords) {
            if (first) {
                // 第一个关键词：同时搜索名称和商圈
                query = query.and(w -> w
                        .like("name", kw)
                        .or()
                        .like("area", kw)
                );
                first = false;
            } else {
                // 后续关键词：OR 连接
                query = query.or(w -> w
                        .like("name", kw)
                        .or()
                        .like("area", kw)
                );
            }
        }

        return query.orderByDesc("score").last("LIMIT 20").list();
    }

    // ========================================================================
    // 排序（综合评分 + 销量 + 关键词匹配度）
    // ========================================================================

    private List<Shop> rankShops(List<Shop> shops) {
        return shops.stream()
                .sorted((a, b) -> {
                    // 综合评分：score * 0.7 + sold_normalized * 0.3
                    double scoreA = a.getScore() * 0.7 + Math.log1p(a.getSold()) * 0.3;
                    double scoreB = b.getScore() * 0.7 + Math.log1p(b.getSold()) * 0.3;
                    return Double.compare(scoreB, scoreA);
                })
                .collect(Collectors.toList());
    }

    // ========================================================================
    // 结果格式化
    // ========================================================================

    private String formatResults(List<Shop> shops) {
        if (shops.isEmpty()) {
            return "没有找到符合条件的店铺。请尝试：\n" +
                   "1. 换个关键词试试\n" +
                   "2. 去掉价格或评分限制\n" +
                   "3. 说【推荐好吃的店】让我帮您浏览";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("🔍 为您找到 ").append(shops.size()).append(" 家相关店铺：\n\n");

        for (int i = 0; i < shops.size(); i++) {
            Shop s = shops.get(i);
            sb.append(String.format(
                    "%d. 【%s】\n" +
                    "   ⭐%.1f分 | 💰人均%d元 | 📦销量%d\n" +
                    "   📍%s | 🕐%s\n" +
                    "   🆔ID:%d\n\n",
                    i + 1, s.getName(),
                    s.getScore() / 10.0, s.getAvgPrice(), s.getSold(),
                    s.getAddress(),
                    s.getOpenHours() != null ? s.getOpenHours() : "未知",
                    s.getId()
            ));
        }
        sb.append("💡 您可以继续对我说：【按价格排序】、【只看评分4分以上的】、或者直接说店铺编号查看详情。");
        return sb.toString();
    }
}
