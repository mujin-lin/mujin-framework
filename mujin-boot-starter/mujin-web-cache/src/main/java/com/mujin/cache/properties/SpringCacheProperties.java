package com.mujin.cache.properties;

import com.mujin.cache.enums.CacheManagerEnum;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/**
 * spring.cache.* 旧命名空间兼容层
 * <p>
 * 仅作为 {@link MujinCacheProperties} 的合并数据源（兼容既有业务配置，
 * 无需迁移即生效），不参与任何条件判断与下游装配。全部字段可空：
 * null 表示业务未显式配置，合并时以新前缀显式配置优先。
 * <p>
 * 注意：装配开关不在此兼容范围内，{@code mujin.cache.enabled} 已废弃，
 * 必须迁移为 {@code mujin.web.config.cache.enabled}。
 *
 * @author mujin
 * @date 2026-12-02
 */
@Data
@ConfigurationProperties(prefix = "spring.cache")
public class SpringCacheProperties {

    /**
     * 缓存管理器类型（兼容原 spring.cache.type），建议迁移为 mujin.web.config.cache.type
     */
    private CacheManagerEnum type;

    /**
     * 预置缓存名列表（兼容原 spring.cache.cache-names），
     * 建议迁移为 mujin.web.config.cache.cache-names
     */
    private List<String> cacheNames;

    /**
     * 本地 Caffeine 配置（兼容原 spring.cache.caffeine.*），
     * 建议迁移为 mujin.web.config.cache.caffeine.*
     */
    private Caffeine caffeine;

    /**
     * Redis 缓存配置（兼容原 spring.cache.redis.*），
     * 建议迁移为 mujin.web.config.cache.redis.*
     */
    private Redis redis;

    /**
     * 本地 Caffeine 配置（兼容原 spring.cache.caffeine.*）
     *
     * @author mujin
     * @date 2026-12-02
     */
    @Data
    public static class Caffeine {

        /**
         * 默认过期时间，未配置时默认 900 秒
         */
        private Duration timeToLive;

        /**
         * 缓存 key 命名空间前缀
         */
        private String keyPrefix;

        /**
         * 是否允许缓存 null 值，未配置时默认允许
         */
        private Boolean cacheNullValues;
    }

    /**
     * Redis 缓存配置（兼容原 spring.cache.redis.*）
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
         * 缓存 key 命名空间前缀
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
