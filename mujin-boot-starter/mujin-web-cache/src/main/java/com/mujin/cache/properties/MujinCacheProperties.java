package com.mujin.cache.properties;

import cn.hutool.core.collection.CollectionUtil;
import com.mujin.cache.enums.CacheManagerEnum;
import jakarta.annotation.PostConstruct;
import lombok.AccessLevel;
import lombok.Data;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * 框架缓存配置属性（主配置类）
 * <p>
 * 统一命名空间 {@code mujin.web.config.cache.*}，集中原散落在
 * {@code spring.cache.type} / {@code spring.cache.cache-names} /
 * {@code spring.cache.caffeine.*} / {@code spring.cache.redis.*} 的全部配置项，
 * 并由 spring-boot-configuration-processor 自动生成 spring-configuration-metadata.json
 * （IDE 补全 + 配置文档自述）。
 * <p>
 * 兼容策略：新前缀显式配置优先，未配置的字段回落到 {@code spring.cache.*} 旧配置
 * （{@link SpringCacheProperties} 兼容层，绑定后在 {@link #mergeLegacy()} 中合并），
 * 仍无则采用框架默认值。装配开关不做兼容，必须使用新前缀
 * {@code mujin.web.config.cache.enabled}。
 *
 * @author mujin
 * @date 2026-12-02
 */
@Data
@ConfigurationProperties(prefix = "mujin.web.config.cache")
public class MujinCacheProperties {

    /**
     * 缓存装配开关：是否创建框架的缓存管理器体系
     */
    private Boolean enabled;

    /**
     * 缓存管理器类型（原 spring.cache.type）：SIMPLE / REDIS / MIX / TWO_LEVEL，
     * 未配置时按 SIMPLE 处理
     */
    private CacheManagerEnum type;

    /**
     * 预置缓存名列表（原 spring.cache.cache-names），
     * 用于 RedisCacheManager 初始化时预注册缓存
     */
    private List<String> cacheNames;

    /**
     * 本地 Caffeine 配置（原 spring.cache.caffeine.*）
     */
    private Caffeine caffeine = new Caffeine();

    /**
     * Redis 缓存配置（原 spring.cache.redis.*）
     */
    private Redis redis = new Redis();

    /**
     * spring.cache.* 旧命名空间兼容层（绑定后由 mergeLegacy 合并到当前属性）。
     * 不提供 getter/setter：避免 configuration-processor 将内部字段误生成元数据
     */
    @Autowired(required = false)
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private SpringCacheProperties legacy;

    /**
     * 合并 spring.cache.* 旧命名空间配置：
     * 当前字段已显式配置（非 null）则保留，否则回落到兼容层对应字段
     *
     * @date 2026-12-02
     */
    @PostConstruct
    public void mergeLegacy() {
        if (Objects.isNull(this.legacy)) {
            return;
        }
        SpringCacheProperties legacy = this.legacy;
        if (Objects.isNull(this.type)) {
            this.type = legacy.getType();
        }
        if (CollectionUtil.isEmpty(this.cacheNames)) {
            this.cacheNames = legacy.getCacheNames();
        }
        SpringCacheProperties.Caffeine legacyCaffeine = legacy.getCaffeine();
        if (Objects.nonNull(legacyCaffeine)) {
            if (Objects.isNull(this.caffeine)) {
                this.caffeine = new Caffeine();
            }
            if (Objects.isNull(this.caffeine.getTimeToLive())) {
                this.caffeine.setTimeToLive(legacyCaffeine.getTimeToLive());
            }
            if (Objects.isNull(this.caffeine.getKeyPrefix())) {
                this.caffeine.setKeyPrefix(legacyCaffeine.getKeyPrefix());
            }
            if (Objects.isNull(this.caffeine.getCacheNullValues())) {
                this.caffeine.setCacheNullValues(legacyCaffeine.getCacheNullValues());
            }
        }
        SpringCacheProperties.Redis legacyRedis = legacy.getRedis();
        if (Objects.nonNull(legacyRedis)) {
            if (Objects.isNull(this.redis)) {
                this.redis = new Redis();
            }
            if (Objects.isNull(this.redis.getEnableStatistics())) {
                this.redis.setEnableStatistics(legacyRedis.getEnableStatistics());
            }
            if (Objects.isNull(this.redis.getTimeToLive())) {
                this.redis.setTimeToLive(legacyRedis.getTimeToLive());
            }
            if (Objects.isNull(this.redis.getKeyPrefix())) {
                this.redis.setKeyPrefix(legacyRedis.getKeyPrefix());
            }
            if (Objects.isNull(this.redis.getCacheNullValues())) {
                this.redis.setCacheNullValues(legacyRedis.getCacheNullValues());
            }
            if (Objects.isNull(this.redis.getUseKeyPrefix())) {
                this.redis.setUseKeyPrefix(legacyRedis.getUseKeyPrefix());
            }
        }
    }

    /**
     * 本地 Caffeine 过期时间，未配置时默认 3 分钟
     *
     * @return Duration 过期时间
     * @date 2026-12-02
     */
    public Duration resolveCaffeineTimeToLive() {
        return Objects.nonNull(this.caffeine) && Objects.nonNull(this.caffeine.getTimeToLive())
                ? this.caffeine.getTimeToLive() : Duration.ofMinutes(3L);
    }

    /**
     * 本地 Caffeine key 前缀，未配置时返回 null（由调用方按 applicationName 生成默认前缀）
     *
     * @return String key 前缀
     * @date 2026-12-02
     */
    public String resolveCaffeineKeyPrefix() {
        return Objects.nonNull(this.caffeine) ? this.caffeine.getKeyPrefix() : null;
    }

    /**
     * 本地 Caffeine 是否允许缓存 null 值，未配置时默认允许
     *
     * @return boolean 是否允许缓存 null 值
     * @date 2026-12-02
     */
    public boolean resolveCaffeineCacheNullValues() {
        return Objects.isNull(this.caffeine) || Objects.isNull(this.caffeine.getCacheNullValues())
                || Boolean.TRUE.equals(this.caffeine.getCacheNullValues());
    }

    /**
     * Redis 是否开启统计，未配置时默认关闭
     *
     * @return boolean 是否开启统计
     * @date 2026-12-02
     */
    public boolean resolveRedisEnableStatistics() {
        return Objects.nonNull(this.redis) && Boolean.TRUE.equals(this.redis.getEnableStatistics());
    }

    /**
     * Redis 过期时间，未配置时默认 3 分钟
     *
     * @return Duration 过期时间
     * @date 2026-12-02
     */
    public Duration resolveRedisTimeToLive() {
        return Objects.nonNull(this.redis) && Objects.nonNull(this.redis.getTimeToLive())
                ? this.redis.getTimeToLive() : Duration.ofMinutes(3L);
    }

    /**
     * Redis key 前缀，未配置时返回 null（由调用方按 applicationName 生成默认前缀）
     *
     * @return String key 前缀
     * @date 2026-12-02
     */
    public String resolveRedisKeyPrefix() {
        return Objects.nonNull(this.redis) ? this.redis.getKeyPrefix() : null;
    }

    /**
     * Redis 是否允许缓存 null 值，未配置时默认允许
     *
     * @return boolean 是否允许缓存 null 值
     * @date 2026-12-02
     */
    public boolean resolveRedisCacheNullValues() {
        return Objects.isNull(this.redis) || Objects.isNull(this.redis.getCacheNullValues())
                || Boolean.TRUE.equals(this.redis.getCacheNullValues());
    }

    /**
     * Redis 是否使用 key 前缀，未配置时默认使用
     *
     * @return boolean 是否使用 key 前缀
     * @date 2026-12-02
     */
    public boolean resolveRedisUseKeyPrefix() {
        return Objects.isNull(this.redis) || Objects.isNull(this.redis.getUseKeyPrefix())
                || Boolean.TRUE.equals(this.redis.getUseKeyPrefix());
    }

    /**
     * 本地 Caffeine 配置
     *
     * @author mujin
     * @date 2026-12-02
     */
    @Data
    public static class Caffeine {

        /**
         * 默认过期时间：未按缓存名单独配置（SimpleCacheNameCaching）且运行时动态创建时使用，
         * 未配置时默认 900 秒
         */
        private Duration timeToLive;

        /**
         * 缓存 key 命名空间前缀，默认 {@code cache:<spring.application.name>:}
         */
        private String keyPrefix;

        /**
         * 是否允许缓存 null 值，未配置时默认允许
         */
        private Boolean cacheNullValues;
    }

    /**
     * Redis 缓存配置
     *
     * @author mujin
     * @date 2026-12-02
     */
    @Data
    public static class Redis {

        /**
         * 是否开启 Redis 缓存统计信息，未配置时默认关闭
         */
        private Boolean enableStatistics;

        /**
         * 默认过期时间，未配置时默认 3 分钟
         */
        private Duration timeToLive;

        /**
         * 缓存 key 命名空间前缀，默认 {@code cache:<spring.application.name>:}
         */
        private String keyPrefix;

        /**
         * 是否允许缓存 null 值，未配置时默认允许
         */
        private Boolean cacheNullValues;

        /**
         * 是否使用 key 前缀，未配置时默认使用
         */
        private Boolean useKeyPrefix;
    }
}
