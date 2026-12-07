package com.mujin.security.validator.login;

import com.mujin.security.validator.SecurityValidatorConfigurer;
import com.mujin.security.validator.SecurityValidatorRegistry;
import lombok.RequiredArgsConstructor;

/**
 * 登录校验器默认注册器：将 {@link LoginCheckValidator} 注册进安全校验链
 * <p>
 * 由 {@code LoginCheckAutoConfiguration} 默认装配；业务自定义
 * {@link SecurityValidatorConfigurer} 时不覆盖，业务可自行决定是否再注册。
 *
 * @author mujin
 * @date 2026-12-02
 */
@RequiredArgsConstructor
public class LoginCheckValidatorConfigurer implements SecurityValidatorConfigurer {

    /**
     * 登录校验器
     */
    private final LoginCheckValidator loginCheckValidator;

    /**
     * 注册登录校验器到校验链（order=0 优先执行，保证未登录请求尽早终止）
     *
     * @param validatorRegistry 验证注册器
     * @date 2026-12-02
     */
    @Override
    public void registryValidator(SecurityValidatorRegistry validatorRegistry) {
        validatorRegistry.addValidator(this.loginCheckValidator).order(0);
    }
}
