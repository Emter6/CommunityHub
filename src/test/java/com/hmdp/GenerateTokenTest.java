package com.hmdp;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.service.IUserService;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import javax.annotation.Resource;
import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.LOGIN_USER_KEY;
import static com.hmdp.utils.RedisConstants.LOGIN_USER_TTL;

@Slf4j
@SpringBootTest
public class GenerateTokenTest {

    @Resource
    private IUserService userService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void generateTokens() {
        log.info("开始从数据库读取用户并生成token...");

        List<User> users = userService.list(new QueryWrapper<User>().last("LIMIT 1000"));

        log.info("共查询到 {} 个用户", users.size());

        int successCount = 0;
        int failCount = 0;

        // 用于存储所有token信息，方便写入文件
        List<String> tokenRecords = new ArrayList<>();

        for (User user : users) {
            try {
                String token = UUID.randomUUID().toString().replace("-", "");

                UserDTO userDTO = new UserDTO();
                org.springframework.beans.BeanUtils.copyProperties(user, userDTO);

                Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                        CopyOptions.create()
                                .setIgnoreNullValue(true)
                                .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));

                String tokenKey = LOGIN_USER_KEY + token;
                stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);

                stringRedisTemplate.expire(tokenKey, LOGIN_USER_TTL, TimeUnit.MINUTES);
                
                // 只记录token
                tokenRecords.add(token);
                
                successCount++;
                if (successCount <= 10) {
                    log.info("用户ID: {}, Token: {}", user.getId(), token);
                }
                if (successCount % 100 == 0) {
                    log.info("已成功生成 {} 个token", successCount);
                }
            } catch (Exception e) {
                failCount++;
                log.error("生成token失败，用户ID: {}, 错误: {}", user.getId(), e.getMessage());
            }
        }

        // 将token信息写入文件
        writeTokensToFile(tokenRecords);

        log.info("========== 生成完成 ==========");
        log.info("数据库查询用户数: {}", users.size());
        log.info("成功生成token数: {}", successCount);
        log.info("失败数量: {}", failCount);
        log.info("Token存储在Redis中，key格式为: {} + token", LOGIN_USER_KEY);
    }

    /**
     * 将token信息写入文件
     */
    private void writeTokensToFile(List<String> tokenRecords) {
        if (tokenRecords == null || tokenRecords.isEmpty()) {
            log.warn("没有token记录需要写入");
            return;
        }
        
        String filePath = "E:\\Documents\\itheima\\Redis-heimadianpin\\tokens.txt";
        
        BufferedWriter writer = null;
        try {
            writer = new BufferedWriter(new FileWriter(filePath));
            
            // 每条token占一行
            for (String token : tokenRecords) {
                writer.write(token);
                writer.newLine();
            }
            
            writer.flush();
            log.info("Token数据已写入文件: {}", filePath);
            log.info("共写入 {} 条记录", tokenRecords.size());
            
        } catch (IOException e) {
            log.error("写入文件失败", e);
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (IOException e) {
                    log.error("关闭文件流失败", e);
                }
            }
        }
    }
}
