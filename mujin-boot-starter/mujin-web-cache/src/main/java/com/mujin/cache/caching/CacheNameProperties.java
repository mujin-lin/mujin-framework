package com.mujin.cache.caching;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Duration;

/**
 * 缓存名配置的接口
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
@Data
@NoArgsConstructor
public class CacheNameProperties {

    /**
     * 当前缓存名
     */
    private String cacheName;
    /**
     * 当前缓存名中所有键的过期时间
     */
    private Duration expiry;
    /**
     * 该缓存名的 value 类型（Redis 模式生效）：
     * 声明后 value 使用纯 JSON 序列化（无 @class 字段，与类全名无关），
     * 反序列化按该类型还原；未声明时使用默认序列化（JSON + @class 类型信息）
     */
    private Class<?> valueType;

    public CacheNameProperties(String cacheName, Duration expiry) {
        this.expiry = expiry;
        this.cacheName = cacheName;
    }

    public CacheNameProperties(String cacheName) {
        this(cacheName, null);
    }

    public CacheNameProperties(String cacheName, Duration expiry, Class<?> valueType) {
        this(cacheName, expiry);
        this.valueType = valueType;
    }

    public CacheNameProperties(String cacheName, Class<?> valueType, Duration expiry) {
        this(cacheName, expiry);
        this.valueType = valueType;
    }
}
