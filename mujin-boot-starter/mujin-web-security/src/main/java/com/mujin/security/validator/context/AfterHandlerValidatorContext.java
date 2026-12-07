package com.mujin.security.validator.context;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 请求处理后的 validator
 *
 * @param exception                 异常信息
 * @param preHandleValidatorContext 前置处理的 context
 * @author mujin
 * @date 2025/12/13
 */
public record AfterHandlerValidatorContext(Exception exception, PreHandleValidatorContext preHandleValidatorContext) implements AfterValidatorContext {

    public AfterHandlerValidatorContext(HttpServletRequest request, HttpServletResponse response, Object handler) {
        this(request, response, handler, null);
    }

    public AfterHandlerValidatorContext(HttpServletRequest request, HttpServletResponse response, Object handler, Exception exception) {
        this(new PreHandleValidatorContext(request, response, handler), exception);
    }

    public AfterHandlerValidatorContext(PreHandleValidatorContext preHandleValidatorContext, Exception exception) {
        this(exception, preHandleValidatorContext);
    }

    @Override
    public HttpServletRequest request() {
        return this.preHandleValidatorContext.request();
    }

    @Override
    public HttpServletResponse response() {
        return this.preHandleValidatorContext.response();
    }

    @Override
    public Object handler() {
        return this.preHandleValidatorContext.handler();
    }
}
