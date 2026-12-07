package com.mujin.cache.testscan;

import com.mujin.cache.caching.AbstractSimpleCaching;
import com.mujin.cache.caching.CacheNameProperties;

import java.time.Duration;
import java.util.List;

/**
 * 集成测试用缓存配置
 *
 * @author mujin
 * @date 2026-12-02
 */
public class TestCacheCaching extends AbstractSimpleCaching {
    @Override
    public List<CacheNameProperties> cacheNames() {
        return List.of(new CacheNameProperties("testCache", Duration.ofMinutes(5)));
    }
}
