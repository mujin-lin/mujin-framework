package com.mujin.boot.web;


import com.mujin.boot.web.constants.ConfigurationKeyConstants;
import com.mujin.commons.web.configuration.CommonsProperties;
import com.mujin.commons.web.configuration.CorsConfigProperties;
import com.mujin.commons.web.configuration.RequestInfoPrintProperties;
import com.mujin.commons.web.filter.RequestInfoPrintFilter;
import com.mujin.commons.web.holder.LoginUserContextHolder;
import com.mujin.commons.web.manager.LoginUserManager;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

import java.util.Objects;

/**
 * 自动配置类
 *
 * @author mujin
 * @date 2025/11/23
 */
@AutoConfiguration
public class MujinWebAutoConfiguration {
    /**
     * 使用加密解密的 manager 配置指定
     *
     * @return CommonsProperties
     * @date 2025/11/23
     */
    @Bean
    @ConditionalOnMissingBean
    @ConfigurationProperties(ConfigurationKeyConstants.MUJIN_COMMONS_MANAGER_CONFIG_KEY)
    public CommonsProperties createCommonsProperties() {
        return new CommonsProperties();
    }

    /**
     * 跨域配置的类
     *
     * @return CommonsProperties
     * @date 2025/11/23
     */
    @Bean
    @ConditionalOnMissingBean
    @ConfigurationProperties(ConfigurationKeyConstants.MUJIN_COMMONS_CORS_CONFIG_KEY)
    public CorsConfigProperties createCorsConfigProperties() {
        return new CorsConfigProperties();
    }

    /**
     * 请求日志打印配置
     *
     * @return CommonsProperties
     * @date 2025/11/23
     */
    @Bean
    @ConditionalOnMissingBean
    @ConfigurationProperties(ConfigurationKeyConstants.MUJIN_COMMONS_REQUEST_LOG_CONFIG_KEY)
    public RequestInfoPrintProperties createRequestInfoPrintConfig() {
        return new RequestInfoPrintProperties();
    }

    /**
     * 请求信息打印过滤器：按 {@link RequestInfoPrintProperties} 既有配置开关打印
     * URI/IP/OS/来源/浏览器/参数/body
     * <p>
     * 始终注册（开关全关时过滤器一次布尔判断即跳过，开销可忽略），
     * 业务可注册同类型 FilterRegistrationBean 覆盖。
     *
     * @param requestInfoPrintProperties 请求信息打印配置
     * @return FilterRegistrationBean&lt;RequestInfoPrintFilter&gt;
     * @date 2026-12-02
     */
    @Bean
    @ConditionalOnMissingBean(name = "requestInfoPrintFilterRegistration")
    public FilterRegistrationBean<RequestInfoPrintFilter> requestInfoPrintFilterRegistration(
            RequestInfoPrintProperties requestInfoPrintProperties) {
        FilterRegistrationBean<RequestInfoPrintFilter> registration =
                new FilterRegistrationBean<>(new RequestInfoPrintFilter(requestInfoPrintProperties));
        registration.addUrlPatterns("/*");
        registration.setName("requestInfoPrintFilter");
        // 最先执行，保证 body 打印的包装发生在下游（security 校验链等）读取之前
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * 登录用户上下文初始化器：容器中存在 {@link LoginUserManager} 实现（如 cache 模块的
     * {@code RedisLoginUserManager}）时注册到 {@link LoginUserContextHolder}，
     * 使业务代码无需 security 模块即可通过请求级缓存获取当前登录用户
     *
     * @param loginUserManagerProvider 登录用户管理器提供者（可选注入）
     * @return SmartInitializingSingleton 所有单例初始化完成后执行注册，保证 manager bean 已就绪
     * @date 2026-12-02
     */
    @Bean
    public SmartInitializingSingleton loginUserContextHolderInitializer(ObjectProvider<LoginUserManager> loginUserManagerProvider) {
        return () -> {
            LoginUserManager loginUserManager = loginUserManagerProvider.getIfAvailable();
            if (Objects.nonNull(loginUserManager)) {
                LoginUserContextHolder.register(loginUserManager);
            }
        };
    }
}
