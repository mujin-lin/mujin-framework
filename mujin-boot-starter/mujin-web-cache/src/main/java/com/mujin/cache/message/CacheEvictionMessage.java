package com.mujin.cache.message;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 两级缓存跨节点失效通知消息
 * <p>
 * 通过 Redis Pub/Sub 广播：某节点写入/删除缓存后，其他节点收到消息清除自己的 L1 本地缓存，
 * key 为空表示整个缓存名下的所有本地条目全部清除。消息体不携带缓存值，收到通知的节点
 * 下次读取时从 Redis L2 回源，避免一致性与序列化开销。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class CacheEvictionMessage {

    /**
     * Redis Pub/Sub 广播主题
     */
    public static final String TOPIC = "mujin:cache:evict";

    /**
     * 消息 JSON 序列化器（线程安全）
     */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * 缓存名
     */
    private String cacheName;

    /**
     * 缓存 key（字符串形式），为空表示清除该缓存名下全部本地条目
     */
    private String key;

    /**
     * 消息来源节点标识，用于日志排查
     */
    private String originId;

    /**
     * 序列化为 JSON 字符串，序列化失败时返回 null 并记录告警
     *
     * @return String JSON 消息体，失败返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public String toJson() {
        try {
            return OBJECT_MAPPER.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize cache eviction message, cacheName: {}", cacheName, e);
            return null;
        }
    }

    /**
     * 从 JSON 字符串反序列化，失败时返回 null 并记录告警
     *
     * @param json JSON 消息体
     * @return CacheEvictionMessage 消息对象，失败返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public static CacheEvictionMessage fromJson(String json) {
        try {
            return OBJECT_MAPPER.readValue(json, CacheEvictionMessage.class);
        } catch (JsonProcessingException e) {
            log.warn("Failed to deserialize cache eviction message, json: {}", json, e);
            return null;
        }
    }
}
