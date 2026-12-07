package com.mujin.security.validator.context;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;

/**
 * 验证器请求前置上下文
 * <p>
 * 携带拒绝标志：任一校验器调用 {@link #markRejected()} 后，校验器链短路传播，
 * 拦截器 {@code preHandle} 返回 false 终止后续校验与 Controller 执行
 * （响应体由标记拒绝的校验器负责写出）。
 * <p>
 * 保留与原 record 一致的 accessor 命名（{@code request() / response() / handler()}），
 * 保证既有校验器实现无需迁移。
 *
 * @author mujin
 * @date 2025/12/13
 */
public class PreHandleValidatorContext implements ValidatorContext {

    /**
     * 请求对象
     */
    private final HttpServletRequest request;

    /**
     * 响应对象
     */
    private final HttpServletResponse response;

    /**
     * 接口方法
     */
    private final Object handler;

    /**
     * 拒绝标志：true 时链短路、请求被终止
     * -- GETTER --
     *  是否已被某个校验器拒绝
     *
     * @return boolean true 表示请求已拒绝
     *

     */
    @Getter
    private boolean rejected;

    /**
     * 构造前置校验上下文
     *
     * @param request  请求对象
     * @param response 响应对象
     * @param handler  接口方法
     * @date 2025/12/13
     */
    public PreHandleValidatorContext(HttpServletRequest request, HttpServletResponse response, Object handler) {
        this.request = request;
        this.response = response;
        this.handler = handler;
    }

    /**
     * 标记拒绝当前请求：后续校验器不再执行，拦截器终止请求
     *
     * @date 2026-12-02
     */
    public void markRejected() {
        this.rejected = true;
    }

    /**
     * 获取请求对象（保持原 record accessor 命名）
     *
     * @return HttpServletRequest
     * @date 2025/12/13
     */
    @Override
    public HttpServletRequest request() {
        return this.request;
    }

    /**
     * 获取响应对象（保持原 record accessor 命名）
     *
     * @return HttpServletResponse
     * @date 2025/12/13
     */
    @Override
    public HttpServletResponse response() {
        return this.response;
    }

    /**
     * 获取接口方法（保持原 record accessor 命名）
     *
     * @return Object
     * @date 2025/12/13
     */
    @Override
    public Object handler() {
        return this.handler;
    }
}
