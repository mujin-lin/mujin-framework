package com.mujin.cache.caching;

/**
 * 简单的本地缓存配置基类
 * <p>
 * 原本承载的 valueSerializer/valueDeserializer 默认实现已随防御性拷贝能力一并移除，
 * 保留空基类是为了业务子类继承兼容。
 *
 * @author chenglin.wu
 * @date 2026-05-01
 */
public abstract class AbstractSimpleCaching implements SimpleCacheNameCaching {
}
