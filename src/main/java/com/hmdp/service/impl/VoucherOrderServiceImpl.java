package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisIdWorker;
import com.hmdp.utils.UserHolder;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.hmdp.utils.RedisConstants.LOCK_ORDER_KEY;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private RedisIdWorker redisIdWorker;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;

    //异步处理线程池
    private static final ExecutorService SECKILL_ORDER_executor = Executors.newSingleThreadExecutor();
   //在类初始化之后执行,因为这个类初始化好了之后,随时有可能执行
    @PostConstruct
    private void init(){
        //提交线程任务
        SECKILL_ORDER_executor.submit(new VoucherOrderHandler());
    }

    private static final String queueName = "stream.orders";
    //线程任务，不断从消息队列中获取订单信息
    private class VoucherOrderHandler implements Runnable{
        @Override
        public void run() {
            while (true){
                //从消息队列中获取订单，并创建订单
                try{
                    //1.从消息队列获取订单信息 XREADGROUP GROUP g1 c1 COUNT 1 BLOCK 1000 STREAMS stream.orders
                    List<MapRecord<String, Object, Object>> messageList = stringRedisTemplate.opsForStream().read(
                            Consumer.from("g1", "c1"),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(1)),
                            StreamOffset.create(queueName, ReadOffset.lastConsumed())
                    );
                    //2.判断消息是否获取成功
                    if (messageList == null || messageList.isEmpty()) {
                        //2.1消息获取失败，说明没有消息，进入下一次循环获取消息
                        continue;
                    }
                    //3.消息获取成功，可以下单
                    //这是List，需要转换成VoucherOrder对象
                    MapRecord<String, Object, Object> record = messageList.get(0);
                    Map<Object, Object> messageMap = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(messageMap, new VoucherOrder(), true);
                    handleVoucherOrder(voucherOrder);
                    //4.ack确认 SACK stream.orders g1 id
                    stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",record.getId());
                } catch (Exception e) {
                    log.error("处理订单异常",e);
                    handlePendingList();
                }
            }
        }

        private void handlePendingList() {
            while (true){
                try{
                    //1.从pendingList获取订单信息 XREADGROUP GROUP g1 c1 COUNT 1 BLOCK 1000 STREAMS stream.orders 0
                    List<MapRecord<String, Object, Object>> messageList = stringRedisTemplate.opsForStream().read(
                            Consumer.from("g1", "c1"),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(1)),
                            StreamOffset.create(queueName, ReadOffset.from("0"))
                    );
                    //2.判断pendingList中是否有消息
                    if (messageList == null || messageList.isEmpty()) {
                        //2.1获取失败，说明pendingList没有消息，结束循环获取
                        break;
                    }
                    //3.pendingLIst有消息
                    //这是List，需要转换成VoucherOrder对象
                    MapRecord<String, Object, Object> record = messageList.get(0);
                    Map<Object, Object> messageMap = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(messageMap, new VoucherOrder(), true);
                    handleVoucherOrder(voucherOrder);
                    //4.ack确认 SACK stream.orders g1 id
                    stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",record.getId());
                } catch (Exception e) {
                    log.error("处理订单异常",e);
                    //这里不用调用自己，直接进入下一次循环，再从pendingList中取消息，这里只需要休眠一下，防止获取消息太频繁
                    try {
                        Thread.sleep(20);
                    } catch (InterruptedException ex) {
                        log.error("线程休眠异常",ex);
                    }
                }
            }
        }
    }

    /*//存储订单的阻塞队列
    private BlockingQueue<VoucherOrder> orderTasks = new ArrayBlockingQueue<>(1024*1024);
    //线程任务，不断从阻塞队列中获取订单信息
    private class VoucherOrderHandler implements Runnable{
        @Override
        public void run() {
            while (true){
                //从阻塞队列中获取订单，并创建订单
                try{
                    //获取订单信息
                    VoucherOrder voucherOrder = orderTasks.take();
                    handleVoucherOrder(voucherOrder);
                } catch (Exception e) {
                    log.error("处理订单异常",e);
                }
            }
        }
    }*/

    /**
     * 创建订单
     * @param voucherOrder
     */
    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        //加锁兜底
        Long userId = voucherOrder.getUserId();
        RLock lock = redissonClient.getLock(LOCK_ORDER_KEY + userId);
        boolean isLock = lock.tryLock();
        if (!isLock) {
            //获取锁失败,重试或直接抛出异常
            log.error("一个用户只能下一单");
            return;
        }
        try {
            //创建订单 注意：由于是spring的事务是放在threadLocal中，此时的是多线程，事务会失效
            proxy.createVoucherOrder(voucherOrder);
        }
        finally {
            //释放锁
            lock.unlock();
        }
    }

    /**
     * 加载 判断秒杀券库存是否充足 并且 判断用户是否已下单 的Lua脚本
     * @param voucherId
     * @return
     */
    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        // 指定lua脚本位置，使用ClassPathResource类路径资源加载lua脚本
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        // 设置返回值类型为Long
        SECKILL_SCRIPT.setResultType(Long.class);
    }

    /**
     * VoucherOrderServiceImpl类的代理对象
     * 将代理对象的作用域进行提升，方便子线程取用
     */
    private IVoucherOrderService proxy;

    /**
     * 秒杀券下单
     * @param voucherId
     * @return
     */
    @Transactional
    @Override
    public Result seckillVoucher(Long voucherId) {
        //获取用户id
        Long userId = UserHolder.getUser().getId();
        //获取订单id
        long orderId = redisIdWorker.nextId("order");
        //1.执行lua脚本,判断是否具有秒杀资格
        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString(), String.valueOf(orderId)
        );
        //2.判断结果是否为0
        int r = result.intValue();
        if(r != 0){
            //2.1不为0,代表没有购买资格
            return Result.fail(r==1?"库存不足":"不能重复下单");
        }
        //3.获取代理对象
        proxy = (IVoucherOrderService) AopContext.currentProxy();
        //4.返回订单ID
        return Result.ok(orderId);

    }

    /*@Override
    public Result seckillVoucher(Long voucherId) {
        Long userId = UserHolder.getUser().getId();
        //1.执行lua脚本
        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString()
        );
        //2.判断结果是否为0
        int r = result.intValue();
        if(r != 0){
            //2.1不为0,代表没有购买资格
            return Result.fail(r==1?"库存不足":"不能重复下单");
        }
        // 3.能买，将优惠券id、用户id、订单id保存到阻塞队列
        //创建订单
        VoucherOrder voucherOrder = new VoucherOrder();
        //3.1订单ID
        long orderId = redisIdWorker.nextId("order");
        voucherOrder.setId(orderId);
        //3.2用户ID
        voucherOrder.setUserId(userId);
        //3.3代金券ID
        voucherOrder.setVoucherId(voucherId);
        //3.4将订单保存到阻塞队列中
        orderTasks.add(voucherOrder);
        //4.获取代理对象
        proxy = (IVoucherOrderService) AopContext.currentProxy();
        //5.返回订单ID
        return Result.ok(orderId);

    }*/

    /*@Override
    public Result seckillVoucher(Long voucherId) {
        //1.查询优惠券信息
        SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);
        //2.判断秒杀是否开始
        //2.1秒杀未开始
        if (seckillVoucher.getBeginTime().isAfter(LocalDateTime.now())) {
            return Result.fail("秒杀尚未开始");
        }
        //2.2秒杀已结束
        if (seckillVoucher.getEndTime().isBefore(LocalDateTime.now())) {
            return Result.fail("秒杀已结束");
        }
        //3.在秒杀时间段，判断优惠券库存是否充足
        //3.1优惠券不足
        if(seckillVoucher.getStock() < 1){
            return Result.fail("库存不足");
        }

        //应该先提交事务，再加锁
        Long userId = UserHolder.getUser().getId();

//        SimpleRedisLock lock = new SimpleRedisLock("order:" + userId, stringRedisTemplate);

        //创建锁对象
        RLock lock = redissonClient.getLock("lock:order:" + userId);

        boolean isLock = lock.tryLock();

        if (!isLock) {
            //获取锁失败
            return Result.fail("一个用户只能下一单");
        }
        try {
            //        synchronized(userId.toString().intern()) {
            //TODO 解释代理
            //调用的方法，其实是this.的方式调用的，事务想要生效，还得利用代理来生效
            //获取代理对象（事务）
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
//        }
        }
        finally {
            //释放锁
            lock.unlock();
        }

    }*/

    /**
     * 创建订单信息
     * @param voucherOrder
     * @return
     */
    @Transactional
    //当前方法被spring事务管理
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        //优惠券充足
        //4.一人一单
        Long userId = voucherOrder.getUserId();

        //对同一个用户id加锁，不能二次下单同一张代金券
        //在这里加锁会先释放锁再提交事务，释放锁后其他线程可能在提交事务之前就进入，会出现并发安全问题
//        synchronized(userId.toString().intern()) {
            //4.1查询订单
            int count = query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count();
            //4.2判断是否买过
            if (count > 0) {
                log.error("用户已经购买过一次");
            }

            //5.优惠券充足，扣减库存
            boolean success = seckillVoucherService.update()
                    .setSql("stock = stock - 1") //set stock = stock - 1
                    //where stock = ? and stock = ?
//                .eq("voucher_id", voucherId).eq("stock",seckillVoucher.getStock())
                    //where stock = ? and stock = > 0
                    .eq("voucher_id", voucherOrder.getVoucherId()).gt("stock", 0)
                    .update();
            save(voucherOrder);
//        }
    }
}
