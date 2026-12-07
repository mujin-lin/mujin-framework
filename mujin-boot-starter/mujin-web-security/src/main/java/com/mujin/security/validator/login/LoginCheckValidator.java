package com.mujin.security.validator.login;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mujin.commons.web.annotations.LoginCheck;
import com.mujin.commons.web.enums.error.RequestClientError;
import com.mujin.commons.web.holder.LoginUserContextHolder;
import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.commons.web.model.LoginUserModel;
import com.mujin.commons.web.response.BaseResponseResult;
import com.mujin.commons.web.utils.TokenUtil;
import com.mujin.security.validator.SecurityValidator;
import com.mujin.security.validator.context.AfterHandlerValidatorContext;
import com.mujin.security.validator.context.PreHandleValidatorContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 登录校验器：识别 Controller 类 / 方法上的 {@link LoginCheck} 注解并校验登录态
 * <p>
 * 校验流程：方法级注解优先、类级兜底（结果按 HandlerMethod 缓存，避免每次请求反射）→
 * {@link TokenUtil} 从请求头提取 token → {@link LoginUserManager#getLoginUserByToken(String)}
 * 获取登录用户 → 获取失败时写统一响应体并标记拒绝（链短路、请求终止）；获取成功时续期。
 * <p>
 * {@link LoginUserManager} 通过 {@link ObjectProvider} 可选注入：容器中无实现时
 * {@code @LoginCheck} 静默跳过（仅首次 WARN 提示），不阻塞请求。
 *
 * @author mujin
 * @date 2026-12-02
 */
@Slf4j
public class LoginCheckValidator implements SecurityValidator {

    /**
     * 无 token 时的响应码：401 未授权
     */
    private static final int UNAUTHORIZED_CODE = RequestClientError.UNAUTHORIZED.errorCode();

    /**
     * token 无效（过期 / 被删除）时的响应码：402 登录过期
     */
    private static final int LOGIN_EXPIRED_CODE = RequestClientError.LOGIN_EXPIRED.errorCode();

    /**
     * 未登录响应信息
     */
    private static final String UNAUTHORIZED_MESSAGE = "Unauthorized: login required";

    /**
     * 登录过期响应信息
     */
    private static final String LOGIN_EXPIRED_MESSAGE = "Login expired, please login again";

    /**
     * {@link LoginUserManager} 缺失提示（仅输出一次）
     */
    private static final String MANAGER_MISSING_MESSAGE =
            "LoginUserManager bean not found, @LoginCheck validation is skipped";

    /**
     * 登录用户管理器提供者（可选注入，实现在 cache 模块的 RedisLoginUserManager）
     */
    private final ObjectProvider<LoginUserManager> loginUserManagerProvider;

    /**
     * 统一响应序列化（与全局 Jackson 配置一致）
     */
    private final ObjectMapper objectMapper;

    /**
     * HandlerMethod 是否需要登录的解析缓存（HandlerMethod 实例稳定复用）
     */
    private final Map<Object, Boolean> loginCheckCache = new ConcurrentHashMap<>();

    /**
     * LoginUserManager 缺失警告是否已输出
     */
    private final AtomicBoolean managerMissingWarned = new AtomicBoolean(false);

    /**
     * 构造登录校验器
     *
     * @param loginUserManagerProvider 登录用户管理器提供者
     * @param objectMapper             统一响应序列化器
     * @date 2026-12-02
     */
    public LoginCheckValidator(ObjectProvider<LoginUserManager> loginUserManagerProvider, ObjectMapper objectMapper) {
        this.loginUserManagerProvider = loginUserManagerProvider;
        this.objectMapper = objectMapper;
    }

    /**
     * 请求前置校验：解析 {@link LoginCheck} 注解并校验登录态
     *
     * @param context 前置校验上下文
     * @date 2026-12-02
     */
    @Override
    public void validateBefore(PreHandleValidatorContext context) {
        if (!(context.handler() instanceof HandlerMethod handlerMethod)) {
            // 静态资源等非 Controller 请求直接跳过
            return;
        }
        if (!Boolean.TRUE.equals(this.loginCheckCache.computeIfAbsent(handlerMethod,
                method -> this.resolveLoginRequired((HandlerMethod) method)))) {
            return;
        }
        LoginUserManager loginUserManager = this.loginUserManagerProvider.getIfAvailable();
        if (Objects.isNull(loginUserManager)) {
            if (this.managerMissingWarned.compareAndSet(false, true)) {
                log.warn(MANAGER_MISSING_MESSAGE);
            }
            return;
        }

        String token = TokenUtil.getTokenFromServlet(context.request());
        if (Objects.isNull(token)) {
            this.reject(context, UNAUTHORIZED_CODE, UNAUTHORIZED_MESSAGE);
            return;
        }
        LoginUserModel loginUser = loginUserManager.getLoginUserByToken(token);
        if (Objects.isNull(loginUser)) {
            this.reject(context, LOGIN_EXPIRED_CODE, LOGIN_EXPIRED_MESSAGE);
            return;
        }
        // 缓存到请求级上下文，业务代码通过 LoginUserContextHolder 获取时零额外 IO
        LoginUserContextHolder.setLoginUser(loginUser);
        // token 有效，续期
        loginUserManager.refreshLoginTime(token);
    }

    /**
     * 解析 HandlerMethod 是否需要登录校验：方法级注解优先，类级注解兜底
     *
     * @param handlerMethod 接口方法
     * @return Boolean true 表示需要登录校验
     * @date 2026-12-02
     */
    private Boolean resolveLoginRequired(HandlerMethod handlerMethod) {
        return handlerMethod.hasMethodAnnotation(LoginCheck.class)
                || handlerMethod.getBeanType().isAnnotationPresent(LoginCheck.class);
    }

    /**
     * 拒绝请求：写统一响应体（HTTP 200 + resCode 错误码，与框架统一响应格式对齐）并标记拒绝
     *
     * @param context      前置校验上下文
     * @param errorCode    响应错误码
     * @param errorMessage 响应错误信息
     * @date 2026-12-02
     */
    private void reject(PreHandleValidatorContext context, int errorCode, String errorMessage) {
        try {
            BaseResponseResult body = new BaseResponseResult();
            body.setResCode(errorCode);
            body.setResMsg(errorMessage);
            context.response().setContentType(MediaType.APPLICATION_JSON_VALUE);
            context.response().setCharacterEncoding(StandardCharsets.UTF_8.name());
            context.response().getWriter().write(this.objectMapper.writeValueAsString(body));
        } catch (IOException e) {
            log.warn("Failed to write unauthorized response, uri: {}", context.request().getRequestURI(), e);
        }
        // 响应写出失败同样拒绝请求，避免未登录请求穿透
        context.markRejected();
    }

    /**
     * 请求处理完成：登录校验无需后置处理
     *
     * @param context 请求处理后的上下文
     * @date 2026-12-02
     */
    @Override
    public void validateAfter(AfterHandlerValidatorContext context) {
        // no-op
    }
}
