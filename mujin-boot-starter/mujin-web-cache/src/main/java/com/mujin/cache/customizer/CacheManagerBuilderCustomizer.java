package com.mujin.cache.customizer;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.StrUtil;
import com.mujin.cache.caching.CacheNameProperties;
import com.mujin.cache.caching.SimpleCacheNameCaching;
import com.mujin.cache.serializer.CustomerJackson2JsonRedisSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 当前系统用户自定义缓存空间配置
 * <p>
 * 业务未配置 cachePrefix 时，默认命名空间为 {@code cache:${spring.application.name}:}，
 * 最终物理 key 形如 {@code cache:<appName>:<cacheName>:<key>}。
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
public class CacheManagerBuilderCustomizer implements RedisCacheManagerBuilderCustomizer {

    private final SimpleCacheNameCaching simpleCacheNameCaching;

    private final boolean allowRuntimeCreation;

    /**
     * 应用名（用于默认命名空间 cache:${spring.application.name}:）
     */
    @Value("${spring.application.name:}")
    private String applicationName;

    public CacheManagerBuilderCustomizer(SimpleCacheNameCaching simpleCacheNameCaching,
                                         boolean allowRuntimeCreation) {
        this.simpleCacheNameCaching = simpleCacheNameCaching;
        this.allowRuntimeCreation = allowRuntimeCreation;
    }

    @Override
    public void customize(RedisCacheManager.RedisCacheManagerBuilder builder) {
        if (CollectionUtil.isEmpty(this.simpleCacheNameCaching.cacheNames())) {
            return;
        }

        RedisCacheConfiguration config = builder.cacheDefaults();
        // 设置键值的序列化器（业务未配置时使用默认配置：key 字符串序列化、value JSON 序列化）
        RedisSerializer<String> keySerializer = this.simpleCacheNameCaching.keySerializer();
        if (Objects.nonNull(keySerializer)) {
            config = config.serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(keySerializer));
        }
        if (Objects.nonNull(this.simpleCacheNameCaching.valueSerializer())) {
            config = config.serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(this.simpleCacheNameCaching.valueSerializer()));
        }
        // 设置缓存前缀：业务未配置时默认 cache:${spring.application.name}:
        RedisCacheConfiguration preFixConfig = config.computePrefixWith(name -> this.resolveCachePrefix() + name + ":");

        // 获取缓存的配置
        Map<String, RedisCacheConfiguration> cachePropertiesMap = this.simpleCacheNameCaching.cacheNames().stream()
                .collect(
                        Collectors.toMap(
                                CacheNameProperties::getCacheName,
                                // 如果传入的过期时间为空，则使用默认的过期时间配置
                                item -> {
                                    RedisCacheConfiguration cacheConfig = Objects.isNull(item.getExpiry())
                                            ? preFixConfig : preFixConfig.entryTtl(item.getExpiry());
                                    // 声明了 value 类型时使用纯 JSON 序列化（无 @class 字段，与类全名无关）
                                    if (Objects.nonNull(item.getValueType())) {
                                        cacheConfig = cacheConfig.serializeValuesWith(RedisSerializationContext.SerializationPair
                                                .fromSerializer(new CustomerJackson2JsonRedisSerializer<>(item.getValueType())));
                                    }
                                    return cacheConfig;
                                },
                                (oldValue, newValue) -> newValue
                        )
                );
        // builder 设置数据
        builder.initialCacheNames(cachePropertiesMap.keySet());
        builder.withInitialCacheConfigurations(cachePropertiesMap);
        builder.allowCreateOnMissingCache(this.allowRuntimeCreation);
    }

    /**
     * 解析命名空间基础前缀：业务配置优先（自动补 {@code :} 结尾），
     * 默认 {@code cache:<applicationName>:}（无应用名时为 {@code cache:}）
     *
     * @return String 以 {@code :} 结尾的前缀
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private String resolveCachePrefix() {
        String configured = this.simpleCacheNameCaching.cachePrefix();
        if (StrUtil.isNotBlank(configured)) {
            return configured.endsWith(":") ? configured : configured + ":";
        }
        return StrUtil.isBlank(this.applicationName) ? "cache:" : "cache:" + this.applicationName + ":";
    }
}
