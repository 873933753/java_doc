package com.tang.missu.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.missu.vo.SpuDetailVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

/* redis缓存商品详情 30 s */
@Slf4j
@Service
public class SpuDetailService {
    private static final String NOT_FOUND = "";
    // 用于缓存穿透，缓存空值的过期时间
    private static final long NOT_FOUND_TTL_SECONDS = 5;

    private final SpuService spuService;
    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final String keyPrefix;
    private final long ttlSeconds;

    public SpuDetailService(SpuService spuService, StringRedisTemplate redis, ObjectMapper mapper,
                            @Value("${spring.profiles.active:default}") String environment,
                            @Value("${missu.spu-detail-ttl-seconds:0}") long ttlSeconds) {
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
        String key = keyPrefix + id;
        try {
            String json = redis.opsForValue().get(key);
            // 空字符串表示已确认商品不存在，null 才表示 Redis 没有这个键。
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

        // 2. 未命中时查库。数据库异常直接抛出，不写空标记。
        SpuDetailVO detail = spuService.loadDetail(id);

        // 3. 查无商品时短暂缓存空字符串，避免同一个无效 ID 反复查库。
        try {
            if (detail == null) {
                redis.opsForValue().set(key, NOT_FOUND, NOT_FOUND_TTL_SECONDS, TimeUnit.SECONDS);
            } else {
                // Java 对象转换成 JSON 字符串，叫作序列化。
                redis.opsForValue().set(key, mapper.writeValueAsString(detail), ttlSeconds, TimeUnit.SECONDS);
            }
        } catch (DataAccessException | JsonProcessingException e) {
            log.warn("商品缓存写入失败 key={}", key, e);
        }
        return detail;
    }
}
