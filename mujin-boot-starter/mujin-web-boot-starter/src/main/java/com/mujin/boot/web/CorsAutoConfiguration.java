package com.mujin.boot.web;


import com.mujin.boot.web.constants.ConfigurationKeyConstants;
import com.mujin.commons.web.configuration.CorsConfigProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;

/**
 * 跨域自动配置类：将 {@link CorsConfigProperties} 的配置装配为全局 {@link CorsFilter}
 *
 * @author mujin
 * @date 2026/12/12
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class CorsAutoConfiguration {

    /**
     * 跨域配置的类
     *
     * @return CorsConfigProperties
     * @date 2026/12/12
     */
    @Bean
    @ConditionalOnMissingBean
    @ConfigurationProperties(ConfigurationKeyConstants.MUJIN_COMMONS_CORS_CONFIG_KEY)
    public CorsConfigProperties createCorsConfigProperties() {
        return new CorsConfigProperties();
    }

    /**
     * 跨域过滤器：按 {@link CorsConfigProperties} 的配置注册全局跨域规则，
     * 仅在 {@code mujin.web.config.cors.enable-cors=true} 时生效，
     * 业务可注册同类型 FilterRegistrationBean 覆盖
     *
     * @param corsConfigProperties 跨域配置
     * @return FilterRegistrationBean&lt;CorsFilter&gt;
     * @date 2026/12/12
     */
    @Bean
    @ConditionalOnProperty(prefix = ConfigurationKeyConstants.MUJIN_COMMONS_CORS_CONFIG_KEY, name = "enable-cors", havingValue = "true")
    @ConditionalOnMissingBean(name = "corsFilterRegistration")
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration(CorsConfigProperties corsConfigProperties) {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        corsConfiguration.setAllowedOriginPatterns(Arrays.asList(corsConfigProperties.getAllowedOriginPatterns()));
        corsConfiguration.setAllowedHeaders(Arrays.asList(corsConfigProperties.getAllowedHeaders()));
        corsConfiguration.setAllowedMethods(Arrays.asList(corsConfigProperties.getAllowedMethods()));
        corsConfiguration.setMaxAge(corsConfigProperties.getMaxAge());
        corsConfiguration.setAllowCredentials(corsConfigProperties.isAllowCredentials());
        UrlBasedCorsConfigurationSource corsConfigurationSource = new UrlBasedCorsConfigurationSource();
        corsConfigurationSource.registerCorsConfiguration(corsConfigProperties.getMappingPathPattern(), corsConfiguration);
        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(corsConfigurationSource));
        registration.addUrlPatterns("/*");
        registration.setName("corsFilter");
        // 最高优先级执行，保证预检（OPTIONS）请求在安全校验链等下游过滤器之前完成跨域响应
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
