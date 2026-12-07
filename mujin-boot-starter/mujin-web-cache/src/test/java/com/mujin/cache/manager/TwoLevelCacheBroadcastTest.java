package com.mujin.cache.manager;

import com.mujin.cache.message.CacheEvictionMessage;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.concurrent.ConcurrentMapCache;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 两级缓存失效广播时机测试：
 * 未命中回填 / putIfAbsent 首次写入不广播，业务写入（put）/ 删除（evict / clear）广播
 *
 * @author mujin
 * @date 2026-12-01
 */
class TwoLevelCacheBroadcastTest {

    private final List<CacheEvictionMessage> messages = new ArrayList<>();

    private TwoLevelCache newCache() {
        CaffeineCache l1 = new CaffeineCache("testCache",
                com.github.benmanes.caffeine.cache.Caffeine.newBuilder().<Object, Object>build());
        ConcurrentMapCache l2 = new ConcurrentMapCache("testCache");
        return new TwoLevelCache("testCache", l1, l2, this.messages::add, "node-1");
    }

    @Test
    void missFillShouldNotBroadcast() {
        TwoLevelCache cache = this.newCache();
        Callable<String> loader = () -> "value-1";
        String value = cache.get("k1", loader);
        assertEquals("value-1", value);
        assertEquals(0, this.messages.size(), "miss fill should not broadcast an invalidation message");
        // 回填后 L2 中存在值
        assertNotNull(cache.get("k1"));
    }

    @Test
    void l1BackfillFromL2ShouldNotBroadcast() throws Exception {
        CaffeineCache l1 = new CaffeineCache("testCache",
                com.github.benmanes.caffeine.cache.Caffeine.newBuilder().<Object, Object>build());
        ConcurrentMapCache l2 = new ConcurrentMapCache("testCache");
        TwoLevelCache cache = new TwoLevelCache("testCache", l1, l2, this.messages::add, "node-1");
        // 直接写 L2 模拟其他节点写入的数据
        l2.put("k1", "remote-value");
        assertEquals("remote-value", cache.get("k1", () -> "ignored"));
        assertEquals(0, this.messages.size(), "L1 backfill from L2 should not broadcast an invalidation message");
    }

    @Test
    void putIfAbsentFirstWriteShouldNotBroadcast() {
        TwoLevelCache cache = this.newCache();
        assertNull(cache.putIfAbsent("k1", "value-1"));
        assertEquals(0, this.messages.size(), "putIfAbsent first write should not broadcast an invalidation message");
    }

    @Test
    void businessPutShouldBroadcast() {
        TwoLevelCache cache = this.newCache();
        cache.put("k1", "value-1");
        assertEquals(1, this.messages.size(), "business put should broadcast an invalidation message");
        assertEquals("k1", this.messages.get(0).getKey());
    }

    @Test
    void evictShouldBroadcast() {
        TwoLevelCache cache = this.newCache();
        cache.put("k1", "value-1");
        this.messages.clear();
        cache.evict("k1");
        assertEquals(1, this.messages.size(), "evict should broadcast an invalidation message");
        // 已存在删除
        cache.put("k2", "value-2");
        this.messages.clear();
        cache.evictIfPresent("k2");
        assertEquals(1, this.messages.size());
        // 不存在删除
        cache.evictIfPresent("not-exist");
        assertEquals(1, this.messages.size(), "evicting a non-existent key should not broadcast");
    }

    @Test
    void clearShouldBroadcast() {
        TwoLevelCache cache = this.newCache();
        cache.put("k1", "value-1");
        this.messages.clear();
        cache.clear();
        assertEquals(1, this.messages.size(), "clear should broadcast a full invalidation message");
        assertNull(this.messages.get(0).getKey());
    }
}
