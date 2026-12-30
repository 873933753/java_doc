-- 只有当前持有者可以删除锁，比较和删除在 Redis 中一次执行。
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('DEL', KEYS[1])
end
return 0
