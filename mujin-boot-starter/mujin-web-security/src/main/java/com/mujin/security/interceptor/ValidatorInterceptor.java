package com.mujin.security.interceptor;

import com.mujin.commons.web.request.MjHttpRequestWrapper;
import com.mujin.security.properties.MjSecurityRequestProperties;
import com.mujin.security.validator.SecurityValidatorChain;
import com.mujin.security.validator.context.AfterHandlerValidatorContext;
import com.mujin.security.validator.context.PreHandleValidatorContext;
import jakarta.annotation.Nonnull;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Objects;

/**
 * 验证器的请求拦截
 *
 * @author mujin
 * @date 2025/12/7
 */
public class ValidatorInterceptor implements HandlerInterceptor {
    /**
     * 验证器
     */
    private final SecurityValidatorChain validatorChain;
    /**
     * 验证器的配置类
     */
    private final MjSecurityRequestProperties securityRequestProperties;

    public ValidatorInterceptor(SecurityValidatorChain validatorChain, MjSecurityRequestProperties securityRequestProperties) {
        this.validatorChain = validatorChain;
        this.securityRequestProperties = securityRequestProperties;
    }

    @Override
    public boolean preHandle(@Nonnull HttpServletRequest request, @Nonnull HttpServletResponse response, @Nonnull Object handler) throws Exception {
        // 未注册任何校验器时（validators 为空，chain 为 null）直接放行
        if (Objects.isNull(this.validatorChain)) {
            return true;
        }
        PreHandleValidatorContext preHandleValidatorContext = new PreHandleValidatorContext(this.wrapperRequest(request), response, handler);
        this.validatorChain.validateBefore(preHandleValidatorContext);
        // 任一校验器拒绝时终止后续校验与 Controller 执行（响应体由校验器写出）
        return !preHandleValidatorContext.isRejected();
    }

    @Override
    public void afterCompletion(@Nonnull HttpServletRequest request, @Nonnull HttpServletResponse response, @Nonnull Object handler, Exception ex) throws IOException {
        if (Objects.isNull(this.validatorChain)) {
            return;
        }
        // 注意：preHandle 拒绝（返回 false）或抛异常时 Spring 不会调用本拦截器的 afterCompletion，
        // 因此校验器链不得依赖 ThreadLocal 在 preHandle/afterCompletion 间传递上下文（原实现已移除）；
        // 此时 body 已被消费，不再二次包装，用原始 request 构造轻量上下文供后置清理使用
        this.validatorChain.validateAfter(new AfterHandlerValidatorContext(
                new PreHandleValidatorContext(request, response, handler), ex));
    }

    /**
     * 包装 request
     * <p>
     * 是否包装逻辑
     * <ol>
     *     <li>MjSecurityRequestProperties#isWrapperEnable() 为 true -> 判断当前 request 是否已经被包装过，如果被包装过就直接返回，如果没有就包装</li>
     *     <li>MjSecurityRequestProperties#isWrapperEnable() 为 false 直接返回原 request 对象</li>
     * </ol>
     *
     * @param request 请求对象
     * @return HttpServletRequest
     * @date 2025/12/13
     */
    private HttpServletRequest wrapperRequest(HttpServletRequest request) throws IOException {
        return this.securityRequestProperties.isWrapperEnable() ? request instanceof MjHttpRequestWrapper ? request : new MjHttpRequestWrapper(request) : request;
    }
}
