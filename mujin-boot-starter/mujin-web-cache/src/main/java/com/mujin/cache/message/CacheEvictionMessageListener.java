package com.mujin.cache.message;

import com.mujin.cache.manager.TwoLevelCacheManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * 两级缓存跨节点失效消息监听器
 * <p>
 * 收到失效通知后，找到本节点对应的两级缓存并只清除 L1 本地条目，
 * L2（Redis）不动，下次读取时从 L2 回源。
 * 本节点自己发布的消息通过 originId 过滤忽略（本地操作已完成，无需重复清除）。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
@RequiredArgsConstructor
public class CacheEvictionMessageListener implements MessageListener {

    private final ObjectProvider<TwoLevelCacheManager> managerProvider;

    /**
     * 处理失效通知消息
     *
     * @param message 消息体
     * @param pattern 订阅模式（通道订阅时为 null）
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void onMessage(Message message, byte[] pattern) {
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        CacheEvictionMessage evictionMessage = CacheEvictionMessage.fromJson(json);
        if (Objects.isNull(evictionMessage)) {
            return;
        }
        TwoLevelCacheManager manager = this.managerProvider.getIfAvailable();
        if (Objects.isNull(manager)) {
            return;
        }
        // 过滤本节点自己发布的消息：本节点写入/删除时已完成本地操作，
        // 再次清除刚写入的 L1 只会造成不必要的 miss 与回源
        if (Objects.equals(evictionMessage.getOriginId(), manager.getOriginId())) {
            log.debug("Ignored self-published eviction message, cacheName: {}, key: {}",
                    evictionMessage.getCacheName(), evictionMessage.getKey());
            return;
        }
        manager.evictLocal(evictionMessage.getCacheName(), evictionMessage.getKey());
        log.debug("Cross-node eviction message processed, cacheName: {}, key: {}, originId: {}",
                evictionMessage.getCacheName(), evictionMessage.getKey(), evictionMessage.getOriginId());
    }
}
