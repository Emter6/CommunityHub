-- 比较线程标识与锁中标识是否一致
if(redis.call("get",KEYS[1]) == ARVG[1]) then
    -- 相等，释放锁
    return redis.call("del",KEYS[1])
end
return 0