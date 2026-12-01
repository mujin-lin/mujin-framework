package com.mujin.cache.scan;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.mujin.cache.caching.SimpleCacheNameCaching;
import com.mujin.cache.customizer.CacheManagerBuilderCustomizer;
import com.mujin.cache.enums.CacheManagerEnum;
import com.mujin.cache.manager.SimpleLocalCacheManager;
import com.mujin.cache.manager.TwoLevelCacheManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.GenericBeanDefinition;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.filter.TypeFilter;
import org.springframework.util.ClassUtils;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 统一的缓存名配置扫描器<br/>
 * 扫描 {@link SimpleCacheNameCaching} 接口的实现类（SIMPLE / REDIS / TWO_LEVEL 三种模式的
 * 缓存名 / 过期时间 / 序列化器配置已统一到该接口），按 {@code modes} 声明的模式一次性
 * 注册对应的 bean definition，保证各模式扫描行为一致：
 * <ul>
 *     <li>{@link CacheManagerEnum#SIMPLE}：注册 {@link SimpleLocalCacheManager}（预置 L1 缓存）；</li>
 *     <li>{@link CacheManagerEnum#REDIS}：注册 {@link CacheManagerBuilderCustomizer}（L2 按缓存名配置）；</li>
 *     <li>{@link CacheManagerEnum#TWO_LEVEL}：注册 {@link TwoLevelCacheManager}（L1）+ customizer（L2）。</li>
 * </ul>
 *
 * @author chenglin.wu
 * @date 2026-12-01
 */
@Slf4j
public class CacheNamePropertiesScanner extends AbstractCacheNamePropertiesScanner {

    /**
     * 缓存名未配置过期时间时使用的默认过期时间
     */
    private static final Duration DEFAULT_EXPIRE = Duration.ofSeconds(900L);

    /**
     * 需要注册产物的模式集合
     */
    private final Set<CacheManagerEnum> modes;

    /**
     * cache manager 自定义配置的实现类资源路径（作为 bean definition 的 source 便于诊断）
     */
    private final Resource customizerResource;

    public CacheNamePropertiesScanner(BeanDefinitionRegistry registry, boolean allowRuntimeCreation,
                                      Set<CacheManagerEnum> modes) {
        super(registry, allowRuntimeCreation);
        this.modes = Set.copyOf(modes);
        this.customizerResource = super.getPatternResolver().getResource(
                ResourcePatternResolver.CLASSPATH_ALL_URL_PREFIX
                        + "/com/mujin/cache/customizer/CacheManagerBuilderCustomizer.class");
        // 按 definition 类型生成 bean 名：manager 用固定名（primary 调整器依赖该命名），
        // customizer 用默认名 + RepeatBeanNameGenerator 去重
        super.setBeanNameGenerator(new RepeatBeanNameGenerator((definition, registry1) -> {
            String className = definition.getBeanClassName();
            if (TwoLevelCacheManager.class.getName().equals(className)) {
                return CacheManagerEnum.TWO_LEVEL.getManagerName();
            }
            if (SimpleLocalCacheManager.class.getName().equals(className)) {
                return CacheManagerEnum.SIMPLE.getManagerName();
            }
            return AnnotationBeanNameGenerator.INSTANCE.generateBeanName(definition, registry1);
        }));
    }

    @Override
    protected Set<TypeFilter> initIncludeFilter() {
        return Set.of(new CachingTypeFilter(SimpleCacheNameCaching.class));
    }

    @Override
    protected Set<TypeFilter> initExcludeFilter() {
        return Set.of(new CachingTypeFilter(SimpleCacheNameCaching.class, false));
    }

    @Override
    protected Set<BeanDefinition> doScanCandidateComponents(Resource[] resources) {
        // 单次扫描收集所有 SimpleCacheNameCaching 实例与按缓存名配置的 L1 缓存
        Set<SimpleCacheNameCaching> cachings = new LinkedHashSet<>();
        Set<CaffeineCache> l1Caches = new LinkedHashSet<>();
        for (Resource resource : resources) {
            String filename = resource.getFilename();
            if (filename != null && filename.contains(ClassUtils.CGLIB_CLASS_SEPARATOR)) {
                // Ignore CGLIB-generated classes in the classpath
                continue;
            }
            try {
                this.collectCachingConfig(resource, cachings, l1Caches);
            } catch (IOException | ClassNotFoundException | NoSuchMethodException | InvocationTargetException |
                     InstantiationException | IllegalAccessException e) {
                log.warn("create cache bean definition failure, resource: {}", resource, e);
            }
        }

        Set<BeanDefinition> definitions = new LinkedHashSet<>();
        // L2 按缓存名配置（REDIS / TWO_LEVEL 模式）
        if (this.modes.contains(CacheManagerEnum.REDIS) || this.modes.contains(CacheManagerEnum.TWO_LEVEL)) {
            cachings.forEach(caching -> definitions.add(this.createCustomizerDefinition(caching)));
        }
        // L1 预置缓存管理器
        if (this.modes.contains(CacheManagerEnum.SIMPLE)) {
            definitions.add(this.createSimpleManagerDefinition(l1Caches));
        }
        if (this.modes.contains(CacheManagerEnum.TWO_LEVEL)) {
            definitions.add(this.createTwoLevelManagerDefinition(l1Caches));
        }
        return definitions;
    }

    /**
     * 读取当前资源的 caching 配置：收集实例与按缓存名创建的 L1 本地缓存
     *
     * @param resource  扫描到的类class文件信息
     * @param cachings  caching 配置实例集合
     * @param l1Caches  按缓存名配置创建的 L1 本地缓存集合
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private void collectCachingConfig(Resource resource, Set<SimpleCacheNameCaching> cachings,
                                      Set<CaffeineCache> l1Caches) throws IOException, ClassNotFoundException,
            NoSuchMethodException, InvocationTargetException, InstantiationException, IllegalAccessException {
        MetadataReader metadataReader = super.getMetadataReaderFactory().getMetadataReader(resource);
        if (!super.isCandidateComponent(metadataReader)) {
            return;
        }
        Class<?> cachingClass = ClassUtils.forName(metadataReader.getClassMetadata().getClassName(),
                super.getClassLoader());
        Constructor<?> constructor = cachingClass.getConstructor();
        SimpleCacheNameCaching caching = (SimpleCacheNameCaching) constructor.newInstance();
        cachings.add(caching);
        caching.cacheNames().stream().filter(Objects::nonNull)
                .map(item -> new CaffeineCache(item.getCacheName(),
                        Caffeine.newBuilder()
                                .expireAfterWrite(Objects.requireNonNullElse(item.getExpiry(), DEFAULT_EXPIRE))
                                .<Object, Object>build()))
                .forEach(l1Caches::add);
    }

    /**
     * 构造 L2 按缓存名配置的 customizer bean definition
     *
     * @param caching caching 配置实例
     * @return BeanDefinition customizer 定义
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private BeanDefinition createCustomizerDefinition(SimpleCacheNameCaching caching) {
        GenericBeanDefinition beanDefinition = (GenericBeanDefinition) BeanDefinitionBuilder
                .genericBeanDefinition(CacheManagerBuilderCustomizer.class)
                .addConstructorArgValue(caching)
                .addConstructorArgValue(super.isAllowRuntimeCreation())
                .setScope(BeanDefinition.SCOPE_SINGLETON)
                .getBeanDefinition();
        beanDefinition.setSource(this.customizerResource);
        return beanDefinition;
    }

    /**
     * 构造本地缓存管理器 bean definition（bean 名 simpleCacheManager）
     * <p>
     * 可选依赖（CaffeineCacheProperties）通过 ObjectProvider 构造参数由容器按类型解析，
     * 无需显式注册（注入不依赖 autowireMode）。
     *
     * @param l1Caches 按缓存名配置创建的 L1 本地缓存
     * @return BeanDefinition manager 定义
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private BeanDefinition createSimpleManagerDefinition(Set<CaffeineCache> l1Caches) {
        return BeanDefinitionBuilder.genericBeanDefinition(SimpleLocalCacheManager.class)
                .addConstructorArgValue(l1Caches)
                .addConstructorArgValue(super.isAllowRuntimeCreation())
                .setScope(BeanDefinition.SCOPE_SINGLETON)
                .getBeanDefinition();
    }

    /**
     * 构造两级缓存管理器 bean definition（bean 名 twoLevelCacheManager）
     * <p>
     * 可选依赖（RedisCacheManager / CacheEvictionPublisher / CaffeineCacheProperties）
     * 通过 ObjectProvider 构造参数由容器按类型解析，无需显式注册（注入不依赖 autowireMode）。
     *
     * @param l1Caches 按缓存名配置创建的 L1 本地缓存
     * @return BeanDefinition manager 定义
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private BeanDefinition createTwoLevelManagerDefinition(Set<CaffeineCache> l1Caches) {
        return BeanDefinitionBuilder.genericBeanDefinition(TwoLevelCacheManager.class)
                .addConstructorArgValue(l1Caches)
                .addConstructorArgValue(super.isAllowRuntimeCreation())
                .setScope(BeanDefinition.SCOPE_SINGLETON)
                .getBeanDefinition();
    }
}
