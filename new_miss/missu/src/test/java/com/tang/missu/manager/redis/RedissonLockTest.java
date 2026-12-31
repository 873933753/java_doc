package com.tang.missu.manager.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.missu.exception.http.CacheBusyException;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class RedissonLockTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final RedissonClient redisson = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);
    private final CacheClient client = new CacheClient(redis, new ObjectMapper(), redisson);

    RedissonLockTest() {
        when(redis.opsForValue()).thenReturn(values);
        when(redisson.getLock("lock:test:2")).thenReturn(lock);
    }

    private String query() {
        return client.queryWithRedissonLock("test:", 2L, String.class,
                id -> fail("should not load"), (id, value) -> true, new CacheClient.Ttl(30, 0, 20));
    }

    @Test
    void rechecksInsideLockAndDoesNotUnlockAnotherOwner() throws Exception {
        when(values.get("test:2")).thenReturn(null, "\"fresh\"");
        when(lock.tryLock(1, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(false);
        assertEquals("fresh", query());
        verify(lock, never()).unlock();
    }

    @Test
    void rechecksEmptyMarkerAndUnlocks() throws Exception {
        when(values.get("test:2")).thenReturn(null, "");
        when(lock.tryLock(1, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        assertNull(query());
        verify(lock).unlock();
    }

    @Test
    void interruptedWaitRestoresFlag() throws Exception {
        when(lock.tryLock(1, TimeUnit.SECONDS)).thenThrow(new InterruptedException());
        try {
            assertThrows(CacheBusyException.class, this::query);
            assertTrue(Thread.currentThread().isInterrupted());
            verify(lock, never()).unlock();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void redisFailureDoesNotBypassLock() {
        when(values.get("test:2")).thenThrow(new RedisConnectionFailureException("offline"));
        assertThrows(CacheBusyException.class, this::query);
        verifyNoInteractions(redisson);
    }
}
