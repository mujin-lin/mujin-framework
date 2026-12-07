package com.mujin.cache.register;

/**
 * 两级缓存启用标记
 * <p>
 * 当 {@code @EnableCacheCustomizer(cacheType = CacheManagerEnum.TWO_LEVEL)} 时由
 * {@link CacheCustomizerRegistry} 注册到容器，供 {@code CacheManagerAutoConfiguration}
 * 感知两级缓存已启用：即使 {@code mujin.web.config.cache.type} 未配置为 REDIS
 * （兼容旧前缀 {@code spring.cache.type}），
 * 也会创建 L2 使用的 RedisCacheManager（否则两级缓存将退化为纯本地缓存）。
 * 该类无任何行为，仅作为 Bean 存在性标记。
 *
 * @author mujin
 * @date 2026-12-01
 */
public final class TwoLevelCacheEnabledMarker {
}
