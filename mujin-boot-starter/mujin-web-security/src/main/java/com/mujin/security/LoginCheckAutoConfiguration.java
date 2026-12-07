package com.mujin.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.mujin.commons.lang.JsonUtil;
import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.security.constants.SecurityConfigurationConstants;
import com.mujin.security.validator.login.LoginCheckValidator;
import com.mujin.security.validator.login.LoginCheckValidatorConfigurer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 登录校验自动配置：默认装配 {@link LoginCheckValidatorConfigurer}（注册 {@link LoginCheckValidator}）
 * <p>
 * 与业务自定义 {@code SecurityValidatorConfigurer} 共存（{@code @ConditionalOnMissingBean} 兜底，
 * 业务可自定义同名 Bean 覆盖默认注册行为）；无任何 Configurer 时本配置类即为校验链的数据来源，
 * 因此不能依赖 Configurer 存在性条件。
 *
 * @author mujin
 * @date 2026-12-02
 */
@AutoConfiguration
@AutoConfigureBefore(ValidatorAutoConfiguration.class)
@ConditionalOnBooleanProperty(value = SecurityConfigurationConstants.ENABLE_SECURITY_VALIDATOR)
public class LoginCheckAutoConfiguration {

    /**
     * 默认登录校验注册器
     *
     * @param loginUserManagerProvider 登录用户管理器提供者（可选注入，实现在 cache 模块）
     * @param objectMapperProvider     统一响应序列化器（缺省时使用默认 ObjectMapper）
     * @return LoginCheckValidatorConfigurer
     * @date 2026-12-02
     */
    @Bean
    @ConditionalOnMissingBean(LoginCheckValidatorConfigurer.class)
    public LoginCheckValidatorConfigurer loginCheckValidatorConfigurer(
            ObjectProvider<LoginUserManager> loginUserManagerProvider,
            ObjectProvider<ObjectMapper> objectMapperProvider) {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable(JsonUtil::jsonMapper);
        return new LoginCheckValidatorConfigurer(new LoginCheckValidator(loginUserManagerProvider, objectMapper));
    }
}
