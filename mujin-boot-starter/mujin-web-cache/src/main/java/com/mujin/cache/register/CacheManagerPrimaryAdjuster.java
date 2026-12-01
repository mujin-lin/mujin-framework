package com.mujin.cache.register;

import com.mujin.cache.enums.CacheManagerEnum;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;

import java.util.List;
import java.util.Map;

/**
 * 缓存管理器 primary 标记调整器
 * <p>
 * 根据 {@code @EnableCacheCustomizer(cacheType = ...)} 确定唯一的 primary 缓存管理器，
 * 使业务书写 {@code @Cacheable} / {@code @CacheEvict} 时无需指定 cacheManager：
 * <ul>
 *     <li>{@link CacheManagerEnum#TWO_LEVEL}：{@code twoLevelCacheManager} 为 primary；</li>
 *     <li>{@link CacheManagerEnum#MIX}：Redis 的 {@code cacheManager} 为 primary；</li>
 *     <li>其他类型：不做调整（维持 Redis 侧默认 primary 行为）。</li>
 * </ul>
 * 其余已知缓存管理器 bean 的 primary 标记将被清除，保证容器内只有一个 primary 缓存管理器。
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
public class CacheManagerPrimaryAdjuster implements BeanFactoryPostProcessor {

    /**
     * 各缓存类型对应的 primary 缓存管理器 bean 名
     */
    private static final Map<CacheManagerEnum, String> PRIMARY_MANAGER_NAMES = Map.of(
            CacheManagerEnum.TWO_LEVEL, "twoLevelCacheManager",
            CacheManagerEnum.MIX, "cacheManager"
    );

    /**
     * 已知缓存管理器 bean 名集合
     */
    private static final List<String> MANAGER_BEAN_NAMES = List.of(
            "simpleCacheManager", "cacheManager", "twoLevelCacheManager"
    );

    private final CacheManagerEnum cacheType;

    /**
     * 构造 primary 调整器
     *
     * @param cacheType 注解声明的缓存管理器类型
     * @author chenglin.wu
     * @date 2026-12-01
     */
    public CacheManagerPrimaryAdjuster(CacheManagerEnum cacheType) {
        this.cacheType = cacheType;
    }

    /**
     * 调整缓存管理器 bean 的 primary 标记
     *
     * @param beanFactory bean 工厂
     * @author chenglin.wu
     * @date 2026-12-01
     */
    @Override
    public void postProcessBeanFactory(@NonNull ConfigurableListableBeanFactory beanFactory) {
        String primaryName = PRIMARY_MANAGER_NAMES.get(this.cacheType);
        if (primaryName == null) {
            return;
        }
        for (String beanName : MANAGER_BEAN_NAMES) {
            if (!beanFactory.containsBeanDefinition(beanName)) {
                continue;
            }
            BeanDefinition beanDefinition = beanFactory.getBeanDefinition(beanName);
            boolean primary = beanName.equals(primaryName);
            if (primary != beanDefinition.isPrimary()) {
                beanDefinition.setPrimary(primary);
                log.info("Cache manager injection IOC primary marker adjustment: {} -> {}", beanName, primary);
            }
        }
    }
}
