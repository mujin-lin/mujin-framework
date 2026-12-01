package com.mujin.cache.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Caffeine 本地缓存配置属性
 * <p>
 * 与 Redis 侧 {@code spring.cache.redis.*} 对齐：
 * 命名空间默认 {@code cache:${spring.application.name}:}，业务侧只需书写
 * {@code @Cacheable(cacheNames = "xxx")} 即自动落到 {@code cache:<appName>:xxx} 缓存空间。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Data
@ConfigurationProperties(prefix = "spring.cache.caffeine")
public class CaffeineCacheProperties {

    /**
     * 默认过期时间：未按缓存名单独配置（SimpleCacheNameCaching）且运行时动态创建时使用；
     * 未配置时默认 900 秒
     */
    private Duration timeToLive;

    /**
     * 缓存 key 命名空间前缀，默认 {@code cache:${spring.application.name}:}
     */
    private String keyPrefix;

    /**
     * 是否允许缓存 null 值，默认允许
     */
    private boolean cacheNullValues = true;
}
