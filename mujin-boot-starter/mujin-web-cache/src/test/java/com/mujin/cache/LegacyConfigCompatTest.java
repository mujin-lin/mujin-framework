package com.mujin.cache;

import com.mujin.cache.enums.CacheManagerEnum;
import com.mujin.cache.properties.MujinCacheProperties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.cache.RedisCacheManager;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * spring.cache.* 旧命名空间兼容层测试：
 * 仅通过 spring.cache.* 配置（旧前缀）也能正确合并生效并装配 RedisCacheManager；
 * 旧开关 mujin.cache.enabled 不兼容（不装配）。
 *
 * @author mujin
 * @date 2026-12-02
 */
class LegacyConfigCompatTest {

    /**
     * 最小化启动配置：Mock 连接工厂（不真正连接 Redis）、关闭监听容器自动启动
     */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class LegacyApp {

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

    /**
     * 兼容场景：新前缀开关 + 仅 spring.cache.* 业务配置
     */
    @SpringBootTest(classes = LegacyConfigCompatTest.LegacyApp.class,
            properties = {
                    "mujin.web.config.cache.enabled=true",
                    "spring.cache.type=REDIS",
                    "spring.cache.caffeine.time-to-live=PT10M",
                    "spring.cache.redis.enable-statistics=true",
                    "spring.application.name=it-app"
            },
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class LegacyOnlyConfigTest {

        @Autowired
        private MujinCacheProperties cacheProperties;

        @Autowired
        private RedisCacheManager redisCacheManager;

        @Test
        void legacySpringCacheConfigShouldBeMerged() {
            assertEquals(CacheManagerEnum.REDIS, cacheProperties.getType(), "旧前缀 spring.cache.type 应合并生效");
            assertEquals(Duration.ofMinutes(10), cacheProperties.resolveCaffeineTimeToLive(),
                    "旧前缀 spring.cache.caffeine.time-to-live 应合并生效");
            assertTrue(cacheProperties.resolveRedisEnableStatistics(),
                    "旧前缀 spring.cache.redis.enable-statistics 应合并生效");
            assertTrue(cacheProperties.resolveCaffeineCacheNullValues(), "未配置字段应保留默认值（允许 null）");
        }

        @Test
        void legacyRedisTypeShouldTriggerRedisCacheManager() {
            // 旧前缀 spring.cache.type=REDIS 命中 OnLegacyRedisCacheType 条件
            assertTrue(redisCacheManager != null, "旧前缀 spring.cache.type=REDIS 应装配 RedisCacheManager");
        }
    }

    /**
     * 旧开关 mujin.cache.enabled 不兼容：不装配框架缓存体系
     */
    @SpringBootTest(classes = LegacyConfigCompatTest.LegacyApp.class,
            properties = {"mujin.cache.enabled=true", "spring.application.name=it-app"},
            webEnvironment = SpringBootTest.WebEnvironment.NONE)
    static class LegacyEnabledNotCompatibleTest {

        @Autowired
        private ObjectProvider<MujinCacheProperties> cachePropertiesProvider;

        @Test
        void legacyEnabledSwitchShouldNotTakeEffect() {
            assertNull(cachePropertiesProvider.getIfAvailable(),
                    "旧开关 mujin.cache.enabled 不兼容，不应注册缓存属性 Bean");
        }
    }
}
