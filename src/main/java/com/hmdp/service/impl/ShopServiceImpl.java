package com.hmdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.RedisData;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;


/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
@Slf4j
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
    @Resource
    private final StringRedisTemplate stringRedisTemplate;

    @Resource
    private CacheClient cacheClient;

    public ShopServiceImpl(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 根据id查询商户信息
     * @param id
     * @return
     */
    @Override
    public Result queryById(Long id) {
        //缓存穿透
//        queryIdWithPassThrough(id);
//        Shop shop = cacheClient.queryIdWithPassThrough(CACHE_SHOP_KEY, id, Shop.class, this::getById, CACHE_SHOP_TTL, TimeUnit.MINUTES);
        //互斥锁解决缓存击穿
//        Shop shop = queryIdWithMutex(id);
        //逻辑过期解决缓存击穿
//        Shop shop = queryIdWithLogicExpire(id);
        Shop shop = cacheClient
                .queryIdWithLogicExpire(CACHE_SHOP_KEY,id,Shop.class,this::getById,CACHE_SHOP_TTL,TimeUnit.MINUTES);
        if (shop == null) {
            return Result.fail("店铺不存在");
        }
        //返回商铺信息
        return Result.ok(shop);
    }

    //线程池
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);
    /**
     * 缓存击穿解决方法：逻辑过期
     * @param id
     * @return
     */
    /*public Shop queryIdWithLogicExpire(Long id){
        String key = CACHE_SHOP_KEY+ id;
        //1.从redis中查询商铺
        String shopJSON = stringRedisTemplate.opsForValue().get(key);
        //2.判断缓存是否命中
        if (StringUtils.isBlank(shopJSON)){  //（只有shopJSON是字符串才判断为true）
            //3.不存在，返回空
            return null;
        }
        //4.存在，把json反序列化为对象
        RedisData redisData = JSONUtil.toBean(shopJSON, RedisData.class);
        // 检查是否为逻辑过期格式（防止与普通缓存混用）
        if (redisData.getExpireTime() == null) {
            // 不是逻辑过期格式，可能是普通缓存，直接解析为Shop
            log.warn("缓存数据不是逻辑过期格式，id={}",id);
            try {
                Shop shop = JSONUtil.toBean(shopJSON, Shop.class);
                return shop;
            } catch (Exception e) {
                // 解析失败，删除脏数据
                stringRedisTemplate.delete(key);
                return null;
            }
        }
         Shop shop= JSONUtil.toBean((JSONObject) redisData.getData(),Shop.class);
        LocalDateTime expireTime = redisData.getExpireTime();
        // 5.判断缓存是否过期
        if(expireTime.isAfter(LocalDateTime.now())){
            //5.1未过期，返回商铺信息
            return shop;
        }
        //5.2过期，缓存重建
        //6.尝试获取互斥锁
        String lockKey = LOCK_SHOP_KEY + id;
        boolean isLock = tryLock(lockKey);
        if(isLock){
            // 成功，先二次判断redis中是否有数据，异步检查
            String shopJSON2 = stringRedisTemplate.opsForValue().get(key);
            //2.判断缓存是否命中
            if (StringUtils.isNotBlank(shopJSON2)){  //（只有shopJSON是字符串才判断为true）
                //4.存在，把json反序列化为对象
                RedisData redisData2 = JSONUtil.toBean(shopJSON, RedisData.class);
                Shop shop2= JSONUtil.toBean((JSONObject) redisData.getData(),Shop.class);
                LocalDateTime expireTime2 = redisData.getExpireTime();
                // 5.判断缓存是否过期
                if(expireTime.isAfter(LocalDateTime.now())){
                    //5.1未过期，返回商铺信息
                    unLock(lockKey);
                    return JSONUtil.toBean((JSONObject) redisData2.getData(),Shop.class);
                }
            }

            // 如果没有则开启独立线程
            CACHE_REBUILD_EXECUTOR.submit(()->{
                try {
                    //缓存重建
                    this.saveShopRedis(id,20L);
                }catch (Exception e){
                    throw new RuntimeException(e);
                }finally {
                    unLock(lockKey);
                }
            });
        }
        //返回旧的商铺信息
        return shop;
    }*/

    /**
     * 缓存重建，设置逻辑过期
     * @param id
     * @param expireSeconds
     */
    /*public void saveShopRedis(Long id,Long expireSeconds){
        //1.根据id查询数据库信息
        Shop shop = getById(id);

        //2.封装逻辑过期时间
        RedisData redisData = new RedisData();
        redisData.setData(shop);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireSeconds));

        //3.写入redis
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY+id,JSONUtil.toJsonStr(redisData));
    }*/


    /**
     * 缓存穿透解决方法：空值缓存
     * @param id
     * @return
     */
    /*
    public Shop queryIdWithPassThrough(Long id){
        //1.根据Id从redis中查询商铺
        String key = CACHE_SHOP_KEY+ id;
        getShopFromCache(key);
        //4.shopJSON为空，缓存中无数据，根据Id从数据库查询商铺信息（shopJSON==null）
        Shop shop = getById(id);
        if (shop == null) {
            // （缓存空值，解决缓存穿透问题）
            //缓存穿透：客户端请求的数据在缓存中和数据库中都不存在，这样缓存永远不会生效，这些请求都会打到数据库
            //返回空字符串" "
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            //5.不存在，返回错误
            return null;
        }
        //6.存在，将商铺写入redis
        stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(shop),CACHE_SHOP_TTL, TimeUnit.MINUTES);
        //7.返回商铺信息
        return shop;
    }
*/
    /**
     * 从缓存中查询商户信息
     * @param key
     * @return
     */
    private Result getShopFromCache(String key){
        //1.从redis中查询商铺
        String shopJSON = stringRedisTemplate.opsForValue().get(key);
        if (StringUtils.isNotBlank(shopJSON)){  //（只有shopJSON是字符串才判断为true）
            //2.存在，将json转为Shop,直接返回商户信息
            Shop shop = JSONUtil.toBean(shopJSON, Shop.class);
            return Result.ok(shop);
        }
        //3.判断缓存是否为空值
        if (shopJSON != null) {  //为“ ”空值，shopJSON==“”
            return Result.fail("店铺不存在");
        }
        return null;
    }

    /**
     * 缓存击穿解决方法：互斥锁
     * @param id
     * @return
     */
    /*public Shop queryIdWithMutex(Long id){
        String key = CACHE_SHOP_KEY+ id;
        String lockKey = LOCK_SHOP_KEY + id;
        //1.根据Id从redis中查询商铺
        Result result = getShopFromCache(key);
        //2.缓存命中，直接返回
        if (Objects.nonNull(result)){
            return (Shop) result.getData();
        }
        try {
            //缓存未命中，尝试获取锁，进入数据库查询
            //4.实现缓存重建
            //4.1获取互斥锁
            boolean tryLock = tryLock(lockKey);
            //4.2判断是否获取互斥锁
            if(!tryLock){
                //4.3未获取到，休眠并重新尝试
                Thread.sleep(50);
                return queryIdWithMutex(id);
            }
            //4.4获取锁成功，二次判断，重新查询redis，查看是否能获取到商户信息（可能是前面一个线程完成了数据库查询）
            result = getShopFromCache(key);
            //缓存命中，直接返回
            if (Objects.nonNull(result)){
                return (Shop) result.getData();
            }
            //5.未命中，根据Id从数据库查询商铺信息（shopJSON==null）
            Shop shop = getById(id);
            if (shop == null) {
                // （缓存空值，解决缓存穿透问题）
                //缓存穿透：客户端请求的数据在缓存中和数据库中都不存在，这样缓存永远不会生效，这些请求都会打到数据库
                //6.不存在，返回空字符串" "
                stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
                //返回错误
                return null;
            }

            //7.存在，将商铺写入redis
            stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(shop),CACHE_SHOP_TTL, TimeUnit.MINUTES);
            //8.返回商铺信息
            return shop;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }finally {
            //8.释放互斥锁
            unLock(lockKey);
        }
    }*/

    /**
     * 热点Key问题，就是一个被高并发访问并且缓存重建业务较复杂的key突然失效了，无数的请求访问会在瞬间给数据库带来巨大的冲击
     * 缓存击穿解决方法：互斥锁
     *
     * 获取互斥锁
     * @param key
     * @return
     */
    /*private boolean tryLock(String key){
        //利用redis的setnx方法来表示获取锁
        //Boolean是封装boolean的类
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        //网络问题或者键不存在但redis服务器未响应，setIfAbsent可能返回null，
        // 所以不能直接return flag，不然会出现空指针异常
        //使用BooleanUtil.isTrue()方法拆箱，将flag拆箱为boolean
        return BooleanUtil.isTrue(flag);
    }*/

    /**
     * 释放锁
     * @param key
     */
    /*private void unLock(String key){
        stringRedisTemplate.delete(key);
    }*/

    /**
     * 更新商铺信息
     * @param shop
     * @return
     */
    @Override
    public Result updateShop(Shop shop) {
        Long id = shop.getId();
        if (id == null) {
            return Result.fail("店铺id不能为空");
        }
        //1.更新数据库信息
        updateById(shop);
        //2.删除缓存
        stringRedisTemplate.delete(CACHE_SHOP_KEY+id);
        return Result.ok();
    }

    @Override
    public Result queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        //1.是否需要根据坐标查询
        if (x == null || y==null) {
            // 根据类型分页查询
            Page<Shop> page = query()
                    .eq("type_id", typeId)
                    .page(new Page<>(current, SystemConstants.DEFAULT_PAGE_SIZE));
            // 返回数据
            return Result.ok(page.getRecords());
        }
        //2.计算分页参数
        int from = (current-1)*SystemConstants.DEFAULT_PAGE_SIZE;
        int end = current*SystemConstants.DEFAULT_PAGE_SIZE;

        //3.查询redis，按照距离排序、分页。结果：shopId、distance
        String key = SHOP_GEO_KEY+typeId;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = stringRedisTemplate.opsForGeo()
                .search(
                        key,
                        GeoReference.fromCoordinate(x,y),
                        new Distance(5000),
                        RedisGeoCommands.GeoSearchCommandArgs.newGeoSearchArgs().includeDistance().limit(end)
                );
        //4.解析出id
        if (results == null) {
            return Result.ok(Collections.emptyList());
        }
        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> list = results.getContent();
        if(list.size() <= from){
            //没有下一页了，结束
            return Result.ok(Collections.emptyList());
        }
        //4.1截取from~end的部分
        List<Long> ids = new ArrayList<>(list.size());
        Map<String, Distance> distanceMap = new HashMap<>(list.size());
        list.stream().skip(from).forEach(result -> {
            //4.2获取店铺id
            String shopIdStr = result.getContent().getName();
            ids.add(Long.valueOf(shopIdStr));
            //4.3获取距离
            Distance distance = result.getDistance();
            distanceMap.put(shopIdStr,distance);
        });
        //5.根据id查询shop
        String idStr = StrUtil.join(",", ids);
        List<Shop> shops = query().in("id", ids).last("ORDER BY FIELD(id," + idStr + ")").list();
        for (Shop shop : shops) {
            shop.setDistance(distanceMap.get(shop.getId().toString()).getValue());
        }
        //6.返回
        return Result.ok(shops);
    }
}
