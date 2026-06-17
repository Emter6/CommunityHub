# 邻里生活服务平台 (Neighborhood Life Service Platform)

基于 Spring Boot 实现的本地生活服务平台后端项目，为社区居民提供商铺信息、优惠券秒杀、社交互动及 AI 智能助手等一站式生活服务。

## 技术栈

| 技术 | 版本 | 说明 |
|------|------|------|
| Spring Boot | 2.3.12.RELEASE | 后端框架 |
| Spring Data Redis | 2.6.2 | Redis 数据访问 |
| MyBatis Plus | 3.4.3 | ORM 框架 |
| MySQL | 5.1.47 | 关系型数据库 |
| Redisson | 3.13.6 | 分布式锁 |
| LangChain4j | 0.36.2 | AI Agent 开发框架 |
| WebSocket | - | 流式对话支持 |
| Hutool | 5.7.17 | 工具类库 |

## 项目结构

```
hm-dianping/
├── src/main/java/com/hmdp/
│   ├── HmDianPingApplication.java    # 启动类
│   ├── agent/                         # AI Agent 模块│├──探员 /                         # AI探模块
│   │   ├── config/                    # Agent 配置││├──config /                    # 探员配置
│   │   ├── controller/                # Agent 控制器
│   │   ├── dto/                       # Agent 数据传输对象
│   │   ├── memory/                    # 对话记忆
│   │   ├── service/                   # Agent 服务││├──处 /                   # 探员服务
│   │   └── tool/                      # Agent 工具函数
│   ├── config/                        # 全局配置
│   ├── controller/                    # REST API 控制器
│   ├── dto/                           # 数据传输对象
│   ├── entity/                        # 数据库实体
│   ├── mapper/                        # MyBatis Mapper│├──mapper/ # MyBatis mapper
│   ├── service/                       # 业务服务层
│   │   └── impl/                      # 服务实现
│   └── utils/                         # 工具类
├── src/main/resources/   ├──src / main /资源/
│   ├── db/hmdp.sql                    # 数据库初始化脚本
│   ├── mapper/                        # MyBatis XML 映射│├──mapper/ # MyBatis XML
│   ├── application.dev.yaml           # 开发环境配置模板
│   ├── seckill.lua                    # 秒杀 Lua 脚本
│   └── unLock.lua                     # 解锁 Lua 脚本
└── pom.xml                            # Maven 依赖管理
```

## 核心功能

### 1. 用户模块
- 用户注册/登录
- 短信验证码登录
- Token 令牌认证
- 用户信息管理

### 2. 商铺模块
- 商铺 CRUD
- 商铺分类管理
- Redis 缓存优化

### 3. 优惠券模块
- 普通优惠券管理
- 秒杀优惠券管理
- 库存扣减（Redis + Lua）   - 库存扣减（Redis   Lua）- 库存扣减（Redis   Lua）   - 库存扣减（Redis   Lua）- 库存扣减（Redis   Lua）   - 库存扣减（Redis   Lua）- 库存扣减（Redis   Lua）   - 库存扣减（Redis   Lua）

### 4. 订单模块
- 优惠券订单创建
- 分布式锁防超卖
- 订单状态管理

### 5. 社交模块
- 博客发布/浏览
- 博客评论
- 用户关注/取消关注

### 6. AI Agent 模块
- 智能问答助手
- 多工具调用（商铺、优惠券、订单、博客）
- 对话记忆管理
- WebSocket 流式响应

## 快速开始

### 环境要求

- JDK 11+   - JDK 11—JDK 11—JDK 11- JDK 11    - JDK 11—JDK 11—JDK 11- JDK 11    - JDK 11—JDK 11—JDK 11- JDK 11    - JDK 11—JDK 11—JDK 11
- Maven 3.6+   - Maven 3.6- Maven 3.6
- MySQL 5.7+   - MySQL 5.7
- Redis 6.0+

### 步骤 1：初始化数据库

```bash   ”“bash
# 创建数据库
CREATE DATABASE hmdp CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;创建数据库字符集utf8mb4整理utf8mb4_unicode_ci

# 导入初始化脚本
mysql -u root -p hmdp < src/main/resources/db/hmdp.sql
```

### 步骤 2：配置应用

复制开发环境配置文件并修改：

```bash   ”“bash
# Windows   #窗口
copy src\main\resources\application.dev.yaml src\main\resources\application.yaml复制src\main\resources\application.dev.yaml

# Linux/Mac
cp src/main/resources/application.dev.yaml src/main/resources/application.yaml
```

编辑 `application.yaml`，填写以下配置：

```yaml   “‘yaml   ’”yaml “ &lsquo yaml
spring:
  datasource:
    password: YOUR_DB_PASSWORD    # MySQL 密码
  redis:
    password: YOUR_REDIS_PASSWORD # Redis 密码（如有）

agent:
  deepseek:
    api-key: YOUR_API_KEY         # AI API Key
    base-url: YOUR_API_BASE_URL   # AI 服务地址
    model: YOUR_MODEL_NAME        # 使用的模型名称
```

### 步骤 3：运行项目

```bash
# 开发模式运行
mvn spring-boot:run

# 或打包后运行
mvn clean package   MVN清洁包
java -jar target/hm-dianping-0.0.1-SNAPSHOT.jar
```

项目启动后访问：http://localhost:8081

## API 接口示例

### 用户登录

```bash   ”“bash   “bash”;“bash
POST /user/login   POST / user /登录POST /user/login POST /user/ xinxin.com
Content-Type: application/json内容类型:application / json

{
  "phone": "13800138000",   "phone": "13800138000","phone": "13800138000",   "phone": "13800138000",
  "code": "123456"   "code": "123456""code": "123456"   "code": "123456"
}
```

### 获取商铺列表

```bash   ”“bash   “bash”;“bash
GET /shop/type/{typeId}   GET /商店/类型/{类型id}
```

### 秒杀优惠券

```bash   ”“bash   “bash”;“bash
POST /voucher-order/seckill/{voucherId}POST / voucher-order /秒杀/ {voucherId}POST /voucher-order/seckill/{voucherId}POST /voucher-order/“/”/{voucherId}
```

### AI 智能对话（WebSocket）

```bash   ”“bash   “bash”;“bash
# WebSocket 连接
ws://localhost:8081/agent/chatws: / / localhost: 8081 /代理/聊天

# 发送消息
{
  "message": "帮我推荐几家好吃的川菜馆"
}
```

## 核心技术亮点

### 1. Redis 缓存优化
- 缓存预热策略
- 缓存穿透/击穿/雪崩解决方案
- 自定义缓存工具类 `CacheClient`

### 2. 分布式锁实现
- 基于 Redisson 的可重入锁
- 基于 Redis + Lua 的简易分布式锁
- 秒杀场景的超卖防护

### 3. 秒杀优化
- Redis 预减库存
- Lua 脚本保证原子性
- 消息队列异步处理（可选）

### 4. AI Agent 集成
- LangChain4j 框架构建智能助手
- 多工具函数调用
- 对话上下文记忆
- WebSocket 流式响应

## 目录说明

| 目录 | 说明 |
|------|------|
| `docs/` | 学习文档和面试指南 |
| `src/main/java/com/hmdp/agent/` | AI Agent 相关代码 |
| `src/main/java/com/hmdp/utils/` | 通用工具类 |
| `src/main/resources/db/` | 数据库脚本 |
| `src/main/resources/mapper/` | MyBatis 映射文件 |

## License   # #许可证

MIT License   与条款
