package com.mujin.security.validator.login;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mujin.commons.web.annotations.LoginCheck;
import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.commons.web.model.LoginUserModel;
import com.mujin.commons.web.utils.TokenUtil;
import com.mujin.security.validator.context.PreHandleValidatorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link LoginCheckValidator} 单元测试：
 * 方法级优先、类级兜底、无注解放行、未登录拒绝写响应、无 LoginUserManager 时静默跳过
 *
 * @author mujin
 * @date 2026-12-02
 */
class LoginCheckValidatorTest {

    /**
     * 类级注解的 Controller：类有 @LoginCheck，方法 m2 无方法级注解（类级兜底）
     */
    @LoginCheck
    static class ClassLevelController {
        public void m2() {
        }
    }

    /**
     * 方法级注解的 Controller：类无注解，方法 m1 有 @LoginCheck
     */
    static class MethodLevelController {
        @LoginCheck
        public void m1() {
        }
    }

    /**
     * 无注解的 Controller
     */
    static class PlainController {
        public void m() {
        }
    }

    private LoginUserManager loginUserManager;
    private LoginCheckValidator validator;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        this.loginUserManager = mock(LoginUserManager.class);
        ObjectProvider<LoginUserManager> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(this.loginUserManager);
        this.validator = new LoginCheckValidator(provider, new ObjectMapper());
    }

    private PreHandleValidatorContext contextOf(Object handler) {
        return new PreHandleValidatorContext(new MockHttpServletRequest(), new MockHttpServletResponse(), handler);
    }

    private HandlerMethod handlerOf(Object bean, String method) throws NoSuchMethodException {
        return new HandlerMethod(bean, bean.getClass().getMethod(method));
    }

    @Test
    void methodLevelAnnotationShouldTriggerCheck() throws Exception {
        MethodLevelController controller = new MethodLevelController();
        PreHandleValidatorContext context = this.contextOf(this.handlerOf(controller, "m1"));

        this.validator.validateBefore(context);

        assertTrue(context.isRejected(), "方法级 @LoginCheck 且无 token 时应拒绝请求");
        MockHttpServletResponse response = (MockHttpServletResponse) context.response();
        assertTrue(response.getContentAsString().contains("\"resCode\":401"), "响应体应包含 401 未授权码");
    }

    @Test
    void classLevelAnnotationShouldFallback() throws Exception {
        ClassLevelController controller = new ClassLevelController();
        PreHandleValidatorContext context = this.contextOf(this.handlerOf(controller, "m2"));

        this.validator.validateBefore(context);

        assertTrue(context.isRejected(), "类级 @LoginCheck 兜底：无 token 时应拒绝请求");
    }

    @Test
    void methodLevelShouldTakePriorityOverAbsentClassAnnotation() throws Exception {
        // 方法级优先语义：方法有注解即校验（类无注解不拦截无注解方法）
        PlainController controller = new PlainController();
        PreHandleValidatorContext context = this.contextOf(this.handlerOf(controller, "m"));

        this.validator.validateBefore(context);

        assertFalse(context.isRejected(), "无注解接口应放行");
        Mockito.verify(this.loginUserManager, never()).getLoginUserByToken(anyString());
    }

    @Test
    void validTokenShouldPassAndRefresh() throws Exception {
        ClassLevelController controller = new ClassLevelController();
        HandlerMethod handler = this.handlerOf(controller, "m2");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TokenUtil.TOKEN_HEADER, TokenUtil.TOKEN_PREFIX + "token-1");
        PreHandleValidatorContext context = new PreHandleValidatorContext(request, new MockHttpServletResponse(), handler);
        when(this.loginUserManager.getLoginUserByToken("token-1")).thenReturn(mock(LoginUserModel.class));

        this.validator.validateBefore(context);

        assertFalse(context.isRejected(), "token 有效时应放行");
        verify(this.loginUserManager).refreshLoginTime("token-1");
    }

    @Test
    void invalidTokenShouldReturnLoginExpired() throws Exception {
        ClassLevelController controller = new ClassLevelController();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TokenUtil.TOKEN_HEADER, TokenUtil.TOKEN_PREFIX + "expired-token");
        PreHandleValidatorContext context = new PreHandleValidatorContext(request, new MockHttpServletResponse(), this.handlerOf(controller, "m2"));
        when(this.loginUserManager.getLoginUserByToken("expired-token")).thenReturn(null);

        this.validator.validateBefore(context);

        assertTrue(context.isRejected(), "token 无效（登录过期）时应拒绝请求");
        MockHttpServletResponse response = (MockHttpServletResponse) context.response();
        assertTrue(response.getContentAsString().contains("\"resCode\":402"), "响应体应包含 402 登录过期码");
    }

    @Test
    @SuppressWarnings("unchecked")
    void missingLoginUserManagerShouldSkipSilently() throws Exception {
        ObjectProvider<LoginUserManager> emptyProvider = mock(ObjectProvider.class);
        when(emptyProvider.getIfAvailable()).thenReturn(null);
        LoginCheckValidator validatorWithoutManager = new LoginCheckValidator(emptyProvider, new ObjectMapper());
        ClassLevelController controller = new ClassLevelController();
        PreHandleValidatorContext context = this.contextOf(this.handlerOf(controller, "m2"));

        validatorWithoutManager.validateBefore(context);

        assertFalse(context.isRejected(), "无 LoginUserManager 实现时应静默跳过，不阻塞请求");
    }
}
