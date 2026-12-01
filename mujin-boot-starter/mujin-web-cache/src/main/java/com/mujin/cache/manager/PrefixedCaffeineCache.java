package com.mujin.cache.manager;

import cn.hutool.core.util.StrUtil;
import com.mujin.cache.properties.CaffeineCacheProperties;
import org.springframework.cache.caffeine.CaffeineCache;

import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * 带命名空间前缀的 Caffeine 本地缓存
 * <p>
 * 物理缓存 key 统一拼接为 {@code <keyPrefix><key>}，
 * 默认前缀为 {@code cache:${spring.application.name}:<cacheName>:}，
 * 与 Redis 侧 {@code RedisCacheConfiguration.computePrefixWith} 的命名空间行为对齐；
 * 对 Spring Cache 抽象而言缓存名仍是 {@code xxx}，
 * 业务侧 {@code @Cacheable(cacheNames = "xxx")} / {@code @CacheEvict(cacheNames = "xxx")}
 * 无需感知前缀即可自动命中并删除对应缓存空间。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
public class PrefixedCaffeineCache extends CaffeineCache {

    /**
     * key 前缀（以 {@code :} 结尾）
     */
    private final String keyPrefix;

    /**
     * 构造带前缀的缓存
     *
     * @param name            Spring 缓存名（不带前缀，如 xxx）
     * @param nativeCache     Caffeine 原生缓存
     * @param keyPrefix       key 前缀（以 {@code :} 结尾）
     * @param allowNullValues 是否允许缓存 null 值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public PrefixedCaffeineCache(String name, com.github.benmanes.caffeine.cache.Cache<Object, Object> nativeCache,
                                 String keyPrefix, boolean allowNullValues) {
        super(name, nativeCache, allowNullValues);
        this.keyPrefix = keyPrefix;
    }

    /**
     * 计算命名空间基础前缀：
     * 配置的 keyPrefix 优先（自动补 {@code :} 结尾），
     * 未配置时为 {@code cache:<applicationName>:}（无应用名时为 {@code cache:}）
     *
     * @param configuredKeyPrefix 配置的前缀（可为 null）
     * @param applicationName     应用名（可为空）
     * @return String 以 {@code :} 结尾的前缀
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public static String resolveBasePrefix(String configuredKeyPrefix, String applicationName) {
        if (StrUtil.isNotBlank(configuredKeyPrefix)) {
            return configuredKeyPrefix.endsWith(":") ? configuredKeyPrefix : configuredKeyPrefix + ":";
        }
        return StrUtil.isBlank(applicationName) ? "cache:" : "cache:" + applicationName + ":";
    }

    /**
     * 拼接命名空间后的物理 key
     *
     * @param key 业务 key
     * @return Object 物理 key
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private Object prefixedKey(Object key) {
        return this.keyPrefix + key;
    }

    /**
     * 按物理 key 查找缓存值
     *
     * @param key 业务 key
     * @return Object 缓存值，未命中返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    protected Object lookup(Object key) {
        return super.lookup(this.prefixedKey(key));
    }

    /**
     * 按物理 key 读取缓存，不存在时通过 valueLoader 加载
     *
     * @param key         业务 key
     * @param valueLoader 值加载器
     * @param <T>         值类型
     * @return T 缓存值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public <T> T get(Object key, Callable<T> valueLoader) {
        return super.get(this.prefixedKey(key), valueLoader);
    }

    /**
     * 按物理 key 读取缓存并按指定类型返回
     *
     * @param key  业务 key
     * @param type 期望类型
     * @param <T>  值类型
     * @return T 缓存值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public <T> T get(Object key, Class<T> type) {
        return super.get(this.prefixedKey(key), type);
    }

    /**
     * 按物理 key 写入缓存
     *
     * @param key   业务 key
     * @param value 缓存值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void put(Object key, Object value) {
        super.put(this.prefixedKey(key), value);
    }

    /**
     * 按物理 key 不存在时写入
     *
     * @param key   业务 key
     * @param value 缓存值
     * @return ValueWrapper 已存在的旧值包装
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public ValueWrapper putIfAbsent(Object key, Object value) {
        return super.putIfAbsent(this.prefixedKey(key), value);
    }

    /**
     * 按物理 key 删除缓存
     *
     * @param key 业务 key
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void evict(Object key) {
        super.evict(this.prefixedKey(key));
    }

    /**
     * 按物理 key 删除缓存，返回删除前是否存在
     *
     * @param key 业务 key
     * @return boolean 删除前是否存在
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public boolean evictIfPresent(Object key) {
        return super.evictIfPresent(this.prefixedKey(key));
    }

    /**
     * 判断配置对象是否允许缓存 null 值
     *
     * @param properties 配置属性，可为 null
     * @return boolean true 表示允许
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public static boolean resolveAllowNullValues(CaffeineCacheProperties properties) {
        return Objects.isNull(properties) || properties.isCacheNullValues();
    }
}
