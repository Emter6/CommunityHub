# 黑马点评 Agent 学习实施计划

## 学习目标
通过为黑马点评添加 AI Agent 功能，系统掌握：
1. LangChain4j 与 Spring Boot 集成
2. Tool/Function Calling 模式
3. 多轮对话记忆管理
4. RAG 语义搜索
5. 流式响应体验
6. 工程化降级策略

---

## 第一阶段：Agent 基础设施（1-2小时）

### 目标
让 Agent 能听懂自然语言，自动调用现有业务API

### 新增文件清单

```
src/main/java/com/hmdp/agent/
├── config/
│   └── AgentConfig.java              # DeepSeek API 配置 + ChatModel Bean
├── tool/
│   ├── ShopTools.java                # 搜店铺、查详情、查类型
│   ├── BlogTools.java                # 查热门笔记、点赞排行
│   ├── VoucherTools.java             # 查优惠券
│   └── OrderTools.java              # 秒杀下单
├── service/
│   ├── AgentService.java            # 核心Agent逻辑（记忆+调用+生成）
│   └── IntentParser.java            # 意图识别 + 实体抽取
├── dto/
│   ├── ChatRequest.java             # 用户输入
│   ├── ChatResponse.java            # Agent回复
│   └── ToolResult.java              # 工具调用结果
├── memory/
│   └── ConversationMemory.java      # Redis对话历史管理
└── controller/
    └── AgentController.java         # REST + WebSocket 端点
```

### 依赖添加
```xml
<!-- LangChain4j -->
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j-open-ai</artifactId>
    <version>0.36.2</version>
</dependency>
<dependency>
    <groupId>dev.langchain4j</groupId>
    <artifactId>langchain4j</artifactId>
    <version>0.36.2</version>
</dependency>
<!-- WebSocket -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-websocket</artifactId>
</dependency>
```

### 核心代码结构

#### AgentConfig.java
```java
@Configuration
public class AgentConfig {
    @Value("${agent.deepseek.api-key}")
    private String apiKey;
    
    @Bean
    public ChatLanguageModel chatModel() {
        return OpenAiChatModel.builder()
            .baseUrl("https://api.deepseek.com")
            .apiKey(apiKey)
            .modelName("deepseek-chat")
            .temperature(0.3)  // 低温度保证工具调用准确
            .build();
    }
    
    @Bean
    public Agent agent(ChatLanguageModel model, List<Tool> tools, ChatMemory memory) {
        return AiServices.builder(Agent.class)
            .chatLanguageModel(model)
            .tools(tools)
            .chatMemory(memory)
            .build();
    }
}
```

#### ShopTools.java（工具类示例）
```java
@Component
public class ShopTools {
    @Resource
    private IShopService shopService;
    
    @Tool("搜索餐厅：按类型、名称、价格范围、评分筛选")
    public List<ShopDTO> searchRestaurants(
        @P("餐厅类型，如：火锅、日料、咖啡") String type,
        @P("关键词，可选") String keyword,
        @P("最低价格") Integer minPrice,
        @P("最高价格") Integer maxPrice,
        @P("最低评分1-5") Integer minScore) {
        // 调用现有业务逻辑，封装为Agent可用的工具
    }
    
    @Tool("查询餐厅详细信息，包括地址、营业时间、评分")
    public ShopDTO getRestaurantDetail(
        @P("餐厅ID") Long id) {
        Result result = shopService.queryById(id);
        // 转换并返回
    }
}
```

### 学习要点
- `@Tool` 注解让大模型知道可以调用什么函数
- `@P` 注解描述参数，大模型据此填充参数
- `AiServices` 自动管理 prompt 构建和工具调用循环

---

## 第二阶段：多轮对话记忆（30分钟）

### 目标
让 Agent 记住上下文，支持 "换个安静点的" 这种承接性对话

### 实现
```java
@Configuration
public class MemoryConfig {
    @Bean
    public ChatMemoryStore chatMemoryStore(StringRedisTemplate redis) {
        return new RedisChatMemoryStore(redis, "agent:memory:");
    }
}

// RedisChatMemoryStore 实现 ChatMemoryStore 接口
// key: agent:memory:{sessionId}
// value: JSON数组 [{role, content}, ...]
// TTL: 30分钟自动过期
```

### 学习要点
- `ChatMemory` 是 LangChain4j 的上下文管理抽象
- 每次对话自动携带最近N轮历史
- Redis TTL 防止无限膨胀

---

## 第三阶段：RAG 语义搜索（1-2小时）

### 目标
搜索不再靠关键词匹配，而是真正理解 "安静适合办公的咖啡馆"

### 架构：双路召回
```
用户 query → 向量化(Embedding) → Milvus(语义召回)
                                → Elasticsearch(关键词召回)
              ↓
        合并去重 → LLM 精排 → 生成推荐回复
```

### 简化实现（学习阶段）
使用 Redis 存储向量（避免部署 Milvus 的复杂度）：
```java
// 1. 商店特征文本提取
String shopFeature = String.format(
    "%s 位于%s 类型%s 均价%d元 评分%d 标签：%s",
    shop.getName(), shop.getArea(), typeName, 
    shop.getAvgPrice(), shop.getScore()/10, tags
);

// 2. 调用 Embedding API 生成向量
float[] vector = embeddingModel.embed(shopFeature).vector();

// 3. 存入 Redis (使用 Redis Stack 的 VECTOR 类型)
redis.opsForValue().set("shop:vec:" + shopId, vector);

// 4. 查询时做余弦相似度计算
List<ShopScore> candidates = vectorSearch(query, topK=20);
```

### 学习要点
- Embedding 将文本转为数学向量
- 向量相似度 = 语义相似度
- 双路召回 = 语义理解 + 精确匹配互补

---

## 第四阶段：流式响应 + WebSocket（30分钟）

### 目标
像 ChatGPT 一样逐字推送回复，不等完整生成

### 实现
```java
@Controller
public class StreamingController {
    @MessageMapping("/agent/chat")
    public void chat(SimpMessageHeaderAccessor header, ChatRequest request) {
        String sessionId = header.getSessionId();
        
        // 流式生成
        agent.chatStream(request.getMessage())
            .onNext(token -> messagingTemplate
                .convertAndSendToUser(sessionId, "/queue/agent/stream", token))
            .onComplete(() -> messagingTemplate
                .convertAndSendToUser(sessionId, "/queue/agent/done", "✓"));
    }
}
```

### 学习要点
- WebSocket 双向通信，免去轮询
- 流式输出让首字延迟 < 200ms
- STOMP 协议简化 Spring WebSocket 开发

---

## 第五阶段：工程化降级（30分钟）

### 降级策略
```java
public class AgentFallbackHandler {
    public String handle(Exception e, String userInput) {
        if (e instanceof TimeoutException || e instanceof ConnectException) {
            log.warn("大模型不可用，切换到关键词匹配");
            return keywordBasedSearch(userInput);  // 回退到原始逻辑
        }
        if (e instanceof RateLimitException) {
            return "当前咨询较多，请稍后再试~";
        }
        return "抱歉，我暂时无法理解您的问题，请换个方式描述";
    }
}
```

---

## 配置文件修改 (application.yaml)

```yaml
agent:
  deepseek:
    api-key: ${DEEPSEEK_API_KEY:your-key-here}
    model: deepseek-chat
  memory:
    max-rounds: 10        # 最多保留10轮对话
    ttl-minutes: 30       # 30分钟过期
  fallback:
    enabled: true         # 降级开关
```

---

## 验证方法

### 1. 单元测试用例
```java
@Test
void testSearchRestaurants_byNaturalLanguage() {
    String reply = agentService.chat("找个明天晚上8点适合约会的日料店");
    assertThat(reply).contains("评分");  // 返回了搜索结果
}

@Test  
void testMultiTurnContext() {
    agentService.chat("推荐附近的火锅店");
    String reply = agentService.chat("第一个的评分怎么样");
    assertThat(reply).contains("评分");  // 能理解"第一个"指代前一轮结果
}
```

### 2. 手动测试
```bash
# 启动项目
mvn spring-boot:run

# 测试基本对话
curl -X POST http://localhost:8081/agent/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "推荐3家评分高的火锅店"}'

# 测试多轮对话（带上sessionId）
curl -X POST http://localhost:8081/agent/chat \
  -H "Content-Type: application/json" \
  -d '{"message": "第一个有什么优惠券", "sessionId": "xxx"}'
```
