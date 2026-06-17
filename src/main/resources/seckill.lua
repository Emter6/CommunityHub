--1.参数列表
--1.1优惠券id
local voucherId = ARGV[1]
--1.2.用户id
local userId = ARGV[2]
--1.3.订单id
local orderId = ARGV[3]

--2.数据key
--2.1库存key
local stockKey = 'seckill:stock:'..voucherId
--2.2.订单key
local orderKey = 'seckill:order:'..voucherId

--3.脚本业务
--3.1判断库存是否充足
local stock = redis.call('get', stockKey)
if(stock == false or tonumber(stock) <= 0)then
    --3.1不足,返回1
    return 1
end
--3.2充足,判断用户是否下单SISMEMBER orderKey userId
if(redis.call('sismember',orderKey,userId) == 1)then
    --3.3已下单,说明重复下单,返回2
    return 2
end
--3.4未下单,可以购买,扣减库存
redis.call('incrby',stockKey,-1)
--3.5下单,保存用户信息
redis.call('sadd',orderKey,userId)
--3.6发送消息到队列中，xadd stream.orders * k1 v1 k2 v2
redis.call('xadd','stream.orders','*','voucherId',voucherId,'userId',userId,'id',orderId)
return 0
