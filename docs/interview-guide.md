# 面试八股大全 — 基于 hm-dianping 项目

> 涵盖 Java 基础、Spring Boot、MySQL、Redis、AI Agent、项目设计六大板块，共 80+ 高频面试题。
> 每道题给出**简洁版答案**（适合快速背诵）+ **深入版答案**（适合追问时展开）。

---

## 目录

- [第一章：Java 基础](#第一章java-基础)
- [第二章：Spring Boot / Spring MVC](#第二章spring-boot--spring-mvc)
- [第三章：MySQL 数据库](#第三章mysql-数据库)
- [第四章：Redis（重点）](#第四章redis重点)
- [第五章：AI Agent 相关](#第五章ai-agent-相关)
- [第六章：项目设计与场景题](#第六章项目设计与场景题)
- [附录：高频手撕代码题](#附录高频手撕代码题)

---

## 第一章：Java 基础

### 1.1 集合框架

#### Q1: ArrayList 和 LinkedList 的区别？

**简洁版**：
- ArrayList 基于**动态数组**，支持随机访问（O(1)），尾部插入 O(1)，中间插入/删除 O(n)
- LinkedList 基于**双向链表**，不支持随机访问（O(n)），头尾插入/删除 O(1)，中间插入/删除 O(n)
- 实际开发中 ArrayList 用得更多，因为 CPU 缓存对连续内存更友好

**深入版（追问：ArrayList 扩容机制）**：
```
1. 初始容量默认 10（首次 add 时创建）
2. 扩容时新容量 = 旧容量 * 1.5（右移一位 + 旧容量）
3. 通过 Arrays.copyOf() 复制到新数组
4. 建议：如果知道大致数量，用 new ArrayList<>(初始容量) 避免多次扩容
```

#### Q2: HashMap 的底层原理？

**简洁版**：
- JDK 8：数组 + 链表 + 红黑树
- 默认初始容量 16，负载因子 0.75
- 链表长度 ≥ 8 且数组长度 ≥ 64 时，链表转红黑树
- 红黑树节点 ≤ 6 时退化为链表
- 线程不安全，多线程用 ConcurrentHashMap

**深入版（追问：put 流程）**：
```
1. 计算 key 的 hash：(h = key.hashCode()) ^ (h >>> 16)  —— 高位参与运算减少碰撞
2. 定位桶：(n - 1) & hash  —— 等价于 hash % n，但位运算更快
3. 桶为空 → 直接放入
4. 桶不为空：
   a. key 相同（equals 判断）→ 覆盖 value
   b. 是 TreeNode → 红黑树插入
   c. 是链表 → 尾插法插入，链表长度 ≥ 8 且数组长度 ≥ 64 → 树化
5. 超过阈值（容量 * 负载因子）→ 扩容为原来 2 倍
```

#### Q3: ConcurrentHashMap 的原理？

**简洁版**：
- JDK 7：Segment 分段锁（锁住一个桶段）
- JDK 8：CAS + synchronized（锁住单个桶的头节点），粒度更细，并发度更高

**深入版**：
```
JDK 8 的 put 流程：
1. 计算 hash，定位桶
2. 桶为空 → CAS 写入（无锁）
3. 桶不为空 → synchronized 锁住头节点，链表/红黑树插入
4. 链表长度 ≥ 8 → 树化
5. 扩容时多线程协助迁移（transfer 方法）
```

---

### 1.2 多线程与并发

#### Q4: 线程池的核心参数？

**简洁版**：
```java
new ThreadPoolExecutor(
    corePoolSize,      // 核心线程数（常驻）
    maximumPoolSize,   // 最大线程数
    keepAliveTime,     // 非核心线程空闲存活时间
    unit,              // 时间单位
    workQueue,         // 任务队列
    threadFactory,     // 线程工厂
    handler            // 拒绝策略
);
```

**拒绝策略**（4 种）：
| 策略 | 行为 |
|------|------|
| AbortPolicy（默认） | 抛出 RejectedExecutionException |
| CallerRunsPolicy | 由提交任务的线程执行 |
| DiscardPolicy | 静默丢弃 |
| DiscardOldestPolicy | 丢弃队列中最老的任务 |

**深入版（追问：线程池大小怎么设？）**：
```
CPU 密集型：线程数 = CPU 核心数 + 1
IO 密集型：线程数 = CPU 核心数 * 2（或根据 IO 等待比例计算）
实际生产中需要压测调整，没有万能公式
```

#### Q5: synchronized 和 ReentrantLock 的区别？

| 维度 | synchronized | ReentrantLock |
|------|-------------|---------------|
| 实现 | JVM 内置（monitorenter/monitorexit） | JDK API（AQS） |
| 锁释放 | 自动释放 | 必须手动 unlock（finally 中） |
| 可中断 | 不可中断 | lockInterruptibly() 可中断 |
| 公平锁 | 非公平 | 可选公平/非公平 |
| 条件变量 | 只有 wait/notify | 多个 Condition |
| 锁升级 | 偏向锁 → 轻量级锁 → 重量级锁 | 无 |

#### Q6: CAS 是什么？有什么问题？

**简洁版**：
- CAS = Compare And Swap，比较并交换，是乐观锁的实现方式
- 三个操作数：内存值 V、预期值 A、新值 B，只有 V == A 时才将 V 更新为 B
- 问题：ABA 问题（用版本号解决）、自旋开销大、只能保证一个变量的原子性

#### Q7: volatile 关键字的作用？

**简洁版**：
- **可见性**：修改后立即刷新到主内存，其他线程读取时从主内存获取
- **有序性**：禁止指令重排序（通过内存屏障）
- **不保证原子性**：i++ 在 volatile 下仍然不安全

**深入版（追问：DCL 单例为什么要加 volatile？）**：
```java
// DCL 双重检查锁单例
private static volatile Singleton instance;

public static Singleton getInstance() {
    if (instance == null) {                    // 第一次检查
        synchronized (Singleton.class) {
            if (instance == null) {            // 第二次检查
                instance = new Singleton();    // 这行代码不是原子操作！
            }
        }
    }
    return instance;
}
// new Singleton() 分三步：①分配内存 ②初始化 ③引用赋值
// 不加 volatile 可能重排为 ①③②，其他线程拿到未初始化的对象
```

---

### 1.3 JVM

#### Q8: JVM 内存模型（运行时数据区）？

```
┌──────────────────────────────────────┐
│              JVM 内存                 │
├──────────────┬───────────────────────┤
│  线程私有      │    线程共享            │
├──────────────┤───────────────────────┤
│ 程序计数器     │  堆（Heap）            │
│ 虚拟机栈       │   ├── 新生代           │
│ 本地方法栈     │   │   ├── Eden        │
│              │   │   ├── Survivor From │
│              │   │   └── Survivor To   │
│              │   └── 老年代            │
│              │  方法区（元空间）         │
└──────────────┴───────────────────────┘
```

#### Q9: 垃圾回收算法有哪些？

| 算法 | 原理 | 优缺点 |
|------|------|--------|
| 标记-清除 | 标记存活对象，清除未标记 | 简单，但产生内存碎片 |
| 标记-整理 | 标记后将存活对象向一端移动 | 无碎片，但移动开销大 |
| 复制算法 | 将内存分两块，存活对象复制到另一块 | 无碎片，但浪费一半空间 |
| 分代收集 | 新生代用复制算法，老年代用标记-清除/整理 | 主流方案 |

**追问：常见的垃圾回收器？**
```
Serial：单线程，适合小堆
Parallel：多线程，吞吐量优先（JDK 8 默认）
CMS：并发标记清除，低延迟（已废弃）
G1：分 Region，兼顾吞吐和延迟（JDK 9+ 默认）
ZGC：超低延迟（< 10ms），适合大堆
```

#### Q10: 什么是类加载机制？双亲委派模型？

**简洁版**：
```
加载 → 验证 → 准备 → 解析 → 初始化

双亲委派：类加载时先委托父加载器，父加载器无法加载时才自己加载
好处：避免类重复加载，保护核心类不被篡改

类加载器层级：
Bootstrap → Extension → Application → 自定义
```

---

## 第二章：Spring Boot / Spring MVC

### 2.1 IOC 与 AOP

#### Q11: 什么是 IOC？什么是 DI？

**简洁版**：
- IOC（控制反转）：对象的创建和管理权从程序员交给 Spring 容器
- DI（依赖注入）：Spring 通过构造器/setter/字段注入的方式，把依赖对象传给需要的地方
- 好处：解耦、方便测试、便于管理对象生命周期

#### Q12: Spring Bean 的作用域有哪些？

| 作用域 | 说明 |
|--------|------|
| singleton（默认） | 每个 IOC 容器中只有一个实例 |
| prototype | 每次请求创建一个新实例 |
| request | 每个 HTTP 请求一个实例 |
| session | 每个 HTTP Session 一个实例 |

#### Q13: Spring Bean 的生命周期？

```
1. 实例化（反射创建对象）
2. 属性赋值（依赖注入）
3. Aware 接口回调（BeanNameAware、BeanFactoryAware 等）
4. BeanPostProcessor.postProcessBeforeInitialization()
5. 初始化（@PostConstruct → InitializingBean → init-method）
6. BeanPostProcessor.postProcessAfterInitialization()（AOP 代理在此创建）
7. 使用
8. 销毁（@PreDestroy → DisposableBean → destroy-method）
```

#### Q14: AOP 的原理？

**简洁版**：
- AOP = 面向切面编程，用于抽取横切关注点（日志、事务、权限）
- Spring AOP 基于**动态代理**：
  - 目标类有接口 → JDK 动态代理（基于接口）
  - 目标类无接口 → CGLIB 代理（基于继承，生成子类）
- 项目中 `@EnableAspectJAutoProxy(exposeProxy = true)` 暴露代理对象，解决自调用事务失效问题

**追问：AOP 的通知类型？**
```
@Before    —— 前置通知
@After     —— 后置通知（无论是否异常都执行）
@AfterReturning —— 返回通知
@AfterThrowing  —— 异常通知
@Around    —— 环绕通知（最灵活，可以控制是否执行目标方法）
```

#### Q15: Spring 事务失效的常见场景？

```
1. 方法不是 public 的（Spring AOP 只能代理 public 方法）
2. 自调用：同类中 A 方法调 B 方法，B 的 @Transactional 不生效
   解决：注入自身 / AopContext.currentProxy() / 拆分到不同类
3. 异常被 catch 了没抛出
4. 抛的是受检异常（默认只回滚 RuntimeException）
   解决：@Transactional(rollbackFor = Exception.class)
5. 数据库引擎不支持事务（如 MyISAM）
6. Bean 没有被 Spring 管理（没加 @Service 等注解）
```

---

### 2.2 Spring Boot 自动装配

#### Q16: Spring Boot 自动装配原理？

**简洁版**：
```
@SpringBootApplication
  ├── @SpringBootConfiguration  —— 标记为配置类
  ├── @ComponentScan            —— 扫描组件
  └── @EnableAutoConfiguration  —— 开启自动装配
        └── @Import(AutoConfigurationImportSelector.class)
            └── 读取 META-INF/spring.factories 中的自动配置类
                └── 通过 @Conditional 系列注解决定是否生效
```

**追问：@Conditional 系列注解有哪些？**
```
@ConditionalOnClass        —— 类路径下存在指定类时生效
@ConditionalOnMissingClass —— 类路径下不存在指定类时生效
@ConditionalOnBean         —— 容器中存在指定 Bean 时生效
@ConditionalOnMissingBean  —— 容器中不存在指定 Bean 时生效
@ConditionalOnProperty     —— 配置属性满足条件时生效
```

---

### 2.3 Spring MVC

#### Q17: Spring MVC 的请求处理流程？

```
1. 客户端发送请求 → DispatcherServlet
2. DispatcherServlet → HandlerMapping（找到对应的 Controller 方法）
3. DispatcherServlet → HandlerAdapter（执行 Controller 方法）
4. Controller 返回 ModelAndView（或 @ResponseBody 直接返回数据）
5. ViewResolver 解析视图
6. 渲染视图 → 返回响应

在前后端分离项目中（如 hm-dianping）：
Controller 加了 @ResponseBody → 直接通过 HttpMessageConverter 序列化为 JSON 返回
```

#### Q18: 拦截器（Interceptor）和过滤器（Filter）的区别？

| 维度 | Filter | Interceptor |
|------|--------|-------------|
| 规范 | Servlet 规范 | Spring MVC |
| 作用范围 | 所有请求（包括静态资源） | 只拦截 Controller 请求 |
| 实现 | 实现 Filter 接口 | 实现 HandlerInterceptor |
| 顺序 | 在 Interceptor 之前执行 | 在 Filter 之后执行 |
| 获取 Spring Bean | 需要手动获取 | 可以直接注入 |

**你项目中的应用**：
```
Filter 链 → Interceptor 链 → Controller

RefreshTokenInterceptor（order=10）：所有请求都拦截，刷新 Token
LoginInterceptor（order=20）：只拦截需要登录的接口
```

---

## 第三章：MySQL 数据库

### 3.1 索引

#### Q19: MySQL 索引的底层数据结构？

**简洁版**：
- InnoDB 使用 **B+ 树**
- 非叶子节点只存索引，叶子节点存数据且用双向链表连接
- 为什么不用 B 树？B+ 树叶子节点有链表，范围查询更快
- 为什么不用 Hash？Hash 不支持范围查询和排序
- 为什么不用红黑树？红黑树是二叉树，树高大，磁盘 IO 多

**追问：聚簇索引和非聚簇索引？**
```
聚簇索引（主键索引）：叶子节点存的是完整的行数据
非聚簇索引（二级索引）：叶子节点存的是主键值

回表：二级索引查到主键后，再去聚簇索引查完整数据
覆盖索引：如果查询的列都在二级索引中，不需要回表（Using index）
```

#### Q20: 索引失效的常见场景？

```
1. 违反最左前缀原则：联合索引 (a,b,c)，查询条件没有 a
2. 在索引列上做函数/计算：WHERE YEAR(create_time) = 2024
3. 隐式类型转换：varchar 列用数字查询 WHERE phone = 13800138000
4. LIKE 以通配符开头：WHERE name LIKE '%张'
5. OR 连接非索引列：WHERE indexed_col = 1 OR non_indexed_col = 2
6. 使用 != 或 NOT IN（可能失效，取决于数据分布）
7. IS NULL / IS NOT NULL（取决于数据分布和 MySQL 版本）
```

#### Q21: EXPLAIN 各字段的含义？

```sql
EXPLAIN SELECT * FROM tb_shop WHERE type_id = 1;
```

| 字段 | 含义 | 关注点 |
|------|------|--------|
| type | 访问类型 | system > const > eq_ref > ref > range > index > ALL |
| key | 实际使用的索引 | NULL 表示没用索引 |
| rows | 预估扫描行数 | 越小越好 |
| Extra | 额外信息 | Using index(覆盖索引)、Using filesort(文件排序)、Using temporary(临时表) |

---

### 3.2 事务

#### Q22: 事务的四大特性（ACID）？

| 特性 | 含义 | 实现方式 |
|------|------|----------|
| 原子性 | 事务要么全执行，要么全回滚 | undo log |
| 一致性 | 事务前后数据保持一致 | 由其他三个特性共同保证 |
| 隔离性 | 事务之间互不干扰 | MVCC + 锁 |
| 持久性 | 事务提交后数据永久保存 | redo log |

#### Q23: 事务隔离级别？

| 隔离级别 | 脏读 | 不可重复读 | 幻读 |
|----------|------|-----------|------|
| READ UNCOMMITTED | ✅ | ✅ | ✅ |
| READ COMMITTED | ❌ | ✅ | ✅ |
| REPEATABLE READ（默认） | ❌ | ❌ | ✅（InnoDB 通过 MVCC+间隙锁基本解决） |
| SERIALIZABLE | ❌ | ❌ | ❌ |

**追问：什么是脏读、不可重复读、幻读？**
```
脏读：读到其他事务未提交的数据
不可重复读：同一事务中两次读同一行，结果不同（其他事务修改了）
幻读：同一事务中两次同样的范围查询，结果集不同（其他事务插入了新行）
```

#### Q24: MVCC 是什么？

**简洁版**：
- MVCC = Multi-Version Concurrency Control，多版本并发控制
- 读操作不加锁，通过读取历史版本实现并发
- 每行记录有隐藏字段：`trx_id`（最近修改的事务 ID）、`roll_pointer`（指向 undo log 的指针）
- Read View：事务在某个时刻看到的数据快照

**追问：RC 和 RR 下 Read View 的区别？**
```
READ COMMITTED：每次 SELECT 都创建新的 Read View
REPEATABLE READ：只在第一次 SELECT 时创建 Read View，之后复用
这就是为什么 RR 能实现可重复读
```

---

### 3.3 锁

#### Q25: InnoDB 有哪些锁？

```
按粒度分：
  行锁：锁住单行（Record Lock）
  间隙锁：锁住索引记录之间的间隙（Gap Lock）—— 防止幻读
  临键锁：行锁 + 间隙锁（Next-Key Lock）—— InnoDB 默认

按类型分：
  共享锁（S Lock）：SELECT ... LOCK IN SHARE MODE
  排他锁（X Lock）：SELECT ... FOR UPDATE / INSERT / UPDATE / DELETE

意向锁（表级）：
  意向共享锁（IS）
  意向排他锁（IX）
  作用：快速判断表中是否有行锁，避免逐行检查
```

#### Q26: 如何优化慢 SQL？

```
1. 开启慢查询日志，定位慢 SQL
2. EXPLAIN 分析执行计划
3. 优化手段：
   a. 添加合适的索引（覆盖索引、联合索引）
   b. 避免 SELECT *，只查需要的列
   c. 避免索引失效的写法（函数、类型转换、LIKE %前缀）
   d. 大分页优化：用延迟关联（先查主键再回表）
   e. 避免在 WHERE 中对字段做函数运算
   f. 适当反范式化，减少 JOIN
```

---

## 第四章：Redis（重点）

### 4.1 数据结构

#### Q27: Redis 常用数据结构及应用场景？

| 数据结构 | 应用场景 | 你项目中的使用 |
|----------|----------|---------------|
| String | 缓存、计数器、分布式锁 | 短信验证码、Token 存储 |
| Hash | 对象存储（用户信息等） | 用户 Token 信息 |
| List | 消息队列、最新列表 | 对话历史存储 |
| Set | 去重、交并差集 | 关注关系、秒杀订单去重 |
| Sorted Set | 排行榜、带权重的队列 | 点赞排序、Feed 流 |
| BitMap | 签到、布隆过滤器 | 每日签到 |
| GEO | 地理位置 | 附近店铺搜索 |
| Stream | 消息队列（支持消费组） | 秒杀订单异步处理 |

#### Q28: Redis 五种数据结构的底层实现？

| 数据结构 | 底层编码 |
|----------|----------|
| String | int（整数）/ embstr（短字符串）/ raw（长字符串） |
| List | quicklist（ziplist + 双向链表的混合体） |
| Hash | ziplist（小数据量）/ hashtable（大数据量） |
| Set | intset（全整数且小数据量）/ hashtable |
| Sorted Set | ziplist（小数据量）/ skiplist + hashtable |

**追问：跳表（SkipList）是什么？为什么不用红黑树？**
```
跳表：多层链表，底层包含所有元素，上层是索引层，查找时从上层跳着找
  → 平均 O(logn)，实现简单，范围查询友好

为什么不用红黑树：
1. 跳表实现更简单（红黑树旋转操作复杂）
2. 跳表范围查询天然友好（底层是有序链表）
3. 跳表更易调整层高（局部修改 vs 红黑树全局平衡）
```

---

### 4.2 缓存问题（高频考点）

#### Q29: 缓存穿透是什么？怎么解决？

**简洁版**：
- 查询一个**一定不存在**的数据，缓存永远不会命中，每次都打到数据库
- 场景：恶意攻击（用不存在的 ID 大量请求）

**解决方案**：
```
1. 缓存空值：查询结果为空时也缓存（设短 TTL，如 2 分钟）
   → 简单有效，但浪费内存
2. 布隆过滤器：在缓存前加一层布隆过滤器，快速判断 key 是否可能存在
   → 不在过滤器中 → 直接返回；在过滤器中 → 可能存在，查缓存/数据库
3. 参数校验：对请求参数做合法性检查
```

**你项目中的做法**：缓存空值（方案 1）

#### Q30: 缓存击穿是什么？怎么解决？

**简洁版**：
- 一个**热点 Key** 突然过期，大量并发请求同时打到数据库

**解决方案**：
```
1. 互斥锁：缓存失效时，用 SETNX 加锁，只有一个线程去查数据库重建缓存，其他线程等待
   → 优点：数据强一致；缺点：其他线程阻塞等待
2. 逻辑过期：缓存不设 TTL，而是在数据中存一个逻辑过期时间
   → 发现逻辑过期 → 返回旧数据 + 异步重建缓存
   → 优点：不阻塞；缺点：短暂的数据不一致
```

**你项目中的做法**：两种都实现了，实际使用逻辑过期方案

#### Q31: 缓存雪崩是什么？怎么解决？

**简洁版**：
- **大量 Key 同时过期**或 **Redis 宕机**，请求全部打到数据库

**解决方案**：
```
1. TTL 加随机值：避免同时过期
2. 集群部署：Redis Cluster / Sentinel
3. 多级缓存：本地缓存（Caffeine）+ Redis + 数据库
4. 限流降级：数据库扛不住时，返回默认值或错误页
5. 热点数据永不过期：通过后台定时刷新
```

#### Q32: 缓存和数据库的一致性怎么保证？

**简洁版**：
```
推荐方案：Cache Aside Pattern（旁路缓存策略）
1. 读：先读缓存 → 命中则返回；未命中 → 读数据库 → 写入缓存
2. 写：先更新数据库 → 再删除缓存

为什么是"删除缓存"而不是"更新缓存"？
→ 更新缓存可能有并发问题（两个写请求乱序），删除更安全

为什么是"先更新数据库"而不是"先删缓存"？
→ 先删缓存可能读到旧数据并重新写入缓存，导致不一致
```

**追问：极端情况下还是不一致怎么办？**
```
延迟双删：更新数据库 → 删缓存 → sleep 一段时间 → 再删一次缓存
设置缓存短 TTL：即使不一致，也会很快过期
用消息队列：数据库变更后发消息，异步更新缓存
```

---

### 4.3 分布式锁

#### Q33: Redis 分布式锁的实现原理？

**简洁版**：
```
加锁：SET key value NX EX timeout
  → NX：不存在才设置（互斥）
  → EX：设置过期时间（防死锁）
  → value：唯一标识（UUID + 线程ID，防止误删别人的锁）

释放锁：Lua 脚本保证原子性
  if redis.call('get', KEYS[1]) == ARGV[1] then
      return redis.call('del', KEYS[1])
  else
      return 0
  end
```

**追问：为什么要用 Lua 脚本释放锁？**
```
不用 Lua 的问题：
  1. 线程 A 获取锁
  2. 线程 A 业务执行太久，锁过期自动释放
  3. 线程 B 获取到锁
  4. 线程 A 执行完毕，执行 DEL → 删掉的是线程 B 的锁！

用 Lua 的好处：GET + 比较 + DEL 在一个脚本中原子执行，不会误删
```

#### Q34: Redisson 的看门狗机制？

**简洁版**：
```
1. 加锁时如果不指定 leaseTime，Redisson 会启动看门狗
2. 看门狗默认每 10 秒检查一次，如果锁还被持有，自动续期到 30 秒
3. 业务完成后释放锁，看门狗停止
4. 好处：不用担心业务执行太久导致锁过期
```

#### Q35: Redis 分布式锁的缺点？怎么解决？

```
问题 1：不可重入
  → Redisson 用 Hash 结构实现可重入锁（记录重入次数）

问题 2：不可重试
  → Redisson 用发布订阅机制实现等待/通知

问题 3：主从架构下锁丢失
  → 主节点加锁成功但未同步到从节点就宕机，从节点变主后锁丢失
  → 解决：Redisson 的 RedLock（向 N 个独立 Redis 实例加锁，多数成功才算成功）

问题 4：锁竞争激烈时性能差
  → 读写锁：Redisson 的 RReadWriteLock，读共享、写独占
```

---

### 4.4 高级特性

#### Q36: Redis 为什么这么快？

```
1. 纯内存操作
2. 单线程避免上下文切换和竞态条件（Redis 6.0 网络 IO 多线程，命令执行仍单线程）
3. IO 多路复用（epoll）
4. 高效的数据结构（SDS、跳表、压缩列表等）
```

#### Q37: Redis 的持久化方式？

| 方式 | RDB | AOF |
|------|-----|-----|
| 原理 | 定时生成内存快照 | 记录每条写命令 |
| 触发 | save/bgsave/自动 | 每条命令 / 每秒 / 由 OS 决定 |
| 恢复速度 | 快 | 慢（需要重放命令） |
| 数据安全 | 可能丢失最后一次快照后的数据 | 最多丢 1 秒数据 |
| 文件大小 | 小（压缩的二进制） | 大（文本命令） |

**推荐**：RDB + AOF 混合持久化（Redis 4.0+），AOF rewrite 时先写 RDB 格式，再追加增量命令

#### Q38: Redis 的内存淘汰策略？

| 策略 | 说明 |
|------|------|
| noeviction（默认） | 内存满时拒绝写入 |
| allkeys-lru | 所有 key 中淘汰最近最少使用的 |
| volatile-lru | 有过期时间的 key 中淘汰 LRU |
| allkeys-lfu | 所有 key 中淘汰最不经常使用的 |
| volatile-lfu | 有过期时间的 key 中淘汰 LFU |
| allkeys-random | 随机淘汰 |
| volatile-random | 有过期时间的 key 随机淘汰 |
| volatile-ttl | 淘汰 TTL 最短的 key |

**推荐**：缓存场景用 `allkeys-lru`

#### Q39: Redis 如何实现消息队列？

| 方式 | List | Pub/Sub | Stream |
|------|------|---------|--------|
| 持久化 | ✅ | ❌ | ✅ |
| 消费确认 | ❌ | ❌ | ✅（ACK） |
| 消费组 | ❌ | ❌ | ✅ |
| 消息回溯 | ❌ | ❌ | ✅ |
| 推荐度 | 简单场景 | 不推荐 | 推荐 |

**你项目中的做法**：Redis Stream（秒杀订单异步处理，消费组 g1，消费者 c1）

#### Q40: Redis GEO 的底层数据结构？

```
底层是 Sorted Set：
  - member：位置名称（如店铺 ID）
  - score：GeoHash 编码（将二维经纬度编码为一维数字）

GEOSEARCH 命令原理：
  1. 计算中心点的 GeoHash
  2. 计算搜索范围对应的 GeoHash 区间
  3. 在 Sorted Set 中用 ZRANGEBYSCORE 查找
  4. 精确计算距离并过滤
```

#### Q41: Redis BitMap 的原理和应用场景？

```
原理：String 类型的二进制操作，每个 bit 位可以存储 0 或 1
  → 1 个字节 = 8 个 bit，1 亿用户签到只需 12.5 MB

命令：
  SETBIT key offset value  —— 设置某一位
  GETBIT key offset        —— 获取某一位
  BITCOUNT key             —— 统计 1 的个数
  BITFIELD key GET type offset  —— 读取连续的位

你项目中的应用：每日签到
  key: sign:{userId}:{yyyyMM}
  offset: 日期 - 1（1 号 = offset 0）
  连续签到：BITFIELD 读取整月数据，逐位检查连续 1 的个数
```

#### Q42: Redis 向量搜索的原理？

```
前提：需要 Redis Stack（包含 RediSearch 模块）

原理：
  1. 创建索引时指定 VECTOR 字段，设置维度（如 1536）和距离度量（COSINE/L2/IP）
  2. 数据入库时，将向量以 FLOAT32 数组形式存储
  3. 查询时，用 KNN（K-Nearest Neighbors）语法找最近的 K 个向量

两种索引类型：
  FLAT：暴力搜索，精确但慢，适合 < 10 万数据
  HNSW：基于图的近似搜索，牺牲少量精度换速度，适合 > 10 万数据

你项目中的应用：RAG 检索，店铺描述 Embedding 后存入 Redis，用户提问时 KNN 检索相关店铺
```

---

## 第五章：AI Agent 相关

### 5.1 LLM 基础

#### Q43: 什么是大语言模型（LLM）？

**简洁版**：
- 基于 Transformer 架构的超大规模神经网络
- 通过在海量文本上训练，学习语言的统计规律
- 本质是条件概率模型：给定前文，预测下一个最可能的 token
- 不是数据库，不"理解"语义，而是通过模式匹配生成看似合理的文本

#### Q44: 什么是 Transformer？

**简洁版**：
```
Transformer = 自注意力机制（Self-Attention）+ 前馈神经网络

核心：Self-Attention
  → 计算序列中每个位置与其他所有位置的关联度（注意力权重）
  → 能捕捉长距离依赖关系（比 RNN/LSTM 更好）

Encoder-Decoder 结构：
  - Encoder：理解输入（BERT 用这个）
  - Decoder：生成输出（GPT 用这个）
  - T5：Encoder + Decoder 都用
```

#### Q45: 什么是 Token？和字的关系？

```
Token 是模型处理文本的最小单位，由 Tokenizer（分词器）切分

英文：
  "Hello world" → ["Hello", "world"] → 2 tokens
  "unhappiness" → ["un", "happiness"] → 2 tokens（子词切分）

中文：
  "我喜欢编程" → ["我", "喜欢", "编程"] → 3 tokens（按词切分）
  1 个汉字 ≈ 1-2 tokens

影响：
  - Token 数量决定调用成本（按 token 计费）
  - Token 数量决定上下文窗口占用
```

#### Q46: Temperature 和 Top-P 的作用？

```
Temperature：控制输出的随机性
  → 0：几乎确定，每次都选概率最高的 token
  → 0.7：比较平衡（推荐）
  → 1.0：更随机、更有创意

Top-P（核采样）：只从概率最高的前 P% token 中采样
  → 0.1：只考虑概率最高的 10% token
  → 1.0：考虑所有 token

实际使用：一般只调一个，推荐 Temperature=0.7
```

---

### 5.2 Prompt Engineering

#### Q47: 什么是 Prompt Engineering？

```
通过设计输入文本（Prompt），引导 LLM 产出期望的输出。

核心技巧：
1. 角色设定（Role Prompting）："你是一个专业的美食评论家"
2. Few-Shot 示例：给几个输入输出的例子
3. 思维链（Chain-of-Thought）："请按步骤思考"
4. 输出格式约束："以 JSON 格式返回"
5. 负面约束："不要编造不存在的店铺"
6. 分步指令：把复杂任务拆成步骤
```

#### Q48: 什么是 System Prompt 和 User Prompt？

```
System Prompt：设定模型的角色和行为规则
  → 类比：给员工的岗位说明书
  → 优先级最高，影响整个对话

User Prompt：用户的实际问题
  → 类比：客户的具体需求

最佳实践：
  System Prompt 写角色、能力、限制、输出格式
  User Prompt 写具体的用户问题
```

#### Q49: 什么是幻觉（Hallucination）？怎么缓解？

```
幻觉：LLM 编造不存在的事实，但说得很自信

原因：LLM 是概率模型，它"预测最可能的文字"，而不是"查找真实的事实"

缓解方式：
1. RAG：用真实数据约束 LLM 的回答
2. Prompt 强调："不知道就说不知道，不要编造"
3. 低 Temperature：减少随机性
4. 输出校验：用代码检查 LLM 返回的结果是否合理
5. 引用来源：让 LLM 标注信息来源，便于验证
```

---

### 5.3 Function Calling

#### Q50: 什么是 Function Calling？

**简洁版**：
- 让 LLM 能调用你定义的函数（工具）
- LLM 不执行函数，只决定调用哪个函数、传什么参数
- 你的代码执行函数后，把结果返回给 LLM
- LLM 基于结果生成最终回复

**工作流程**：
```
1. 你定义工具列表（函数名 + 参数描述 + 功能说明）
2. 用户提问，连同工具列表一起发给 LLM
3. LLM 判断需要调用哪个工具，返回调用指令（JSON 格式）
4. 你的代码解析指令，执行对应函数
5. 把执行结果发回给 LLM
6. LLM 基于结果生成自然语言回复
```

#### Q51: Function Calling 的底层原理？

```
1. 训练时：LLM 学习了"什么时候该调用工具"的模式
2. 推理时：LLM 根据用户输入和工具描述，计算每个工具的匹配度
3. 输出时：如果判断需要调用工具，LLM 输出特殊的 tool_calls 格式（而不是普通文本）
4. 工具描述用 JSON Schema 格式，LLM 能理解参数类型和约束

关键：LLM 的输出不是直接调用代码，而是一个结构化的 JSON：
{
  "tool_calls": [
    {
      "function": {
        "name": "searchShop",
        "arguments": "{\"cuisine\": \"火锅\", \"maxPrice\": 100}"
      }
    }
  ]
}
```

#### Q52: Function Calling 和传统的 if-else 有什么区别？

| 维度 | 传统 if-else | Function Calling |
|------|-------------|-----------------|
| 意图识别 | 关键词匹配 / NLU 模型 | LLM 理解自然语言 |
| 参数提取 | 正则 / NER | LLM 自动提取 |
| 扩展性 | 加功能要改 if-else | 加工具描述即可 |
| 多工具组合 | 需要手动编排 | LLM 自动决定调用顺序 |
| 准确性 | 确定性高 | 可能误判（需要兜底） |

---

### 5.4 RAG（检索增强生成）

#### Q53: 什么是 RAG？为什么需要 RAG？

**简洁版**：
- RAG = Retrieval-Augmented Generation（检索增强生成）
- 流程：用户提问 → 检索相关文档 → 把文档 + 问题一起发给 LLM → LLM 基于文档回答
- 为什么需要：LLM 不了解你的私有数据（如店铺信息），且有知识截止日期，直接问会编造

**RAG 流程图**：
```
用户提问："想吃火锅，人均100以内"
    │
    ▼
┌─────────────┐
│ Embedding    │  文本 → 向量 [0.12, -0.34, 0.56, ...]
└──────┬──────┘
       │
       ▼
┌─────────────────┐
│ 向量相似度搜索    │  在 Redis 中找最相似的 3 个店铺
└──────┬──────────┘
       │
       ▼
┌─────────────────┐
│ 拼接 Prompt      │  "以下是相关店铺：{检索结果}。用户问：{问题}"
└──────┬──────────┘
       │
       ▼
┌─────────────┐
│ LLM 生成回答  │  基于真实数据回答，不编造
└─────────────┘
```

#### Q54: 什么是 Embedding？

```
Embedding：将文本映射到高维向量空间的技术

特点：
  - 语义相似的文本，向量距离近
  - 语义不同的文本，向量距离远

例子：
  "火锅"     → [0.12, -0.34, 0.56, ...]
  "涮羊肉"   → [0.11, -0.33, 0.55, ...]  ← 语义接近，向量也接近
  "烤鸭"     → [0.89, 0.12, -0.45, ...]  ← 语义不同，向量也远

常用模型：
  OpenAI: text-embedding-3-small (1536 维)
  通义千问: text-embedding-v2
  BGE: bge-large-zh-v1.5 (1024 维，中文效果好)

距离度量：
  余弦相似度（COSINE）：计算两个向量的夹角，值越接近 1 越相似
  欧氏距离（L2）：计算两点的直线距离
  内积（IP）：两个向量的点积
```

#### Q55: 向量数据库的作用？和传统数据库的区别？

| 维度 | 传统数据库 | 向量数据库 |
|------|-----------|-----------|
| 存储内容 | 结构化数据（字符串、数字） | 高维向量 |
| 查询方式 | 精确匹配（WHERE id = 1） | 相似度搜索（找最接近的 K 个） |
| 索引 | B+ 树、Hash | HNSW、FLAT |
| 典型场景 | CRUD 操作 | 语义搜索、推荐、RAG |

**支持向量搜索的数据库**：
- Redis Stack（RediSearch）
- Pinecone（云服务）
- Milvus（开源）
- Weaviate（开源）
- pgvector（PostgreSQL 插件）

#### Q56: RAG 的优化方向？

```
1. 检索优化
   - 混合检索：关键词搜索 + 向量搜索结合
   - 重排序（Reranking）：检索后用模型对结果重新排序
   - 查询改写：用 LLM 优化用户的查询文本

2. 分块优化
   - 文档切分策略：按句子、段落、语义切分
   - 块大小选择：太小丢失上下文，太大引入噪声
   - 重叠窗口：相邻块有部分重叠，避免信息断裂

3. 生成优化
   - Prompt 设计：明确告诉 LLM 基于检索结果回答
   - 引用标注：让 LLM 标注信息来源
   - 答案校验：检查 LLM 回答是否与检索结果一致
```

---

### 5.5 Agent 架构

#### Q57: 什么是 Agent？和普通 LLM 调用的区别？

```
普通 LLM 调用：
  用户提问 → LLM 回答 → 结束
  （一问一答，无记忆，无工具）

Agent：
  用户提问 → LLM 思考 → 决定调用工具 → 执行工具 → 观察结果
           → 继续思考 → 决定是否还需要工具 → ... → 最终回答
  （有推理能力，能调用外部工具，有记忆，能处理多步骤任务）

Agent = LLM + 工具 + 记忆 + 规划
```

#### Q58: 什么是 ReAct 模式？

```
ReAct = Reasoning + Acting

循环过程：
  1. Thought（思考）：分析当前情况，决定下一步
  2. Action（行动）：调用工具或执行操作
  3. Observation（观察）：获取工具返回的结果
  4. 回到步骤 1，直到得出最终答案

例子：
  用户："推荐一家人均 100 以内的火锅店，要有优惠券"

  Thought 1: 用户想找火锅店，有预算限制，还需要有优惠券
  Action 1: 调用 searchShop(cuisine="火锅", maxPrice=100)
  Observation 1: 找到 3 家火锅店

  Thought 2: 需要检查这些店有没有优惠券
  Action 2: 调用 getVouchers(shopId=1)
  Observation 2: 海底捞有满 200 减 50 的券

  Thought 3: 信息足够了，可以回复
  最终回答："推荐海底捞(国贸店)，人均 88 元，还有满 200 减 50 的优惠券..."
```

#### Q59: Agent 的对话记忆怎么实现？

```
短期记忆（当前对话）：
  - 存储：Redis List / 内存 List
  - 内容：当前会话的所有消息（system + user + assistant）
  - 管理：滑动窗口（保留最近 N 条）或摘要压缩

长期记忆（用户偏好、历史行为）：
  - 存储：Redis Hash / 数据库
  - 内容：用户口味偏好、历史订单、常去区域等
  - 更新：每次对话后提取关键信息更新

Token 控制：
  - 对话越来越长 → Token 超限
  - 方案 1：滑动窗口，只保留最近 N 条
  - 方案 2：用 LLM 把旧对话压缩成摘要
  - 方案 3：只保留关键信息（工具调用结果、用户偏好）
```

---

## 第六章：项目设计与场景题

#### Q60: 介绍一下你的项目？

```
模板（控制在 1-2 分钟）：

"我的项目是仿大众点评的本地生活平台，提供店铺搜索、探店笔记、
优惠券秒杀等功能。技术栈是 Spring Boot + MyBatis-Plus + Redis + MySQL。

我主要负责三个模块：

第一个是缓存优化，针对热点店铺数据设计了三级防护方案，
解决了缓存穿透、击穿、雪崩问题。

第二个是秒杀系统，用 Redis Lua 脚本保证库存扣减的原子性，
用 Redis Stream 做异步消息队列削峰填谷。

第三个是 AI 智能推荐助手，用 Function Calling 把业务接口
封装为 LLM 工具，结合 RAG 实现基于真实数据的自然语言推荐。"
```

#### Q61: 秒杀系统的完整流程？

```
1. 用户点击抢购 → 请求到达 Controller
2. 执行 Lua 脚本（原子操作）：
   a. 检查库存：GET seckill:stock:{voucherId}
   b. 检查一人一单：SISMEMBER seckill:order:{voucherId} userId
   c. 库存不足或已下单 → 返回错误
   d. 扣减库存：DECRBY seckill:stock:{voucherId} 1
   e. 记录用户：SADD seckill:order:{voucherId} userId
   f. 发送到 Stream：XADD stream.orders * voucherId userId orderId
3. 返回用户"排队中"
4. 后台消费者从 Stream 读取消息
5. 获取分布式锁（Redisson，锁住 userId）
6. 再次校验一人一单（防并发）
7. 创建订单写入数据库
8. ACK 消息

为什么用 Lua？→ 多个 Redis 命令之间有竞态条件，Lua 保证原子性
为什么用 Stream？→ 削峰填谷，异步处理，比同步创建订单快得多
为什么还要分布式锁？→ 消费者可能多线程消费，需要兜底
```

#### Q62: 缓存方案的设计思路？

```
场景：店铺数据查询频繁，数据库压力大

方案选择：
  1. 缓存穿透 → 查询结果为空时缓存空值（TTL 2 分钟）
  2. 缓存击穿 → 逻辑过期方案（不阻塞，异步重建）
  3. 缓存雪崩 → TTL 加随机值

代码设计：
  封装 CacheClient 工具类，提供三种模板方法：
  - queryWithPassThrough：缓存空值方案
  - queryWithMutex：互斥锁方案
  - queryWithLogicalExpire：逻辑过期方案

  业务方一行代码接入：
  shop = cacheClient.queryWithLogicalExpire(
      "cache:shop:", id, Shop.class, this::getById, 20L, TimeUnit.MINUTES
  );
```

#### Q63: Agent 的工具是怎么设计的？

```
工具清单（6 个）：
  1. searchShop — 搜索店铺（菜系、价格、位置）
  2. getShopDetail — 获取店铺详情
  3. getVouchers — 查询优惠券
  4. getNearbyShops — 附近搜索（经纬度）
  5. getBlogReviews — 获取探店笔记
  6. getUserHistory — 获取用户历史

每个工具包含：
  - 函数名（英文，LLM 调用时用）
  - JSON Schema 描述（参数类型、含义、是否必填）
  - 实际执行逻辑（调用现有 Service）

设计原则：
  - 工具粒度适中：太粗放 LLM 不好选，太细 LLM 要调很多次
  - 返回结果简洁：工具返回的信息会进入 LLM 上下文，太长浪费 Token
  - 有错误处理：工具执行失败时返回友好的错误信息，LLM 能理解
```

#### Q64: 如果 LLM 调用工具时参数传错了怎么办？

```
1. JSON Schema 约束：定义参数类型和必填项，LLM 会尽量遵守
2. 参数校验：工具执行前校验参数合法性，非法参数返回错误提示
3. 重试机制：LLM 收到错误后可能会修正参数重新调用
4. 兜底策略：多次失败后返回降级结果（如"暂时无法理解您的需求，请换个说法"）
5. 日志监控：记录每次工具调用的参数和结果，分析常见错误
```

#### Q65: 项目的并发量有多大？你是怎么评估的？

```
如果是课程项目，诚实回答：
"这是一个学习项目，没有真实的线上流量。但我做了本地压测，
秒杀接口在 4 核 8G 的机器上能抗住 xxx QPS。"

不要编造"日活百万"的数据，面试官会追问细节，答不上来反而减分。

如果做过压测，可以提：
- 用了什么工具：JMeter / wrk / ab
- 压测结果：QPS、响应时间 P99
- 瓶颈在哪：CPU / 内存 / 带宽 / 数据库连接池
```

---

## 附录：高频手撕代码题

### 1. 手写 LRU 缓存

```java
public class LRUCache extends LinkedHashMap<Integer, Integer> {
    private int capacity;

    public LRUCache(int capacity) {
        super(capacity, 0.75f, true); // accessOrder=true 按访问排序
        this.capacity = capacity;
    }

    @Override
    protected boolean removeEldestEntry(Map.Entry<Integer, Integer> eldest) {
        return size() > capacity;
    }

    public int get(int key) {
        return super.getOrDefault(key, -1);
    }

    public void put(int key, int value) {
        super.put(key, value);
    }
}
```

### 2. 手写双重检查锁单例

```java
public class Singleton {
    private static volatile Singleton instance;

    private Singleton() {}

    public static Singleton getInstance() {
        if (instance == null) {
            synchronized (Singleton.class) {
                if (instance == null) {
                    instance = new Singleton();
                }
            }
        }
        return instance;
    }
}
```

### 3. 手写线程安全的生产者-消费者

```java
public class ProducerConsumer {
    private final BlockingQueue<Integer> queue = new LinkedBlockingQueue<>(10);

    public void produce() throws InterruptedException {
        int value = 0;
        while (true) {
            queue.put(value);
            System.out.println("生产: " + value++);
        }
    }

    public void consume() throws InterruptedException {
        while (true) {
            int value = queue.take();
            System.out.println("消费: " + value);
        }
    }
}
```

### 4. 手写简单的分布式锁

```java
public class RedisLock {
    private StringRedisTemplate redisTemplate;
    private String lockKey;
    private String lockValue; // UUID + 线程ID

    public boolean tryLock(long timeout) {
        return Boolean.TRUE.equals(
            redisTemplate.opsForValue()
                .setIfAbsent(lockKey, lockValue, timeout, TimeUnit.SECONDS)
        );
    }

    public void unlock() {
        // Lua 脚本保证原子性
        String lua = """
            if redis.call('get', KEYS[1]) == ARGV[1] then
                return redis.call('del', KEYS[1])
            else
                return 0
            end
        """;
        redisTemplate.execute(
            new DefaultRedisScript<>(lua, Long.class),
            List.of(lockKey), lockValue
        );
    }
}
```

---

## 学习检查清单

- [ ] Java 集合：HashMap 原理、ConcurrentHashMap 原理
- [ ] Java 并发：线程池参数、synchronized vs Lock、CAS、volatile
- [ ] JVM：内存模型、垃圾回收算法、类加载机制
- [ ] Spring：IOC、AOP、Bean 生命周期、事务失效、自动装配
- [ ] Spring MVC：请求流程、拦截器 vs 过滤器
- [ ] MySQL：索引（B+ 树、失效场景）、事务（ACID、隔离级别、MVCC）、锁
- [ ] Redis：8 种数据结构及应用、缓存穿透/击穿/雪崩、分布式锁、Lua、Stream、GEO、BitMap、向量搜索
- [ ] AI：LLM 原理、Embedding、RAG 流程、Function Calling 机制、Agent 架构
- [ ] 项目：能用 1-2 分钟讲清楚项目 + 技术亮点
- [ ] 手撕：LRU、单例、生产者消费者、分布式锁
