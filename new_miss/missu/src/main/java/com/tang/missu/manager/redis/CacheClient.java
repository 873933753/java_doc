package com.tang.missu.manager.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.missu.exception.http.CacheBusyException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.Collections;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Lazy;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;

/*通用缓存组件*/
// Redis GET SET
// 空值缓存
// 随机TTL
// 异常处理
@Slf4j
@Component
public class CacheClient {
    private static final String NOT_FOUND = "";
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final RedissonClient redisson;
    // 固定分组避免为每个商品永久保存一把锁。不同键可能落在同一组。
    private final Object[] rebuildLocks = new Object[64];

    public CacheClient(StringRedisTemplate redis, ObjectMapper mapper, @Lazy RedissonClient redisson) {
        this.redisson = redisson;
        this.redis = redis;
        this.mapper = mapper;
        for (int i = 0; i < rebuildLocks.length; i++) {
            rebuildLocks[i] = new Object();
        }
    }

    /** 所有时间均以秒为单位。基础 TTL 非正时跳过缓存。 */
    public static final class Ttl {
        private final long baseSeconds;
        private final int jitterSeconds;
        private final long notFoundSeconds;

        /**
         * @param baseSeconds 非空结果的基础缓存时长（秒），小于等于 0 时跳过缓存
         * @param jitterSeconds 随机偏移上限（秒），必须非负。每次写入非空结果时，在基础时长上随机增加 0 到该上限之间的整数秒（含两端）
         * @param notFoundSeconds 数据不存在时空标记的缓存时长（秒），必须大于 0，不叠加随机偏移
         */
        public Ttl(long baseSeconds, int jitterSeconds, long notFoundSeconds) {
            if (jitterSeconds < 0 || notFoundSeconds <= 0) {
                throw new IllegalArgumentException("TTL 随机偏移不能为负数，空值 TTL 必须为正数");
            }
            this.baseSeconds = baseSeconds;
            this.jitterSeconds = jitterSeconds;
            this.notFoundSeconds = notFoundSeconds;
        }

        private long nextSeconds() {
            // 每次写入独立取值，nextLong 的上界不包含在内。
            return baseSeconds + ThreadLocalRandom.current().nextLong(jitterSeconds + 1L);
        }
    }

    /**
     * 优先查询缓存，回源确认数据不存在时缓存空标记，防止缓存穿透。
     *
     * @param <ID> 数据标识的类型 - 不同业务的 ID 类型可能不同(Long or String or 	Integer)
     * @param <R> 查询结果的类型 - 这里的 R 可以代表：SpuDetailVO，CouponVO，UserVO...
     * @param keyPrefix 缓存键前缀，与 id 直接拼接成完整的缓存键
     * @param id 数据标识，用于构造缓存键、校验缓存和回源查询
     * @param type 将缓存中的 JSON 反序列化为查询结果时使用的目标类型
     * @param loader 仅在需要回源时按 id 查询数据，返回 null 表示确认数据不存在
     * @param isValid 根据 id 和反序列化后的非空缓存值判断是否可用，返回 false 时重新回源
     * @param ttl 缓存过期策略，包含基础时长、随机偏移和空标记时长（单位为秒），基础时长小于等于 0 时跳过缓存
     * @return 查询结果，数据不存在时返回 null
     */
     // ID - 声明泛型参数,R - 回类类型的结果
    public <ID, R> R queryWithPassThrough(String keyPrefix, ID id, Class<R> type,
                                          Function<ID, R> loader, BiPredicate<ID, R> isValid,
                                          Ttl ttl) {
        String key = keyPrefix + id;
        return readOrElse(key, id, type, loader, isValid, ttl, false,
                () -> loadAndCache(key, id, loader, ttl));
    }

    // synchronized 互斥锁（本地锁 - 同一个 JVM 进程内的线程）
    /** 单 JVM 双重检查，命中缓存时无需竞争锁。 */
    public <ID, R> R queryWithLocalLock(String keyPrefix, ID id, Class<R> type,
                                         Function<ID, R> loader, BiPredicate<ID, R> isValid,
                                         Ttl ttl) {
        String key = keyPrefix + id;
        // 第一次检查：只有未命中时才执行下面的 Lambda。
        return readOrElse(key, id, type, loader, isValid, ttl, false, () -> {
            Object lock = rebuildLocks[Math.floorMod(key.hashCode(), rebuildLocks.length)];
            synchronized (lock) {
                // 双重检查
                // 第二次检查：等待期间，其他线程可能已回填正常数据或空标记。
                return queryWithPassThrough(keyPrefix, id, type, loader, isValid, ttl);
            }
        });
    }

    private static final DefaultRedisScript<Long> UNLOCK = new DefaultRedisScript<>();
    private static final long LOCK_SECONDS = 10;
    private static final long WAIT_NANOS = TimeUnit.SECONDS.toNanos(1);

    static {
        UNLOCK.setLocation(new ClassPathResource("lua/unlock.lua"));
        UNLOCK.setResultType(Long.class);
    }

    /** 单 Redis 实验：未获得锁时先等、再读缓存，超时不绕过锁查库。 */
    public <ID, R> R queryWithRedisLock(String keyPrefix, ID id, Class<R> type,
                                        Function<ID, R> loader, BiPredicate<ID, R> isValid, Ttl ttl) {
        if (ttl.baseSeconds <= 0) {
            return loader.apply(id);
        }
        String key = keyPrefix + id;
        String lockKey = "lock:" + key;
        long deadline = System.nanoTime() + WAIT_NANOS;
        while (true) {
            String json;
            try {
                json = redis.opsForValue().get(key);
            } catch (DataAccessException e) {
                log.warn("读取缓存失败 key={}", key, e);
                throw new CacheBusyException();
            }
            if (NOT_FOUND.equals(json)) {
                return null;
            }
            R cached = decode(json, id, type, isValid, key);
            if (cached != null) {
                return cached;
            }
            if (deadline - System.nanoTime() <= 0 || Thread.currentThread().isInterrupted()) {
                throw new CacheBusyException();
            }

            String token = UUID.randomUUID().toString();
            boolean acquired;
            try {
                acquired = Boolean.TRUE.equals(redis.opsForValue()
                        .setIfAbsent(lockKey, token, LOCK_SECONDS, TimeUnit.SECONDS));
            } catch (DataAccessException e) {
                log.warn("获取缓存重建锁失败 key={}", lockKey, e);
                throw new CacheBusyException();
            }
            if (acquired) {
                try {
                    // 其他实例可能在首次 GET 与加锁之间完成回填，复用已有方法做第二次检查。
                    return queryWithPassThrough(keyPrefix, id, type, loader, isValid, ttl);
                } finally {
                    try {
                        redis.execute(UNLOCK, Collections.singletonList(lockKey), token);
                    } catch (DataAccessException e) {
                        log.warn("释放锁失败，等待租约到期 key={}", lockKey, e);
                    }
                }
            }

            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                throw new CacheBusyException();
            }
            try {
                long pause = ThreadLocalRandom.current().nextLong(30, 51);
                TimeUnit.NANOSECONDS.sleep(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(pause)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CacheBusyException();
            }
        }
    }

    /** 只限制抢锁等待时间，不指定固定租约，让看门狗在慢回源期间续期。 */
    public <ID, R> R queryWithRedissonLock(String keyPrefix, ID id, Class<R> type,
                                           Function<ID, R> loader, BiPredicate<ID, R> isValid, Ttl ttl) {
        String key = keyPrefix + id;
        return readOrElse(key, id, type, loader, isValid, ttl, true, () -> {
            RLock lock = acquireRebuildLock("lock:" + key);
            try {
                // 等锁期间可能已经回填了数据或空标记。
                return readOrElse(key, id, type, loader, isValid, ttl, true,
                        () -> loadAndCache(key, id, loader, ttl));
            } finally {
                try {
                    if (lock.isHeldByCurrentThread()) {
                        lock.unlock();
                    }
                } catch (RuntimeException e) {
                    log.warn("释放 Redisson 锁失败 key={}", key, e);
                }
            }
        });
    }

    private RLock acquireRebuildLock(String lockKey) {
        if (Thread.currentThread().isInterrupted()) {
            throw new CacheBusyException();
        }
        try {
            RLock lock = redisson.getLock(lockKey);
            boolean acquired = lock.tryLock(1, TimeUnit.SECONDS);
            if (acquired) {
                return lock;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.warn("获取 Redisson 锁失败 key={}", lockKey, e);
        }
        throw new CacheBusyException();
    }

    private <ID, R> R readOrElse(String key, ID id, Class<R> type, Function<ID, R> loader,
                                 BiPredicate<ID, R> isValid, Ttl ttl, boolean failClosed, Supplier<R> onMiss) {
        if (ttl.baseSeconds <= 0) {
            return loader.apply(id);
        }
        String json;
        try {
            // 2. 查询 Redis
            json = redis.opsForValue().get(key);
        } catch (DataAccessException e) {
            if (failClosed) {
                log.warn("缓存读取失败，拒绝无保护回源 key={}", key, e);
                throw new CacheBusyException();
            }
            log.warn("Redis 读取失败，直接回源 key={}", key, e);
            return loader.apply(id);
        }

        // 3. 命中空值缓存
        // 空字符串命中空标记，null 才表示没有这个键。
        if (NOT_FOUND.equals(json)) {
            return null;
        }
        // 4. 命中正常缓存
        R cached = decode(json, id, type, isValid, key);
        return cached != null ? cached : onMiss.get();
    }

    private <ID, R> R decode(String json, ID id, Class<R> type, BiPredicate<ID, R> isValid, String key) {
        if (json != null) {
            try {
                R cached = mapper.readValue(json, type);
                if (cached != null && isValid.test(id, cached)) {
                    return cached;
                }
            } catch (JsonProcessingException e) {
                log.warn("缓存解析失败，重新加载 key={}", key, e);
            }
        }

        return null;
    }

    private <ID, R> R loadAndCache(String key, ID id, Function<ID, R> loader, Ttl ttl) {
        // 5. 查询数据库
        // 数据库异常直接抛出，避免把查询失败缓存成数据不存在。
        R result = loader.apply(id);
        try {
            if (result == null) {
                // 写入 Redis - 空值
                redis.opsForValue().set(key, NOT_FOUND, ttl.notFoundSeconds, TimeUnit.SECONDS);
            } else {
                // 写入 Redis - 有数据
                redis.opsForValue().set(key, mapper.writeValueAsString(result), ttl.nextSeconds(), TimeUnit.SECONDS);
            }
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("缓存写入失败 key={}", key, e);
        }
        return result;
    }
}
