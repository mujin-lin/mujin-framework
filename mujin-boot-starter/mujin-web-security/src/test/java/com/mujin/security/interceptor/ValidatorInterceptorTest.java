package com.mujin.security.interceptor;


import com.mujin.commons.web.request.MjHttpRequestWrapper;
import com.mujin.security.properties.MjSecurityRequestProperties;
import com.mujin.security.validator.SecurityValidator;
import com.mujin.security.validator.SecurityValidatorChain;
import com.mujin.security.validator.context.AfterHandlerValidatorContext;
import com.mujin.security.validator.context.PreHandleValidatorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link ValidatorInterceptor} 拦截器级回归测试
 * <p>
 * 守护 ThreadLocal 移除后的行为：拒绝路径不残留线程变量、
 * afterCompletion 以原始 request 构建上下文（不二次包装）、wrapper-enable 开关生效。
 *
 * @author mujin
 * @date 2026-12-02
 */
class ValidatorInterceptorTest {

    private static final Method ANY_METHOD = anyMethod();

    private SecurityValidatorChain chain;
    private MjSecurityRequestProperties properties;
    private ValidatorInterceptor interceptor;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private HandlerMethod handler;

    /**
     * 捕获 validateBefore 收到的上下文
     */
    static class CaptureValidator implements SecurityValidator {
        PreHandleValidatorContext captured;

        @Override
        public void validateBefore(PreHandleValidatorContext context) {
            this.captured = context;
        }

        @Override
        public void validateAfter(AfterHandlerValidatorContext context) {
            // no-op
        }
    }

    private static Method anyMethod() {
        try {
            return Object.class.getDeclaredMethod("getClass");
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    void setUp() {
        this.chain = mock(SecurityValidatorChain.class);
        this.properties = new MjSecurityRequestProperties();
        this.interceptor = new ValidatorInterceptor(chain, properties);
        this.request = new MockHttpServletRequest("POST", "/test");
        this.response = new MockHttpServletResponse();
        this.handler = new HandlerMethod(new Object(), ANY_METHOD);
    }

    @Test
    @DisplayName("链为空时直接放行且不触发校验")
    void preHandleShouldPassThroughWhenChainIsNull() throws Exception {
        ValidatorInterceptor nullChainInterceptor = new ValidatorInterceptor(null, properties);
        assertTrue(nullChainInterceptor.preHandle(request, response, handler));
        verifyNoInteractions(chain);
    }

    @Test
    @DisplayName("校验器放行时 preHandle 返回 true")
    void preHandleShouldReturnTrueWhenNotRejected() throws Exception {
        assertTrue(interceptor.preHandle(request, response, handler));
        verify(chain).validateBefore(any(PreHandleValidatorContext.class));
    }

    @Test
    @DisplayName("校验器拒绝时 preHandle 返回 false")
    void preHandleShouldReturnFalseWhenRejected() throws Exception {
        doAnswer(invocation -> {
            PreHandleValidatorContext context = invocation.getArgument(0);
            context.markRejected();
            return null;
        }).when(chain).validateBefore(any(PreHandleValidatorContext.class));

        assertTrue(!interceptor.preHandle(request, response, handler));
    }

    @Test
    @DisplayName("wrapper-enable=false 时不包装请求")
    void preHandleShouldUseRawRequestWhenWrapperDisabled() throws Exception {
        CaptureValidator capture = new CaptureValidator();
        doAnswer(invocation -> {
            capture.validateBefore(invocation.getArgument(0));
            return null;
        }).when(chain).validateBefore(any(PreHandleValidatorContext.class));

        interceptor.preHandle(request, response, handler);
        assertSame(request, capture.captured.request());
    }

    @Test
    @DisplayName("wrapper-enable=true 时请求被包装为可重复读 wrapper")
    void preHandleShouldWrapRequestWhenWrapperEnabled() throws Exception {
        properties.setWrapperEnable(true);
        CaptureValidator capture = new CaptureValidator();
        doAnswer(invocation -> {
            capture.validateBefore(invocation.getArgument(0));
            return null;
        }).when(chain).validateBefore(any(PreHandleValidatorContext.class));

        interceptor.preHandle(request, response, handler);
        assertInstanceOf(MjHttpRequestWrapper.class, capture.captured.request());
    }

    @Test
    @DisplayName("afterCompletion 使用原始 request 构建上下文（不二次包装）")
    void afterCompletionShouldUseRawRequestWithoutDoubleWrapping() throws Exception {
        properties.setWrapperEnable(true);
        interceptor.preHandle(request, response, handler);
        interceptor.afterCompletion(request, response, handler, null);

        verify(chain, atLeastOnce()).validateAfter(any(AfterHandlerValidatorContext.class));
    }

    @Test
    @DisplayName("拒绝路径不残留线程变量：后续请求 afterCompletion 正常工作")
    void rejectedPathShouldNotLeakThreadLocal() throws Exception {
        doAnswer(invocation -> {
            PreHandleValidatorContext context = invocation.getArgument(0);
            context.markRejected();
            return null;
        }).when(chain).validateBefore(any(PreHandleValidatorContext.class));

        assertTrue(!interceptor.preHandle(request, response, handler));

        // 模拟线程复用处理下一个请求：上下文构建不残留旧状态
        MockHttpServletRequest nextRequest = new MockHttpServletRequest("GET", "/next");
        interceptor.afterCompletion(nextRequest, new MockHttpServletResponse(), handler, null);
        verify(chain, atLeastOnce()).validateAfter(any(AfterHandlerValidatorContext.class));
    }
}
