package com.mujin.cache.enums;

import lombok.Getter;
import org.springframework.cache.annotation.Cacheable;

/**
 * 缓存管理器的类型
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
@Getter
public enum CacheManagerEnum {
    /**
     * 简单的内存,进行缓存
     */
    SIMPLE("simpleCacheManager"),
    /**
     * redis 进行缓存
     */
    REDIS("cacheManager"),
    /**
     * redis和 simple都进行使用，由用户在 cacheable中的 cacheManager中指定<br/>
     * 使用此种类型是redis的名字为 cacheManager，simple为 simpleCacheManager
     * {@link Cacheable#cacheManager()}
     */
    MIX("mixCacheManager"),
    /**
     * 两级缓存：Caffeine 作为 L1 本地缓存，Redis 作为 L2 二级缓存<br/>
     * 读路径：L1 命中直接返回，未命中回源 L2 并回填 L1；写/删路径：双写双删，
     * 并通过 Redis Pub/Sub 广播失效通知，各节点收到后清除自己的 L1
     */
    TWO_LEVEL("twoLevelCacheManager");

    /**
     * 缓存管理器的名字
     */
    private final String managerName;

    CacheManagerEnum(String managerName){
        this.managerName=managerName;
    }

}
