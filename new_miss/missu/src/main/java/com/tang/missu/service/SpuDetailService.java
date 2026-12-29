package com.tang.missu.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.missu.vo.SpuDetailVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/* 商品详情旁路缓存 */
@Slf4j
@Service
public class SpuDetailService {
    // 增加空键编辑和过期时间
    // Redis 键存在且值为空字符串，表示商品不存在。
    private static final String NOT_FOUND = "";
    // 用于缓存穿透，缓存空值的过期时间
    private static final long NOT_FOUND_TTL_SECONDS = 20;

    private final SpuService spuService;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final String keyPrefix;
    private final long ttlSeconds;
    private final int jitterSeconds;

    public SpuDetailService(SpuService spuService, StringRedisTemplate redis, ObjectMapper mapper,
                            @Value("${spring.profiles.active:default}") String environment,
                            @Value("${missu.spu-detail-ttl-seconds:0}") long ttlSeconds,
                            @Value("${missu.spu-detail-ttl-jitter-seconds:0}") int jitterSeconds) {
        if (jitterSeconds < 0) {
            throw new IllegalArgumentException("商品详情 TTL 随机偏移不能为负数");
        }
        this.jitterSeconds = jitterSeconds;
        this.spuService = spuService;
        this.redis = redis;
        this.mapper = mapper;
        this.keyPrefix = "missu:" + environment + ":spu:detail:v1:";
        this.ttlSeconds = ttlSeconds;
    }

    public SpuDetailVO getDetail(Long id) {
        // ttl=0不缓存
        if (ttlSeconds <= 0) {
            return spuService.loadDetail(id);
        }

        // 1. 命中时直接返回，不开启数据库事务。
        // 缓存命中
        String key = keyPrefix + id;
        try {
            String json = redis.opsForValue().get(key);
            // 命中但是为空标记 -> 返回
            // 空字符串表示已确认商品不存在，null 才表示 Redis 没有这个键。
            // 这里不能用isEmpty，isEmpty包括null和""
            if (NOT_FOUND.equals(json)) {
                return null;
            }
            if (json != null) {
                // JSON 字符串转换成 Java 对象 - 反序列化
                SpuDetailVO cached = mapper.readValue(json, SpuDetailVO.class);
                if (cached != null && id.equals(cached.getId()) && cached.getSkus() != null
                        && cached.getSpuImgs() != null && cached.getSpuDetailImgs() != null) {
                    return cached;
                }
            }
        } catch (DataAccessException e) {
            // 此时redis宕机 - 查数据库
            log.warn("Redis 读取失败，直接查库 key={}", key, e);
            return spuService.loadDetail(id);
        } catch (JsonProcessingException e) {
            log.warn("商品缓存解析失败，重新加载 key={}", key, e);
        }

        // 2. 未命中时查库。如果查询失败会直接抛出异常，后面的 Redis 写入代码不会执行。
        SpuDetailVO detail = spuService.loadDetail(id);

        // 3. 查库成功，将详情写入缓存
        try {
            if (detail == null) {
                redis.opsForValue().set(key, NOT_FOUND, NOT_FOUND_TTL_SECONDS, TimeUnit.SECONDS);
            } else {
                // Java 对象转换成 JSON 字符串，叫作序列化。
                String json = mapper.writeValueAsString(detail);
                // 每次写入单独取随机数，分散批量预热商品的过期时间。上界不包含在内。
                long offset = ThreadLocalRandom.current().nextLong(jitterSeconds + 1L);
                redis.opsForValue().set(key, json, ttlSeconds + offset, TimeUnit.SECONDS);
            }
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("商品缓存写入失败 key={}", key, e);
        }
        return detail;
    }
}
