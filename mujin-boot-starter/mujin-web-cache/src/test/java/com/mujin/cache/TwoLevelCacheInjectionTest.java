package com.mujin.cache;

import com.mujin.cache.annotations.EnableCacheCustomizer;
import com.mujin.cache.enums.CacheManagerEnum;
import com.mujin.cache.manager.TwoLevelCacheManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.cache.RedisCacheManager;

import java.lang.reflect.Field;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TWO_LEVEL 模式集成测试：验证 RedisCacheManager（L2）注入与缓存名预置扫描
 *
 * @author mujin
 * @date 2026-12-01
 */
@SpringBootTest(classes = TwoLevelCacheInjectionTest.TestApp.class,
        properties = {"mujin.web.config.cache.enabled=true", "spring.application.name=it-app",
                "logging.level.org.springframework.boot.autoconfigure=DEBUG"},
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TwoLevelCacheInjectionTest {

    /**
     * 最小化启动配置：Mock 连接工厂（不真正连接 Redis）、关闭监听容器自动启动
     */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EnableCacheCustomizer(cacheType = CacheManagerEnum.TWO_LEVEL, basePackages = "com.mujin.cache.testscan")
    static class TestApp {

        /**
         * 与业务环境一致的 Lettuce 连接工厂（重写 start/isAutoStartup 避免真实连接 Redis）
         */
        @Bean
        public LettuceConnectionFactory redisConnectionFactory() {
            LettuceConnectionFactory factory = new LettuceConnectionFactory() {
                @Override
                public boolean isAutoStartup() {
                    return false;
                }

                @Override
                public void start() {
                    // 测试环境不启动，避免真实连接 Redis
                }
            };
            factory.setHostName("server.charily.top");
            factory.setPort(6692);
            factory.setPassword("mujin234,.?");
            return factory;
        }

        /**
         * 覆盖框架的监听容器定义：不自动启动、不真正连接 Redis
         */
        @Bean
        public RedisMessageListenerContainer cacheEvictionListenerContainer(RedisConnectionFactory factory) {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer() {
                @Override
                public boolean isAutoStartup() {
                    return false;
                }

                @Override
                public void start() {
                    // 测试环境不启动监听，避免真实连接 Redis
                }
            };
            container.setConnectionFactory(factory);
            return container;
        }
    }

    @Autowired
    private TwoLevelCacheManager twoLevelCacheManager;

    @Autowired
    private RedisCacheManager redisCacheManager;

    @Test
    void redisCacheManagerShouldBeInjectedIntoTwoLevelManager() throws Exception {
        Field field = TwoLevelCacheManager.class.getDeclaredField("redisCacheManager");
        field.setAccessible(true);
        assertSame(redisCacheManager, field.get(twoLevelCacheManager),
                "L2 RedisCacheManager must be injected into TwoLevelCacheManager");
    }

    @Test
    @SuppressWarnings("unchecked")
    void declaredCacheNameShouldBePreloadedAsL1() throws Exception {
        org.springframework.beans.factory.config.ConfigurableListableBeanFactory bf =
                (org.springframework.beans.factory.config.ConfigurableListableBeanFactory)
                        applicationContext.getAutowireCapableBeanFactory();
        org.springframework.beans.factory.config.BeanDefinition def = bf.getBeanDefinition("twoLevelCacheManager");
        System.out.println("=== definition class: " + def.getBeanClassName()
                + ", autowireMode: " + ((org.springframework.beans.factory.support.AbstractBeanDefinition) def).getAutowireMode());
        def.getConstructorArgumentValues().getIndexedArgumentValues().forEach((index, holder) -> {
            Object value = holder.getValue();
            if (value instanceof Set<?> set) {
                System.out.println("=== def arg " + index + " size: " + set.size());
                set.forEach(item -> System.out.println("=== def arg " + index + " item: "
                        + (item instanceof org.springframework.cache.caffeine.CaffeineCache cc ? cc.getName() : item)));
            } else {
                System.out.println("=== def arg " + index + ": " + value);
            }
        });
        System.out.println("=== instance twoLevelCacheManager class: " + twoLevelCacheManager.getClass().getName());
        System.out.println("=== instance is same as bean: "
                + (twoLevelCacheManager == bf.getSingleton("twoLevelCacheManager")));
        Field field = TwoLevelCacheManager.class.getDeclaredField("l1Caches");
        field.setAccessible(true);
        Set<Object> l1Caches = (Set<Object>) field.get(twoLevelCacheManager);
        System.out.println("=== instance l1Caches size: " + l1Caches.size());
        assertTrue(l1Caches.stream().anyMatch(c -> "testCache".equals(((org.springframework.cache.caffeine.CaffeineCache) c).getName())),
                "scanned cache name testCache must be preloaded as an L1 cache");
    }

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;
}
