package com.hmdp.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedissonConfig {

    /**
     * 配置redisson客户端
     * @return
     */
    @Bean
    public RedissonClient redissonClient(){
        Config config = new Config();
        // 创建单节点的redis连接
        config.useSingleServer().setAddress("redis://127.0.0.1:6379" );

        //创建RedissonClient对象
        return Redisson.create(config);
    }
}
