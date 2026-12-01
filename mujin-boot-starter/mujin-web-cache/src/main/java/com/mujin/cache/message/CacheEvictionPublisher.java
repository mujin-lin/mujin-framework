package com.mujin.cache.message;

/**
 * 两级缓存跨节点失效消息发布器
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
public interface CacheEvictionPublisher {

    /**
     * 发布缓存失效通知，其他节点收到后清除自己的 L1 本地缓存
     *
     * @param message 失效通知消息
     * @author chenglin.wu
     * @date 2026-12-01
     */
    void publish(CacheEvictionMessage message);
}
