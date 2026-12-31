package com.tang.missu.service;

import com.tang.missu.manager.redis.CacheClient;
import com.tang.missu.vo.SpuDetailVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SpuDetailService {
    // 缓存空值时间 - 20s
    private static final long NOT_FOUND_TTL_SECONDS = 20;

    private final SpuService spuService;
    private final CacheClient cacheClient;
    private final String keyPrefix;
    private final CacheClient.Ttl ttl;

    public SpuDetailService(SpuService spuService, CacheClient cacheClient,
                            @Value("${spring.profiles.active:default}") String environment,
                            @Value("${missu.spu-detail-ttl-seconds:0}") long ttlSeconds,
                            @Value("${missu.spu-detail-ttl-jitter-seconds:0}") int jitterSeconds) {
        this.spuService = spuService;
        this.cacheClient = cacheClient;
        this.keyPrefix = "missu:" + environment + ":spu:detail:v1:";
        this.ttl = new CacheClient.Ttl(ttlSeconds, jitterSeconds, NOT_FOUND_TTL_SECONDS);
    }

    public SpuDetailVO getDetail(Long id) {
        return cacheClient.queryWithLocalLock(
                keyPrefix, id, SpuDetailVO.class,
                spuService::loadDetail, this::isValidDetail, ttl);
    }

    public SpuDetailVO getDetailWithRedisLock(Long id) {
        return cacheClient.queryWithRedisLock(
                keyPrefix + "distributed:", id, SpuDetailVO.class,
                spuService::loadDetail, this::isValidDetail, ttl);
    }

    public SpuDetailVO getDetailWithRedisson(Long id) {
        return cacheClient.queryWithRedissonLock(
                keyPrefix + "redisson:", id, SpuDetailVO.class,
                spuService::loadDetail, this::isValidDetail, ttl);
    }

    private boolean isValidDetail(Long id, SpuDetailVO cached) {
        return id.equals(cached.getId()) && cached.getSkus() != null
                && cached.getSpuImgs() != null && cached.getSpuDetailImgs() != null;
    }
}
