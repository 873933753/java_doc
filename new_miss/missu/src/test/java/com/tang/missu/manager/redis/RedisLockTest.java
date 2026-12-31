package com.tang.missu.manager.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RedissonClient;
import com.tang.missu.exception.http.CacheBusyException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class RedisLockTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final CacheClient client = new CacheClient(redis, new ObjectMapper(), mock(RedissonClient.class));
    private final AtomicInteger loads = new AtomicInteger();

    RedisLockTest() {
        when(redis.opsForValue()).thenReturn(values);
    }

    private String query() {
        return client.queryWithRedisLock("test:", 2L, String.class, id -> {
            loads.incrementAndGet();
            return "loaded";
        }, (id, value) -> true, new CacheClient.Ttl(30, 0, 20));
    }

    @Test
    void waitingThreadUsesNewCacheWithoutTryingLockAgain() {
        when(values.get("test:2")).thenReturn(null, "\"fresh\"");
        assertEquals("fresh", query());
        assertEquals(0, loads.get());
        verify(values).setIfAbsent(eq("lock:test:2"), anyString(), eq(10L), eq(TimeUnit.SECONDS));
        verify(redis, never()).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    void newOwnerChecksAgainAndReleasesEvenForEmptyMarker() {
        when(values.get("test:2")).thenReturn(null, "");
        when(values.setIfAbsent(eq("lock:test:2"), anyString(), eq(10L), eq(TimeUnit.SECONDS))).thenReturn(true);
        assertNull(query());
        assertEquals(0, loads.get());
        verify(redis).execute(any(RedisScript.class), eq(Collections.singletonList("lock:test:2")), anyString());
    }

    @Test
    void timeoutDoesNotQueryDatabaseOrDeleteAnotherOwnersLock() {
        CacheBusyException error = assertThrows(CacheBusyException.class, this::query);
        assertEquals(Integer.valueOf(503), error.getHttpStatusCode());
        assertEquals(0, loads.get());
        verify(redis, never()).execute(any(RedisScript.class), anyList(), anyString());
    }

    @Test
    void loaderFailureStillReleasesLock() {
        when(values.setIfAbsent(eq("lock:test:2"), anyString(), eq(10L), eq(TimeUnit.SECONDS))).thenReturn(true);
        assertThrows(IllegalStateException.class, () -> client.queryWithRedisLock(
                "test:", 2L, String.class, id -> { throw new IllegalStateException(); },
                (id, value) -> true, new CacheClient.Ttl(30, 0, 20)));
        verify(redis).execute(any(RedisScript.class), eq(Collections.singletonList("lock:test:2")), anyString());
    }
}
