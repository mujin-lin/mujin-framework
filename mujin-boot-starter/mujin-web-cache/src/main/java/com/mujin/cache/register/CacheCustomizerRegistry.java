package com.mujin.cache.register;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import com.mujin.cache.annotations.EnableCacheCustomizer;
import com.mujin.cache.enums.CacheManagerEnum;
import com.mujin.cache.scan.CacheNamePropertiesScanner;
import lombok.NonNull;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.GenericBeanDefinition;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.ClassUtils;

import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 注册
 *
 * @author mujin
 * @date 2026-05-01
 */
public class CacheCustomizerRegistry implements ImportBeanDefinitionRegistrar, EnvironmentAware {

    private Environment environment;

    private String[] basePackages;

    @Override
    public void setEnvironment(@NonNull Environment environment) {
        this.environment = environment;
    }

    @Override
    public void registerBeanDefinitions(@NonNull AnnotationMetadata annotationMetadata, @NonNull BeanDefinitionRegistry registry) {
        if (ObjectUtil.isNull(annotationMetadata)) {
            return;
        }
        Map<String, Object> annotationAttributes = annotationMetadata.getAnnotationAttributes(EnableCacheCustomizer.class.getName());

        if (CollectionUtil.isEmpty(annotationAttributes)) {
            return;
        }

        // 缓存管理器类型：新前缀 mujin.web.config.cache.type 优先，旧 spring.cache.type 兼容兜底，默认 SIMPLE
        CacheManagerEnum cacheType = this.environment.getProperty("mujin.web.config.cache.type", CacheManagerEnum.class,
                this.environment.getProperty("spring.cache.type", CacheManagerEnum.class, CacheManagerEnum.SIMPLE));

        boolean allowRuntimeCreation = (boolean) annotationAttributes.get("allowRuntimeCreation");
        CacheManagerEnum annotationCacheType = (CacheManagerEnum) annotationAttributes.get("cacheType");


        // 按模式确定统一扫描器需要注册的产物：
        // REDIS：L2 customizer；SIMPLE：SimpleLocalCacheManager；TWO_LEVEL：TwoLevelCacheManager + L2 customizer
        Set<CacheManagerEnum> modes = EnumSet.noneOf(CacheManagerEnum.class);
        boolean twoLevelEnabled = CacheManagerEnum.TWO_LEVEL.equals(annotationCacheType);
        if (CacheManagerEnum.REDIS.equals(cacheType) || twoLevelEnabled) {
            modes.add(CacheManagerEnum.REDIS);
        }
        if (!twoLevelEnabled && (CacheManagerEnum.SIMPLE.equals(cacheType) || CacheManagerEnum.SIMPLE.equals(annotationCacheType) || CacheManagerEnum.MIX.equals(annotationCacheType))) {
            modes.add(CacheManagerEnum.SIMPLE);
        }
        if (twoLevelEnabled) {
            modes.add(CacheManagerEnum.TWO_LEVEL);
            // 注册启用标记：使 CacheManagerAutoConfiguration 在 cache type 非 REDIS 时也创建 L2 RedisCacheManager
            GenericBeanDefinition enabledMarker = (GenericBeanDefinition) BeanDefinitionBuilder
                    .genericBeanDefinition(TwoLevelCacheEnabledMarker.class)
                    .setRole(BeanDefinition.ROLE_INFRASTRUCTURE)
                    .getBeanDefinition();
            registry.registerBeanDefinition("twoLevelCacheEnabledMarker", enabledMarker);
        }
        // 单次扫描注册所有所需产物（缓存名配置已统一为 SimpleCacheNameCaching，不再区分三个扫描器）
        if (!modes.isEmpty()) {
            CacheNamePropertiesScanner scanner = new CacheNamePropertiesScanner(registry, allowRuntimeCreation, modes);
            scanner.scan(this.getBasePackages(annotationMetadata.getClassName(), annotationAttributes));
        }
        // 注册 primary 标记调整器：TWO_LEVEL -> twoLevelCacheManager，MIX -> cacheManager
        // 使业务书写 @Cacheable / @CacheEvict 时无需指定 cacheManager
        GenericBeanDefinition primaryAdjuster = (GenericBeanDefinition) BeanDefinitionBuilder
                .genericBeanDefinition(CacheManagerPrimaryAdjuster.class)
                .addConstructorArgValue(annotationCacheType)
                .setRole(BeanDefinition.ROLE_INFRASTRUCTURE)
                .getBeanDefinition();
        registry.registerBeanDefinition("cacheManagerPrimaryAdjuster", primaryAdjuster);
    }

    /**
     * 获取扫描的基础路径
     *
     * @param annotationAttributes 当前注解信息
     * @return String
     * @date 2026-05-01
     */
    private String[] getBasePackages(String annotationClassName, Map<String, Object> annotationAttributes) {
        if (ArrayUtil.isEmpty(this.basePackages)) {
            this.basePackages = (String[]) annotationAttributes.get("basePackages");
            if (ArrayUtil.isEmpty(this.basePackages) || StrUtil.isBlank(this.basePackages[0])) {
                String packageName = ClassUtils.getPackageName(annotationClassName);
                this.basePackages = new String[]{packageName};
            }
        }
        return this.basePackages;
    }
}
