package com.mujin.cache.caching;

import org.springframework.data.redis.serializer.RedisSerializer;

import java.util.List;

/**
 * 统一的缓存空间注解配置接口
 * <p>
 * SIMPLE / REDIS / TWO_LEVEL 三种模式的扫描器均扫描本接口的实现类，
 * 实现 {@link #cacheNames()} 即可按缓存名声明过期时间；
 * Redis 特有配置（前缀、序列化器）提供默认方法，返回 null 时使用框架默认值：
 * 命名空间 {@code cache:${spring.application.name}:}、value JSON 序列化、key 字符串序列化。
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
public interface SimpleCacheNameCaching extends CacheManagerCacheNameCaching {

    /**
     * 缓存空间前缀（Redis 模式生效），返回 null 时使用默认值
     * {@code cache:${spring.application.name}:}
     *
     * @return String 缓存前缀，默认 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    default String cachePrefix() {
        return null;
    }

    /**
     * 缓存 key 序列化器（Redis 模式生效），返回 null 时使用默认配置（字符串序列化）
     *
     * @return RedisSerializer&lt;String&gt; key 序列化器，默认 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    default RedisSerializer<String> keySerializer() {
        return null;
    }

    /**
     * 缓存 value 序列化器（Redis 模式生效），返回 null 时使用默认配置（JSON 序列化）
     *
     * @return RedisSerializer&lt;?&gt; value 序列化器，默认 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    default RedisSerializer<?> valueSerializer() {
        return null;
    }

    @Override
    List<CacheNameProperties> cacheNames();
}
