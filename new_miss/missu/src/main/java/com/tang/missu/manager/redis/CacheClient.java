package com.tang.missu.manager.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;
import java.util.function.Function;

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

    public CacheClient(StringRedisTemplate redis, ObjectMapper mapper) {
        this.redis = redis;
        this.mapper = mapper;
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
        if (ttl.baseSeconds <= 0) {
            return loader.apply(id);
        }

        String key = keyPrefix + id;
        String json;
        try {
            json = redis.opsForValue().get(key);
        } catch (DataAccessException e) {
            log.warn("Redis 读取失败，直接回源 key={}", key, e);
            return loader.apply(id);
        }

        // 空字符串命中空标记，null 才表示没有这个键。
        if (NOT_FOUND.equals(json)) {
            return null;
        }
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

        // 数据库异常直接抛出，避免把查询失败缓存成数据不存在。
        R result = loader.apply(id);
        try {
            if (result == null) {
                redis.opsForValue().set(key, NOT_FOUND, ttl.notFoundSeconds, TimeUnit.SECONDS);
            } else {
                redis.opsForValue().set(key, mapper.writeValueAsString(result), ttl.nextSeconds(), TimeUnit.SECONDS);
            }
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("缓存写入失败 key={}", key, e);
        }
        return result;
    }
}
