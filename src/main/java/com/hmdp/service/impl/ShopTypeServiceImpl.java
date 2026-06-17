package com.hmdp.service.impl;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static com.hmdp.utils.RedisConstants.CACHE_SHOP_TYPE_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 查询所有商铺类型
     *
     * @return 商铺类型列表
     */
    @Override
    public Result queryShopTypeList() {
        String key = CACHE_SHOP_TYPE_KEY;
        //1.从redis中查询商铺类型
        List<String> shopTypeJson = stringRedisTemplate.opsForList().range(key, 0, -1);
        if (CollectionUtil.isNotEmpty(shopTypeJson)) {
            //2.存在则返回商铺类型信息
            List<ShopType> shopTypes = JSONUtil.toList(shopTypeJson.toString(),ShopType.class);
            Collections.sort(shopTypes,(s1, s2) -> s1.getSort() - s2.getSort());
            return Result.ok(shopTypes);
        }
        //3.不存在则查询数据库
        List<ShopType> shopTypes = query().orderByAsc("sort").list();
        if (CollectionUtil.isEmpty(shopTypes)) {
            //4.数据库不存在则返回错误
            return Result.fail("商铺类型不存在");
        }
        //5.存在,把店铺存入redis
        //把List里面的元素转为String类型
        // 要将List中的每个元素(元素类型ShopType) ，每个元素都要单独转成JSON，使用stream流的map映射
        // Hutools里的 BeanUtil.copyToList 本来想模仿UserService中的写法，
        // 传入一个CopyOptions的，但是setFieldValueEditor貌似只对beanToMap有效
        // 改用流的形式转换每个list元素
        List<String> shopTypesJson = shopTypes.stream()
                .map(shopType -> JSONUtil.toJsonStr(shopType))
                .collect(Collectors.toList());
        // 因为从数据库读出来的时候已经是按照顺序读出来的，这里想要维持顺序必须从右边push，类似队列
        stringRedisTemplate.opsForList().rightPushAll(key,shopTypesJson);

        // 6.则返回商铺类型信息
        return Result.ok(shopTypes);
    }
}
