package com.mujin.cache;

import com.mujin.cache.enums.CacheManagerEnum;
import com.mujin.cache.scan.CacheNamePropertiesScanner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.cache.caffeine.CaffeineCache;

import java.util.Set;

/**
 * 扫描器隔离调试（统一扫描器）
 *
 * @author mujin
 * @date 2026-12-01
 */
class ScannerDebugTest {

    @Test
    void scanDebug() {
        DefaultListableBeanFactory bf = new DefaultListableBeanFactory();
        CacheNamePropertiesScanner scanner = new CacheNamePropertiesScanner(bf, true,
                Set.of(CacheManagerEnum.TWO_LEVEL));
        Set<BeanDefinition> candidates = scanner.findCandidateComponents("com.mujin.cache.testscan");
        System.out.println("=== candidate count: " + candidates.size());
        for (BeanDefinition candidate : candidates) {
            System.out.println("=== beanClass: " + candidate.getBeanClassName()
                    + ", autowireMode: " + ((org.springframework.beans.factory.support.AbstractBeanDefinition) candidate).getAutowireMode());
            candidate.getConstructorArgumentValues().getIndexedArgumentValues()
                    .forEach((index, holder) -> {
                        Object value = holder.getValue();
                        if (value instanceof Set<?> set) {
                            System.out.println("=== arg " + index + " size: " + set.size());
                            set.forEach(item -> System.out.println("=== arg " + index + " item: "
                                    + (item instanceof CaffeineCache cc ? cc.getName() : item)));
                        } else {
                            System.out.println("=== arg " + index + ": " + value);
                        }
                    });
        }
    }
}
