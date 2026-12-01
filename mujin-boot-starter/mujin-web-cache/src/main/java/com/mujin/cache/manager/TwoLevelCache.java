package com.mujin.cache.manager;

import com.mujin.cache.message.CacheEvictionMessage;
import com.mujin.cache.message.CacheEvictionPublisher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.lang.Nullable;

import java.util.Objects;
import java.util.concurrent.Callable;

/**
 * 两级缓存
 * <p>
 * L1 为本地 Caffeine 缓存（{@link CaffeineCache}），L2 为 Redis 缓存：
 * <ul>
 *     <li>读：L1 命中直接返回，未命中回源 L2 并回填 L1；</li>
 *     <li>写/删（业务数据变更，如 {@code @CachePut} / 业务显式写入）：L1 与 L2 双写双删，
 *     并通过 {@link CacheEvictionPublisher} 广播失效通知，其他节点收到后只清除自己的 L1
 *     （{@link #evictLocal(Object)}），下次读取从 L2 回源；</li>
 *     <li>未命中回填 / {@code putIfAbsent} 首次写入：写入的是刚加载的最新值，
 *     只双写不广播（避免无辜清除其他节点及本节点的 L1、放大消息量），跨节点一致性由 L2 TTL 兜底。</li>
 * </ul>
 * L2 允许为 null（Redis 缓存未就绪时退化为纯本地缓存）。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
public class TwoLevelCache implements Cache {

    private final String name;

    private final CaffeineCache l1Cache;

    @Nullable
    private final Cache l2Cache;

    @Nullable
    private final CacheEvictionPublisher publisher;

    private final String originId;

    /**
     * 构造两级缓存
     *
     * @param name      缓存名
     * @param l1Cache   L1 本地缓存
     * @param l2Cache   L2 Redis 缓存，可为 null（退化为纯本地缓存）
     * @param publisher 失效消息发布器，可为 null（不广播）
     * @param originId  本节点标识
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public TwoLevelCache(String name, CaffeineCache l1Cache, @Nullable Cache l2Cache,
                         @Nullable CacheEvictionPublisher publisher, String originId) {
        this.name = name;
        this.l1Cache = l1Cache;
        this.l2Cache = l2Cache;
        this.publisher = publisher;
        this.originId = originId;
    }

    /**
     * 缓存名
     *
     * @return String 缓存名
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public String getName() {
        return this.name;
    }

    /**
     * 原生缓存对象（返回 L2 Redis 原生缓存，L2 为空时返回 L1 的原生缓存）
     *
     * @return Object 原生缓存
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public Object getNativeCache() {
        return Objects.nonNull(this.l2Cache) ? this.l2Cache.getNativeCache() : this.l1Cache.getNativeCache();
    }

    /**
     * 读取缓存：L1 命中直接返回，未命中回源 L2 并回填 L1
     *
     * @param key 缓存 key
     * @return ValueWrapper 缓存值包装，未命中返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public ValueWrapper get(Object key) {
        ValueWrapper l1Wrapper = this.l1Cache.get(key);
        if (Objects.nonNull(l1Wrapper)) {
            return l1Wrapper;
        }
        if (Objects.isNull(this.l2Cache)) {
            return null;
        }
        ValueWrapper l2Wrapper = this.l2Cache.get(key);
        if (Objects.nonNull(l2Wrapper)) {
            this.l1Cache.put(key, l2Wrapper.get());
        }
        return l2Wrapper;
    }

    /**
     * 读取缓存（不存在时通过 valueLoader 加载并双写）：
     * 回填写入的是刚加载的最新值，不属于业务数据变更，
     * 只双写不广播失效通知，避免其他节点（及本节点）的无辜 L1 清除与消息放大
     *
     * @param key         缓存 key
     * @param valueLoader 值加载器
     * @param <T>         值类型
     * @return T 缓存值
     * @throws RuntimeException 加载器执行异常时包装抛出
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Callable<T> valueLoader) {
        ValueWrapper l1Wrapper = this.l1Cache.get(key);
        if (Objects.nonNull(l1Wrapper)) {
            return (T) l1Wrapper.get();
        }
        T value;
        if (Objects.nonNull(this.l2Cache)) {
            ValueWrapper l2Wrapper = this.l2Cache.get(key);
            if (Objects.nonNull(l2Wrapper)) {
                value = (T) l2Wrapper.get();
                this.l1Cache.put(key, value);
                return value;
            }
        }
        try {
            value = valueLoader.call();
        } catch (Exception e) {
            throw new ValueRetrievalException(key, valueLoader, e);
        }
        this.putQuietly(key, value);
        return value;
    }

    /**
     * 读取缓存并按指定类型返回（Spring 6.2 Cache 接口新增的抽象方法）：
     * L1 命中直接返回，未命中回源 L2 并回填 L1
     *
     * @param key  缓存 key
     * @param type 期望的值类型
     * @param <T>  值类型
     * @return T 缓存值，未命中返回 null
     * @throws IllegalStateException 实际值与期望类型不匹配时抛出
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    @Nullable
    @SuppressWarnings("unchecked")
    public <T> T get(Object key, Class<T> type) {
        ValueWrapper l1Wrapper = this.l1Cache.get(key);
        if (Objects.nonNull(l1Wrapper)) {
            return this.cast(l1Wrapper.get(), type);
        }
        if (Objects.isNull(this.l2Cache)) {
            return null;
        }
        ValueWrapper l2Wrapper = this.l2Cache.get(key);
        if (Objects.isNull(l2Wrapper)) {
            return null;
        }
        Object value = l2Wrapper.get();
        this.l1Cache.put(key, value);
        return this.cast(value, type);
    }

    /**
     * 类型检查并强转：值为 null 时返回 null，类型不匹配时抛出异常
     *
     * @param value 缓存值
     * @param type  期望类型
     * @param <T>   期望类型
     * @return T 强转后的值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Nullable
    @SuppressWarnings("unchecked")
    private <T> T cast(@Nullable Object value, Class<T> type) {
        if (Objects.isNull(value)) {
            return null;
        }
        if (!type.isInstance(value)) {
            throw new IllegalStateException("Cached value is not of the expected type [" + type.getName() + "]: " + value);
        }
        return (T) value;
    }

    /**
     * 双写缓存并广播失效通知（其他节点清除自己的 L1）：
     * 适用于业务数据变更（{@code @CachePut} / 业务显式写入），需要跨节点失效
     *
     * @param key   缓存 key
     * @param value 缓存值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void put(Object key, Object value) {
        if (Objects.nonNull(this.l2Cache)) {
            this.l2Cache.put(key, value);
        }
        this.l1Cache.put(key, value);
        this.publish(key);
    }

    /**
     * 静默双写（不广播失效通知）：仅用于缓存未命中回填 / putIfAbsent 首次写入，
     * 写入的是刚加载的最新值，不存在旧副本需要跨节点清除的问题，
     * 广播只会白白降低其他节点（及本节点）的 L1 命中率并放大消息量
     *
     * @param key   缓存 key
     * @param value 缓存值
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private void putQuietly(Object key, Object value) {
        if (Objects.nonNull(this.l2Cache)) {
            this.l2Cache.put(key, value);
        }
        this.l1Cache.put(key, value);
    }

    /**
     * 不存在时写入：L1 命中直接返回；否则检查 L2 并回填 L1；都未命中时双写。
     * 写入的是刚提供的最新值（防击穿首次写入语义），只双写不广播失效通知
     *
     * @param key   缓存 key
     * @param value 缓存值
     * @return ValueWrapper 已存在的旧值包装，写入成功返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public ValueWrapper putIfAbsent(Object key, Object value) {
        ValueWrapper exists = this.get(key);
        if (Objects.nonNull(exists)) {
            return exists;
        }
        this.putQuietly(key, value);
        return null;
    }

    /**
     * 双删并广播失效通知
     *
     * @param key 缓存 key
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void evict(Object key) {
        if (Objects.nonNull(this.l2Cache)) {
            this.l2Cache.evict(key);
        }
        this.l1Cache.evict(key);
        this.publish(key);
    }

    /**
     * 双删并广播失效通知，返回删除前是否存在
     *
     * @param key 缓存 key
     * @return boolean 删除前是否存在
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public boolean evictIfPresent(Object key) {
        boolean l1Present = this.l1Cache.evictIfPresent(key);
        boolean l2Present = Objects.nonNull(this.l2Cache) && this.l2Cache.evictIfPresent(key);
        if (l1Present || l2Present) {
            this.publish(key);
        }
        return l1Present || l2Present;
    }

    /**
     * 清空两级缓存并广播全量失效通知
     *
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void clear() {
        if (Objects.nonNull(this.l2Cache)) {
            this.l2Cache.clear();
        }
        this.l1Cache.clear();
        this.publish(null);
    }

    /**
     * 清空两级缓存并广播全量失效通知，返回清空前是否存在条目
     *
     * @return boolean 清空前是否存在条目
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public boolean invalidate() {
        boolean l1Present = this.l1Cache.invalidate();
        boolean l2Present = Objects.nonNull(this.l2Cache) && this.l2Cache.invalidate();
        if (l1Present || l2Present) {
            this.publish(null);
        }
        return l1Present || l2Present;
    }

    /**
     * 仅清除本节点 L1 的指定条目（跨节点失效通知的入口，由监听器调用）
     *
     * @param key 缓存 key，为空表示清除全部本地条目
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public void evictLocal(Object key) {
        if (Objects.isNull(key)) {
            this.l1Cache.clear();
            return;
        }
        this.l1Cache.evict(key);
    }

    /**
     * 发布失效通知（发布失败不影响本地操作，仅记录告警）
     *
     * @param key 缓存 key，为空表示全量失效
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private void publish(@Nullable Object key) {
        if (Objects.isNull(this.publisher)) {
            return;
        }
        this.publisher.publish(new CacheEvictionMessage(this.name,
                Objects.nonNull(key) ? String.valueOf(key) : null, this.originId));
    }
}
