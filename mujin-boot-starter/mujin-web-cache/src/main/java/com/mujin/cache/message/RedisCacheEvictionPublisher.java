package com.mujin.cache.message;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 基于 Redis Pub/Sub 的缓存失效消息发布器
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
@RequiredArgsConstructor
public class RedisCacheEvictionPublisher implements CacheEvictionPublisher {

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 发布缓存失效通知（消息发送失败仅记录告警，不影响本地缓存操作）
     *
     * @param message 失效通知消息
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void publish(CacheEvictionMessage message) {
        String json = message.toJson();
        if (json == null) {
            return;
        }
        try {
            this.stringRedisTemplate.convertAndSend(CacheEvictionMessage.TOPIC, json);
        } catch (Exception e) {
            log.warn("Failed to publish cache eviction message, cacheName: {}, key: {}", message.getCacheName(), message.getKey(), e);
        }
    }
}
