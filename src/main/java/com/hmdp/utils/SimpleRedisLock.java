package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

public class SimpleRedisLock implements ILock{

    private String name;
    private StringRedisTemplate stringRedisTemplate;

    public SimpleRedisLock(String name,StringRedisTemplate stringRedisTemplate) {
        this.name = name;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    private static final String KEY_PREFIX = "lock:";
    private static final String ID_PREFIX = UUID.randomUUID().toString(true)+"-";

    //提前编译lua脚本
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT;
    static {
        UNLOCK_SCRIPT = new DefaultRedisScript<>();
        // 指定lua脚本位置，使用ClassPathResource类路径资源加载lua脚本
        UNLOCK_SCRIPT.setLocation(new ClassPathResource("unLock.lua"));
        // 设置返回值类型为Long
        UNLOCK_SCRIPT.setResultType(Long.class);
    }

    @Override
    public boolean tryLock(long timeoutSec) {
        //获取当前线程的id
        //每个线程生成一个唯一标识符，方便在日志、调试或分布式锁等场景中区分不同的线程
        String threadId =ID_PREFIX + Thread.currentThread().getId();
        //获取锁
        Boolean success = stringRedisTemplate.opsForValue().setIfAbsent(KEY_PREFIX + name, threadId + "", timeoutSec, TimeUnit.SECONDS);

        //拆箱：Boolean是包装类-->boolean基本数据类型，
        // 如果包装类对象为null，则拆箱时会抛出NullPointerException异常
        return Boolean.TRUE.equals(success);
    }

    /**
     * 释放锁，使用lua脚本让判断锁标识一致和删除锁动作放在一起，保证原子性，避免并发问题
     */
    @Override
    public void unLock() {

        //调用lua脚本
        stringRedisTemplate.execute(
                UNLOCK_SCRIPT,
                //传入锁的key，Collections.singletonList将字符串转为单元素集合
                Collections.singletonList(KEY_PREFIX+name),
                //传入锁的value，线程 id
                ID_PREFIX+Thread.currentThread().getId());
    }

    /*@Override
    public void unLock() {

        //获取当前线程的id
        //每个线程生成一个唯一标识符，方便在日志、调试或分布式锁等场景中区分不同的线程
        String threadId =ID_PREFIX + Thread.currentThread().getId();
        //获取redis中锁的id
        String id = stringRedisTemplate.opsForValue().get(KEY_PREFIX + name);

        //判断redis中锁的id是否与当前线程的threadId一致
        if(threadId.equals(id)) {
            //一致，释放锁
            stringRedisTemplate.delete(KEY_PREFIX+name);
        }
    }*/
}
