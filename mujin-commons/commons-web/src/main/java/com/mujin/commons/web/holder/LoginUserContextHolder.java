package com.mujin.commons.web.holder;


import com.mujin.commons.web.manager.LoginUserManager;
import com.mujin.commons.web.model.LoginUserModel;
import com.mujin.commons.web.utils.TokenUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 登录用户上下文持有器：请求级缓存当前登录用户，避免业务代码每次获取用户信息都触发 Redis IO
 * <p>
 * 实现说明：
 * <ul>
 *     <li>存储介质为 Spring {@link RequestContextHolder} 绑定的请求属性（底层即线程变量），
 *     但由 Spring MVC 在每次请求结束时自动重置、请求属性随请求对象销毁——
 *     <b>无需手动清除</b>，不存在线程池复用导致的串用户或内存泄漏问题</li>
 *     <li>内部持有可选的 {@link LoginUserManager}（由自动装配注册，通常为 cache 模块的
 *     {@code RedisLoginUserManager}）：请求属性未命中且请求头携带 token 时，惰性查询一次
 *     并缓存到当前请求，同请求内后续调用全部命中内存缓存；<b>未引入 security 模块也可独立使用</b>
 *     （只要容器中存在 {@link LoginUserManager} 实现）</li>
 *     <li>解析结果包含"已解析但未登录（null）"的哨兵标记，避免同请求内无效 token 反复触发 IO</li>
 *     <li>非 Web 请求线程（如异步线程、定时任务）调用 {@link #getLoginUser()} 返回 null</li>
 * </ul>
 *
 * @author mujin
 * @date 2026-12-02
 */
public final class LoginUserContextHolder {

    /**
     * 请求属性 key：当前请求已解析的登录用户缓存
     */
    public static final String LOGIN_USER_ATTRIBUTE = LoginUserContextHolder.class.getName() + "#LOGIN_USER";

    /**
     * 登录用户管理器（自动装配注册，可为 null 表示容器中无实现）
     */
    private static volatile LoginUserManager loginUserManager;

    /**
     * 已解析但未登录的哨兵结果，防止同请求内重复触发 IO
     */
    private static final ResolvedLoginUser RESOLVED_NULL = new ResolvedLoginUser(null);

    /**
     * 私有化构造器
     */
    private LoginUserContextHolder() {
    }

    /**
     * 已解析结果的请求级缓存载体（区分"解析为 null"与"尚未解析"）
     */
    private record ResolvedLoginUser(LoginUserModel loginUser) {
    }

    /**
     * 注册登录用户管理器（由自动装配调用；重复注册幂等，后注册者生效）
     *
     * @param manager 登录用户管理器实现（可为 null，表示取消兜底解析能力）
     * @date 2026-12-02
     */
    public static void register(LoginUserManager manager) {
        LoginUserContextHolder.loginUserManager = manager;
    }

    /**
     * 获取当前请求的登录用户
     * <p>
     * 优先返回请求属性缓存；未命中时通过注册的 {@link LoginUserManager} 惰性解析
     * （从请求头提取 token 查询一次），并将结果（含 null）缓存到当前请求
     *
     * @return LoginUserModel 当前登录用户；非 Web 线程、无 token 或未登录时返回 null
     * @date 2026-12-02
     */
    public static LoginUserModel getLoginUser() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        Object cached = request.getAttribute(LOGIN_USER_ATTRIBUTE);
        if (cached instanceof ResolvedLoginUser resolved) {
            return resolved.loginUser();
        }
        LoginUserManager manager = LoginUserContextHolder.loginUserManager;
        LoginUserModel loginUser = null;
        if (manager != null) {
            String token = TokenUtil.getTokenFromServlet(request);
            if (token != null) {
                loginUser = manager.getLoginUserByToken(token);
            }
        }
        request.setAttribute(LOGIN_USER_ATTRIBUTE, loginUser == null ? RESOLVED_NULL : new ResolvedLoginUser(loginUser));
        return loginUser;
    }

    /**
     * 直接设置当前请求的登录用户（供登录校验器复用已查出的对象，业务侧零额外 IO）
     *
     * @param loginUser 登录用户；非 Web 线程调用为 no-op
     * @date 2026-12-02
     */
    public static void setLoginUser(LoginUserModel loginUser) {
        HttpServletRequest request = currentRequest();
        if (request != null) {
            request.setAttribute(LOGIN_USER_ATTRIBUTE, new ResolvedLoginUser(loginUser));
        }
    }

    /**
     * 清除当前请求的登录用户缓存（显式提前失效场景，如请求内登出）；
     * 正常情况下请求结束后由 Spring 自动清理，无需调用。非 Web 线程调用为 no-op
     *
     * @date 2026-12-02
     */
    public static void clear() {
        HttpServletRequest request = currentRequest();
        if (request != null) {
            request.removeAttribute(LOGIN_USER_ATTRIBUTE);
        }
    }

    /**
     * 获取当前线程绑定的请求对象
     *
     * @return HttpServletRequest 非 Web 请求线程返回 null
     */
    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }
}
