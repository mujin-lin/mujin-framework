package com.mujin.cache.manager;

import cn.hutool.core.util.StrUtil;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mujin.cache.properties.CaffeineCacheProperties;
import lombok.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.AbstractCacheManager;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;

import java.time.Duration;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;

/**
 * 本地缓存的cacheManager
 * <p>
 * 缓存实现直接使用 Spring 官方 {@link CaffeineCache} 体系（底层 Caffeine，按写入时间过期），
 * 通过 {@link PrefixedCaffeineCache} 将物理 key 统一映射到
 * {@code cache:${spring.application.name}:<cacheName>:} 命名空间，
 * 与 Redis 侧缓存空间格式一致；业务侧使用
 * {@code @Cacheable(cacheNames = "xxx")} / {@code @CacheEvict(cacheNames = "xxx")}
 * 注解即可自动读写并删除对应缓存空间。
 * <p>
 * 默认过期时间可通过 {@code spring.cache.caffeine.time-to-live} 配置（未配置默认 900 秒）。
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
public class SimpleLocalCacheManager extends AbstractCacheManager implements EnvironmentAware {

    /**
     * 运行时动态创建缓存时的默认过期时间（未配置 spring.cache.caffeine.time-to-live 时使用）
     */
    private static final Duration DEFAULT_EXPIRE = Duration.ofSeconds(900L);

    private final Set<CaffeineCache> caches;

    private final boolean allowRuntimeCacheCreation;

    /**
     * Spring 环境信息（用于读取 spring.application.name 计算命名空间）
     */
    private Environment environment;

    /**
     * Caffeine 本地缓存配置（由容器按类型注入，缺失时使用默认值）
     */
    private final CaffeineCacheProperties caffeineCacheProperties;


    /**
     * 构造本地缓存管理器
     * <p>
     * 可选依赖通过 {@link ObjectProvider} 由容器按类型解析（容器无对应 Bean 时为 null），
     * 不依赖 bean 定义的 autowireMode（ClassPathBeanDefinitionScanner 注册时 applyDefaults 会将其重置）。
     *
     * @param caches                         预置的本地缓存
     * @param allowRuntimeCacheCreation      是否允许运行时创建未预置的缓存
     * @param caffeineCachePropertiesProvider Caffeine 配置提供者
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public SimpleLocalCacheManager(Set<CaffeineCache> caches, boolean allowRuntimeCacheCreation,
                                   ObjectProvider<CaffeineCacheProperties> caffeineCachePropertiesProvider) {
        this.caches = caches;
        this.allowRuntimeCacheCreation = allowRuntimeCacheCreation;
        this.caffeineCacheProperties = caffeineCachePropertiesProvider.getIfAvailable();
    }

    @Override
    public void setEnvironment(@NonNull Environment environment) {
        this.environment = environment;
    }

    @Override
    @NonNull
    protected Collection<? extends Cache> loadCaches() {
        return this.caches.stream().map(this::wrapWithPrefix).collect(java.util.stream.Collectors.toSet());
    }

    @Override
    protected Cache getMissingCache(@NonNull String name) {
        if (StrUtil.isBlank(name)) {
            throw new IllegalArgumentException("Cache name must not be null or empty");
        }
        return this.allowRuntimeCacheCreation ? this.runtimeCreateCache(name) : super.getMissingCache(name);
    }

    /**
     * 为预置缓存包装命名空间前缀
     *
     * @param cache 预置缓存（按缓存名单独配置了过期时间）
     * @return CaffeineCache 带前缀的缓存
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private CaffeineCache wrapWithPrefix(CaffeineCache cache) {
        return new PrefixedCaffeineCache(cache.getName(), cache.getNativeCache(),
                this.resolveKeyPrefix(), PrefixedCaffeineCache.resolveAllowNullValues(this.caffeineCacheProperties));
    }

    /**
     * 运行时创建缓存（默认过期时间：spring.cache.caffeine.time-to-live，未配置 900 秒）
     *
     * @param name 缓存名
     * @return Cache
     * @author chenglin.wu
     * @date 2026-05-01
     */
    private Cache runtimeCreateCache(String name) {
        Duration expire = Objects.requireNonNullElse(
                Objects.isNull(this.caffeineCacheProperties) ? null : this.caffeineCacheProperties.getTimeToLive(),
                DEFAULT_EXPIRE);
        return new PrefixedCaffeineCache(name,
                Caffeine.newBuilder().expireAfterWrite(expire).<Object, Object>build(),
                this.resolveKeyPrefix(), PrefixedCaffeineCache.resolveAllowNullValues(this.caffeineCacheProperties));
    }

    /**
     * 解析命名空间基础前缀（配置优先，默认 cache:${spring.application.name}:）
     *
     * @return String 以 {@code :} 结尾的前缀
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private String resolveKeyPrefix() {
        String configured = Objects.isNull(this.caffeineCacheProperties) ? null : this.caffeineCacheProperties.getKeyPrefix();
        String applicationName = Objects.isNull(this.environment) ? "" : this.environment.getProperty("spring.application.name", "");
        return PrefixedCaffeineCache.resolveBasePrefix(configured, applicationName);
    }
}
