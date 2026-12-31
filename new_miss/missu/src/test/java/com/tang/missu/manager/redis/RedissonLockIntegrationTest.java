package com.tang.missu.manager.redis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tang.missu.exception.http.CacheBusyException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

// 仅连接显式指定的本机测试 Redis。两个独立 Redisson 客户端共用 DB 7。
@EnabledIfSystemProperty(named = "missu.test.redis.port", matches = "[0-9]+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RedissonLockIntegrationTest {
    private LettuceConnectionFactory factory;
    private StringRedisTemplate redis;
    private RedissonClient first, second;
    private CacheClient a, b;
    private final ExecutorService pool = Executors.newFixedThreadPool(10);
    private final AtomicInteger loads = new AtomicInteger();
    private String prefix;

    @BeforeAll
    void connect() {
        RedisProperties props = new RedisProperties();
        props.setHost("127.0.0.1");
        props.setPort(Integer.getInteger("missu.test.redis.port"));
        props.setDatabase(7);
        factory = new LettuceConnectionFactory(props.getHost(), props.getPort());
        factory.setDatabase(props.getDatabase());
        factory.afterPropertiesSet();
        redis = new StringRedisTemplate(factory);
        RedissonConfig config = new RedissonConfig();
        first = config.redissonClient(props);
        second = config.redissonClient(props);
        a = new CacheClient(redis, new ObjectMapper(), first);
        b = new CacheClient(redis, new ObjectMapper(), second);
    }

    @BeforeEach
    void reset() {
        prefix = "test:redisson:" + UUID.randomUUID() + ":";
        loads.set(0);
    }

    @AfterAll
    void close() {
        pool.shutdownNow();
        if (first != null) first.shutdown();
        if (second != null) second.shutdown();
        if (factory != null) factory.destroy();
    }

    private String query(CacheClient client, Function<Long, String> loader) {
        return client.queryWithRedissonLock(prefix, 2L, String.class, id -> {
            loads.incrementAndGet();
            return loader.apply(id);
        }, (id, value) -> true, new CacheClient.Ttl(30, 0, 20));
    }

    @Test
    void tenColdReadsAndOneHotRead() throws Exception {
        CyclicBarrier start = new CyclicBarrier(10);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            CacheClient client = i % 2 == 0 ? a : b;
            results.add(pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return query(client, id -> "detail");
            }));
        }
        for (Future<String> result : results) assertEquals("detail", result.get(6, TimeUnit.SECONDS));
        assertEquals(1, loads.get());
        assertEquals("detail", query(b, id -> "unexpected"));
        assertEquals(1, loads.get());
    }

    @Test
    void exceptionReleasesAndMissingProductIsCached() {
        assertThrows(IllegalStateException.class, () -> query(a, id -> { throw new IllegalStateException(); }));
        assertFalse(redis.hasKey("lock:" + prefix + 2));
        assertFalse(redis.hasKey(prefix + 2));
        assertNull(query(b, id -> null));
        assertEquals("", redis.opsForValue().get(prefix + 2));
        assertNull(query(a, id -> "unexpected"));
        assertEquals(2, loads.get());
    }

    @Test
    void slowLoadOutlivesInitialLease() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<String> owner = pool.submit(() -> query(a, id -> {
            entered.countDown();
            try {
                assertTrue(release.await(55, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
            return "detail";
        }));
        String lockKey = "lock:" + prefix + 2;
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            long initial = first.getConfig().getLockWatchdogTimeout();
            long start = System.nanoTime();
            long previous = redis.getExpire(lockKey, TimeUnit.MILLISECONDS);
            assertTrue(previous > 0 && previous <= initial);
            boolean renewed = false;
            boolean attempted = false;
            while (true) {
                Thread.sleep(500);
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
                long ttl = redis.getExpire(lockKey, TimeUnit.MILLISECONDS);
                assertTrue(ttl > 0);
                if (ttl > previous) renewed = true;
                if (ttl > previous || elapsed > initial) {
                    System.out.printf("watchdog: initial=%d elapsed=%d ttl=%d->%d%n", initial, elapsed, previous, ttl);
                }
                previous = ttl;
                if (!attempted && elapsed >= 11000) {
                    attempted = true;
                    long before = System.nanoTime();
                    CacheBusyException busy = assertThrows(CacheBusyException.class, () -> query(b, id -> "duplicate"));
                    long wait = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);
                    System.out.printf("waiter: entered=%d wait=%d loads=%d%n", elapsed, wait, loads.get());
                    assertEquals(503, busy.getHttpStatusCode().intValue());
                    assertEquals(30004, busy.getCode().intValue());
                    assertTrue(wait >= 800 && wait < 3000);
                }
                if (elapsed > initial && attempted) break;
            }
            assertTrue(renewed);
            assertFalse(owner.isDone());
            assertEquals(1, loads.get());
        } finally {
            release.countDown();
        }
        assertEquals("detail", owner.get(5, TimeUnit.SECONDS));
        assertFalse(redis.hasKey(lockKey));
        assertEquals("detail", query(b, id -> "unexpected"));
        assertEquals(1, loads.get());
    }
}
