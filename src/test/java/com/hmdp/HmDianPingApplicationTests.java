package com.hmdp;

import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopService;
import com.hmdp.service.impl.ShopServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RedisIdWorker;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.ReactiveGeoCommands;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.hmdp.utils.RedisConstants.*;

@SpringBootTest
@Slf4j
class HmDianPingApplicationTests {

    @Resource
    private CacheClient cacheClient;

    @Resource
    private ShopServiceImpl shopService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private RedissonClient redissonClient;

    @Resource
    private ShopMapper shopMapper;

    @Resource
    private ShopTypeMapper shopTypeMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private ExecutorService es = Executors.newFixedThreadPool(500);

    /**
     * 测试Redis分布式ID生成器
     */
//    @Test
    void testIdWorker() throws InterruptedException {
        //使用CountDownLatch让线程同步等待，初始值为300
        CountDownLatch latch = new CountDownLatch(300);
        //任务包,创建线程任务
        Runnable task = () -> {
            for (int i = 0; i <100 ; i++) {
                long id = redisIdWorker.nextId("order");
                System.out.println("id = " + id);
            }
            //线程任务执行完毕，等待次数减一(300--)
            latch.countDown();
        };
        //记录开始时间，单位毫秒
        long begin = System.currentTimeMillis();
        //创建并启动300个线程，每个线程创建100个Id，总计生成30000个id
        for (int i = 0; i < 300; i++) {
            //把任务提交到线程池中执行
            es.submit(task);
        }
        //线程阻塞，使用await可以让main线程阻塞，直到CountDownLatch的计数器归零
        latch.await();
        //记录结束时间，单位毫秒
        long end = System.currentTimeMillis();
        System.out.println("生成3w个id总共耗时" + (end - begin) + "ms");
    }

//    @Test
    // 测试缓存击穿逻辑过期解决
    void testSaveShop(){
        Shop shop = shopService.getById(1L);
        cacheClient.setWithLogicalExpire(CACHE_SHOP_KEY + 1L,shop,10L, TimeUnit.SECONDS);
    }

//    @Test
    void testRedisson() throws Exception {
        //获取锁（可重入：获得锁的线程可以再次进入到相同锁的代码块中），指定锁的名称
        RLock lock = redissonClient.getLock("anyLock");
        //尝试获取锁，参数分别是锁的过最大等待时间（期间会重试），锁的自动释放时间，时间单位
        boolean isLock = lock.tryLock(1, 10, TimeUnit.SECONDS);
        //判断获取锁成功
        if(isLock){
            try{
                System.out.println("执行业务");
            }finally {
                lock.unlock();
            }
        }
    }

    /**
     * 预热所有店铺缓存（逻辑过期格式）
     * 适合几百条以内的数据量
     */
//    @Test
    void preheatShops() {
        List<Shop> shops = shopMapper.selectList(null);
        log.info("开始预热店铺缓存，共 {} 家店铺", shops.size());

        long start = System.currentTimeMillis();
        for (Shop shop : shops) {
            String key = CACHE_SHOP_KEY + shop.getId();
            cacheClient.setWithLogicalExpire(key, shop, CACHE_SHOP_TTL, TimeUnit.MINUTES);
        }
        long cost = System.currentTimeMillis() - start;
        log.info("店铺预热完成，耗时 {}ms", cost);
    }

    /**
     * 预热所有店铺缓存，按typeId进行分组，用户实现附近商户搜索
     */
    @Test
    public void loadShopListToCache(){
        //1.获取店铺数据
        List<Shop> list = shopService.list();
        //2.根据typeId进行分类
        Map<Long, List<Shop>> map = list.stream().collect(Collectors.groupingBy(Shop::getTypeId));
        //3.将分类的店铺数据分批保存到Redis中
        for (Map.Entry<Long, List<Shop>> entry : map.entrySet()){
            //3.1获取类型id
            Long typeId = entry.getKey();
            String key = SHOP_GEO_KEY+typeId;
            //3.2获取同类型店铺的集合
            List<Shop> value = entry.getValue();

            List<RedisGeoCommands.GeoLocation<String>> locations =new ArrayList<>(value.size());
            //3.3写入redis GEOADD key 经度 纬度 member
            for (Shop shop : value) {
                //stringRedisTemplate.opsForGeo().add(key,new Point(shop.getX(),shop.getY()),shop.getId().toString());
                locations.add(new RedisGeoCommands.GeoLocation<>(
                        shop.getId().toString(),
                        new Point(shop.getX(),shop.getY())
                ));
            }
            stringRedisTemplate.opsForGeo().add(key,locations);
        }
    }


    /**
     * 测试HyperLogLog实现UV统计的误差
     */
    @Test
    public void testHyperLogLOg(){
        String[] values = new String[1000];
        //批量保存100w条用户记录，每一批1个记录
        int j =0;
        for (int i = 0; i < 1000000; i++) {
            j = i%1000;
            values[j] = "user_"+i;
            if(j==999){
                //发送到redis
                stringRedisTemplate.opsForHyperLogLog().add("h12",values);
            }
        }
        //统计数量
        Long count = stringRedisTemplate.opsForHyperLogLog().size("h12");
        System.out.println("count ="+count);
    }
}
