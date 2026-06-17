package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.hmdp.dto.RedisData;
import com.hmdp.entity.Shop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static com.hmdp.utils.RedisConstants.*;
import static com.hmdp.utils.RedisConstants.CACHE_SHOP_TTL;

@Slf4j
@Component
public class CacheClient {

    private final StringRedisTemplate stringRedisTemplate;

    public CacheClient(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public void set(String key, Object value, Long time, TimeUnit unit){
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }

    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit){
        //设置逻辑过期时间
        RedisData redisData = new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        //写入redis
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    public <R,ID> R queryIdWithPassThrough(String keyPrefix, ID id, Class<R> type, Function<ID,R> dbFallback, Long time, TimeUnit unit){
        //1.根据Id从redis中查询商铺
        String key = keyPrefix+ id;
        String json = stringRedisTemplate.opsForValue().get(key);
        //2.判断缓存是否命中
        if (StringUtils.isNotBlank(json)) {
            //3.（缓存命中，返回）
            return JSONUtil.toBean(json,type);
        }
        //判断是否为空值
        if (json != null) {
            return null;
        }
        //4.不存在，根据Id从数据库查询商铺信息（shopJSON==null）
        R r = dbFallback.apply(id);
        if (r == null) {
            // （缓存空值，解决缓存穿透问题）
            //缓存穿透：客户端请求的数据在缓存中和数据库中都不存在，这样缓存永远不会生效，这些请求都会打到数据库
            //返回空字符串" "
            stringRedisTemplate.opsForValue().set(key,"",CACHE_NULL_TTL,TimeUnit.MINUTES);
            //5.不存在，返回错误
            return null;
        }
        //6.存在，将商铺写入redis
        this.set(key,r,time,unit);
        //7.返回商铺信息
        return r;
    }


    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    public <R, ID> R queryIdWithLogicExpire(String keyPrefix, ID id, Class<R> type, Function<ID, R> dbFallback, Long time, TimeUnit unit){
        String key = keyPrefix+ id;
        //1.从redis中查询商铺
        String json = stringRedisTemplate.opsForValue().get(key);
        //2.判断缓存是否命中
        if (StringUtils.isBlank(json)){  //（只有shopJSON是字符串才判断为true）
            //3.不存在，返回空
            return null;
        }
        //4.存在，把json反序列化为对象
        com.hmdp.dto.RedisData redisData = JSONUtil.toBean(json, com.hmdp.dto.RedisData.class);
        R r= JSONUtil.toBean((JSONObject) redisData.getData(),type);
        LocalDateTime expireTime = redisData.getExpireTime();
        // 5.判断缓存是否过期
        if(expireTime.isAfter(LocalDateTime.now())){
            //5.1未过期，返回商铺信息
            return r;
        }
        //5.2过期，缓存重建
        //6.尝试获取互斥锁
        String lockKey = LOCK_SHOP_KEY + id;
        boolean isLock = tryLock(lockKey);
        if(isLock){
            // 成功，先二次判断redis中是否有数据，异步检查
            String json2 = stringRedisTemplate.opsForValue().get(key);
            //2.判断缓存是否命中
            if (StringUtils.isNotBlank(json2)){  //（只有shopJSON是字符串才判断为true）
                //4.存在，把json反序列化为对象
                com.hmdp.dto.RedisData redisData2 = JSONUtil.toBean(json2, RedisData.class);
                R r2= JSONUtil.toBean((JSONObject) redisData2.getData(),type);
                LocalDateTime expireTime2 = redisData2.getExpireTime();
                // 5.判断缓存是否过期
                if(expireTime2.isAfter(LocalDateTime.now())){
                    //5.1未过期，返回商铺信息
                    unLock(lockKey);
                    return r2;
                }
            }

            // 如果没有则开启独立线程
            CACHE_REBUILD_EXECUTOR.submit(()->{
                try {
                    //查询数据库
                    R r1 = dbFallback.apply(id);
                    //写入redis
                    this.setWithLogicalExpire(key,r1,time,unit);
                }catch (Exception e){
                    throw new RuntimeException(e);
                }finally {
                    unLock(lockKey);
                }
            });
        }
        //返回旧的商铺信息
        return r;
    }

    private boolean tryLock(String key){
        //利用redis的setnx方法来表示获取锁
        //Boolean是封装boolean的类
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        //网络问题或者键不存在但redis服务器未响应，setIfAbsent可能返回null，
        // 所以不能直接return flag，不然会出现空指针异常
        //使用BooleanUtil.isTrue()方法拆箱，将flag拆箱为boolean
        return BooleanUtil.isTrue(flag);
    }

    /**
     * 释放锁
     * @param key
     */
    private void unLock(String key){
        stringRedisTemplate.delete(key);
    }
}
