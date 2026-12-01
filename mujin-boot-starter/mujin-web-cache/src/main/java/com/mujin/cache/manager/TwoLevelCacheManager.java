package com.mujin.cache.manager;

import cn.hutool.core.util.StrUtil;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.mujin.cache.message.CacheEvictionMessageListener;
import com.mujin.cache.message.CacheEvictionPublisher;
import com.mujin.cache.properties.CaffeineCacheProperties;
import lombok.NonNull;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.AbstractCacheManager;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.cache.RedisCacheManager;

import java.time.Duration;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 两级缓存的cacheManager
 * <p>
 * L1 为预置的 {@link CaffeineCache}（按缓存名配置的过期时间），L2 为 Redis 缓存
 * （{@link RedisCacheManager#getCache} 获取，未配置的缓存名依赖其 allowCreateOnMissingCache 配置）。
 * L2 未就绪时退化为纯本地缓存。写/删操作通过 {@link CacheEvictionPublisher} 广播跨节点失效通知，
 * 由 {@link CacheEvictionMessageListener} 订阅并清除各节点 L1。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
public class TwoLevelCacheManager extends AbstractCacheManager implements EnvironmentAware {

    /**
     * 运行时动态创建缓存时使用的默认过期时间（未配置 spring.cache.caffeine.time-to-live 时使用）
     */
    private static final Duration DEFAULT_EXPIRE = Duration.ofSeconds(900L);

    /**
     * 本节点标识，随失效消息发布，便于排查与自身消息过滤
     */
    private final String nodeId = UUID.randomUUID().toString();

    /**
     * 获取本节点标识
     *
     * @return String 节点标识
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public String getOriginId() {
        return this.nodeId;
    }

    /**
     * 预置的 L1 本地缓存
     */
    private final Set<CaffeineCache> l1Caches;

    /**
     * 是否允许在运行时创建未预置的缓存
     */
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
     * L2 Redis 缓存管理器（由容器按类型注入，缺失时退化为纯本地缓存）
     */
    private final RedisCacheManager redisCacheManager;

    /**
     * 失效消息发布器（由容器按类型注入，缺失时不广播）
     */
    private final CacheEvictionPublisher cacheEvictionPublisher;


    /**
     * 构造两级缓存管理器
     * <p>
     * 可选依赖通过 {@link ObjectProvider} 由容器按类型解析（容器无对应 Bean 时为 null）：
     * 单一带参构造器由 Spring 自动推断并按类型解析未显式提供的参数，
     * 不依赖 bean 定义的 autowireMode（ClassPathBeanDefinitionScanner 注册时 applyDefaults 会将其重置）。
     *
     * @param l1Caches                        预置的 L1 本地缓存
     * @param allowRuntimeCacheCreation       是否允许运行时创建未预置的缓存
     * @param redisCacheManagerProvider       L2 Redis 缓存管理器提供者
     * @param cacheEvictionPublisherProvider  失效消息发布器提供者
     * @param caffeineCachePropertiesProvider Caffeine 配置提供者
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public TwoLevelCacheManager(Set<CaffeineCache> l1Caches, boolean allowRuntimeCacheCreation,
                                ObjectProvider<RedisCacheManager> redisCacheManagerProvider,
                                ObjectProvider<CacheEvictionPublisher> cacheEvictionPublisherProvider,
                                ObjectProvider<CaffeineCacheProperties> caffeineCachePropertiesProvider) {
        this.l1Caches = l1Caches;
        this.allowRuntimeCacheCreation = allowRuntimeCacheCreation;
        this.redisCacheManager = redisCacheManagerProvider.getIfAvailable();
        this.cacheEvictionPublisher = cacheEvictionPublisherProvider.getIfAvailable();
        this.caffeineCacheProperties = caffeineCachePropertiesProvider.getIfAvailable();
    }

    @Override
    public void setEnvironment(@NonNull Environment environment) {
        this.environment = environment;
    }

    /**
     * 加载预置的两级缓存
     *
     * @return Collection&lt;? extends Cache&gt; 缓存集合
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    @NonNull
    protected Collection<? extends Cache> loadCaches() {
        return this.l1Caches.stream()
                .map(this::wrapWithPrefix)
                .map(this::createTwoLevelCache)
                .collect(Collectors.toSet());
    }

    /**
     * 未预置缓存名的处理：允许时运行时创建两级缓存，否则交给父类
     *
     * @param name 缓存名
     * @return Cache 缓存
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    protected Cache getMissingCache(@NonNull String name) {
        if (StrUtil.isBlank(name)) {
            throw new IllegalArgumentException("Cache name must not be null or empty");
        }
        if (!this.allowRuntimeCacheCreation) {
            return super.getMissingCache(name);
        }
        Duration expire = Objects.requireNonNullElse(
                Objects.isNull(this.caffeineCacheProperties) ? null : this.caffeineCacheProperties.getTimeToLive(),
                DEFAULT_EXPIRE);
        CaffeineCache l1 = new PrefixedCaffeineCache(name,
                Caffeine.newBuilder().expireAfterWrite(expire).<Object, Object>build(),
                this.resolveKeyPrefix(),
                PrefixedCaffeineCache.resolveAllowNullValues(this.caffeineCacheProperties));
        return this.createTwoLevelCache(l1);
    }

    /**
     * 清除本节点指定缓存的 L1 本地条目（跨节点失效通知的入口，由监听器调用）
     *
     * @param cacheName 缓存名
     * @param key       缓存 key（字符串形式），为空表示清除全部本地条目
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public void evictLocal(String cacheName, String key) {
        Cache cache = this.getCache(cacheName);
        if (cache instanceof TwoLevelCache twoLevelCache) {
            twoLevelCache.evictLocal(key);
        }
    }

    /**
     * 组合两级缓存
     *
     * @param l1Cache L1 本地缓存
     * @return Cache 两级缓存
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private Cache createTwoLevelCache(CaffeineCache l1Cache) {
        Cache l2Cache = null;
        if (Objects.nonNull(this.redisCacheManager)) {
            l2Cache = this.redisCacheManager.getCache(l1Cache.getName());
            if (Objects.isNull(l2Cache)) {
                log.warn("Cache not found in Redis cache manager: {}, falling back to local-only cache", l1Cache.getName());
            }
        } else {
            log.warn("RedisCacheManager not injected, cache: {} falls back to pure local cache!", l1Cache.getName());
        }
        return new TwoLevelCache(l1Cache.getName(), l1Cache, l2Cache, this.cacheEvictionPublisher, this.nodeId);
    }

    /**
     * 为预置 L1 缓存包装命名空间前缀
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
