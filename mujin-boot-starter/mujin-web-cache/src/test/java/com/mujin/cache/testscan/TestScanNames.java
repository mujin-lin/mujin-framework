package com.mujin.cache.testscan;

import com.mujin.cache.caching.CacheNameProperties;
import com.mujin.cache.caching.SimpleCacheNameCaching;

import java.util.List;

/**
 *
 * @author wuchenglin
 * @date 2026-12-01
 */
public class TestScanNames implements SimpleCacheNameCaching {
    @Override
    public List<CacheNameProperties> cacheNames() {
        return List.of(new CacheNameProperties("testCache"));
    }
}
