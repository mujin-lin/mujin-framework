package com.mujin.commons.web.holder;


import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.commons.web.model.LoginUserModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link LoginUserContextHolder} 单元测试
 *
 * @author mujin
 * @date 2026-12-02
 */
class LoginUserContextHolderTest {

    private static final String TOKEN_HEADER = "Authorization";

    private final LoginUserManager loginUserManager = mock(LoginUserManager.class);

    private final MockHttpServletRequest request = new MockHttpServletRequest();

    /**
     * 模拟 Spring MVC 绑定请求到当前线程（FrameworkServlet 的行为）
     */
    @BeforeEach
    void setUp() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        LoginUserContextHolder.register(loginUserManager);
    }

    @AfterEach
    void tearDown() {
        // 模拟 Spring MVC 每次请求结束后的清理行为
        RequestContextHolder.resetRequestAttributes();
        LoginUserContextHolder.clear();
    }

    private LoginUserModel mockUser() {
        return mock(LoginUserModel.class);
    }

    @Test
    @DisplayName("非 Web 请求线程获取登录用户返回 null")
    void getLoginUserShouldReturnNullOutsideWebRequest() {
        RequestContextHolder.resetRequestAttributes();
        assertNull(LoginUserContextHolder.getLoginUser());
    }

    @Test
    @DisplayName("容器中无 LoginUserManager 时获取返回 null")
    void getLoginUserShouldReturnNullWithoutManager() {
        LoginUserContextHolder.register(null);
        request.addHeader(TOKEN_HEADER, "Bearer token-1");
        assertNull(LoginUserContextHolder.getLoginUser());
    }

    @Test
    @DisplayName("请求头无 token 时获取返回 null 且不触发 IO")
    void getLoginUserShouldReturnNullWithoutToken() {
        assertNull(LoginUserContextHolder.getLoginUser());
        verifyNoInteractions(loginUserManager);
    }

    @Test
    @DisplayName("首次获取惰性查询并缓存到当前请求，同请求内后续调用命中缓存")
    void getLoginUserShouldResolveOnceAndCacheWithinRequest() {
        LoginUserModel user = mockUser();
        when(loginUserManager.getLoginUserByToken("token-1")).thenReturn(user);
        request.addHeader(TOKEN_HEADER, "Bearer token-1");

        LoginUserModel first = LoginUserContextHolder.getLoginUser();
        LoginUserModel second = LoginUserContextHolder.getLoginUser();
        LoginUserModel third = LoginUserContextHolder.getLoginUser();

        assertSame(user, first);
        assertSame(user, second);
        assertSame(user, third);
        verify(loginUserManager, times(1)).getLoginUserByToken("token-1");
    }

    @Test
    @DisplayName("token 无效时缓存 null 结果，同请求内不重复触发 IO")
    void getLoginUserShouldCacheNullResultWithinRequest() {
        when(loginUserManager.getLoginUserByToken("token-expired")).thenReturn(null);
        request.addHeader(TOKEN_HEADER, "Bearer token-expired");

        assertNull(LoginUserContextHolder.getLoginUser());
        assertNull(LoginUserContextHolder.getLoginUser());

        verify(loginUserManager, times(1)).getLoginUserByToken("token-expired");
    }

    @Test
    @DisplayName("setLoginUser 直接写入缓存，获取时不触发 IO")
    void setLoginUserShouldBeVisibleWithoutIo() {
        LoginUserModel user = mockUser();
        LoginUserContextHolder.setLoginUser(user);
        request.addHeader(TOKEN_HEADER, "Bearer token-1");

        assertSame(user, LoginUserContextHolder.getLoginUser());
        verifyNoInteractions(loginUserManager);
    }

    @Test
    @DisplayName("clear 清除缓存后再获取会重新解析")
    void clearShouldRemoveCachedUser() {
        LoginUserModel user = mockUser();
        when(loginUserManager.getLoginUserByToken("token-1")).thenReturn(user);
        request.addHeader(TOKEN_HEADER, "Bearer token-1");

        assertSame(user, LoginUserContextHolder.getLoginUser());
        LoginUserContextHolder.clear();
        assertSame(user, LoginUserContextHolder.getLoginUser());

        verify(loginUserManager, times(2)).getLoginUserByToken("token-1");
    }

    @Test
    @DisplayName("不同请求互不污染：新请求对象上缓存不存在，需重新解析")
    void cacheShouldNotLeakAcrossRequests() {
        LoginUserModel user = mockUser();
        when(loginUserManager.getLoginUserByToken("token-1")).thenReturn(user);
        request.addHeader(TOKEN_HEADER, "Bearer token-1");
        assertSame(user, LoginUserContextHolder.getLoginUser());

        // 模拟线程池复用线程处理下一个请求：Spring 已重置上下文并绑定新 request
        LoginUserContextHolder.clear();
        MockHttpServletRequest nextRequest = new MockHttpServletRequest();
        nextRequest.addHeader(TOKEN_HEADER, "Bearer token-1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(nextRequest));

        assertSame(user, LoginUserContextHolder.getLoginUser());
        verify(loginUserManager, times(2)).getLoginUserByToken("token-1");
    }
}
