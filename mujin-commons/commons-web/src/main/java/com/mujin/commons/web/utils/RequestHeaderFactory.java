package com.mujin.commons.web.utils;


import com.mujin.commons.web.constants.ReflectConstants;
import com.mujin.commons.web.handler.HttpServletRequestHandler;
import com.mujin.commons.web.handler.RequestDealHandler;
import com.mujin.commons.web.handler.RequestInstance;
import com.mujin.commons.web.handler.ServerRequestHandler;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.util.MultiValueMap;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 获取请求header的工厂
 * <p>
 * handler 解析规则（结果按 {@code request.getClass()} 缓存，运行期每类型仅解析一次，
 * 避免热路径上每次请求都做全类层次反射遍历）：
 * <ol>
 *     <li>标准 servlet 请求（{@link HttpServletRequest}）与响应式请求（{@link ServerHttpRequest}），
 *     直接 instanceof 判定，O(1) 无反射</li>
 *     <li>自定义请求类型：递归收集类层次包名与 HANDLER_MAP 注册 key 匹配（每个 Class 仅首次解析）</li>
 *     <li>均未命中或解析异常时，回退默认 servlet handler 并记录日志，避免残缺状态继续判断</li>
 * </ol>
 *
 * @author mujin
 * @date 2026/05/06
 */
@Slf4j
public final class RequestHeaderFactory {

    /**
     * 私有化工具类构造器
     */
    private RequestHeaderFactory() {
    }

    /**
     * handler map（key 为包名 / 类名，支持运行期 {@link #registerHandler} 注册，须并发安全）
     */
    private static final Map<String, RequestDealHandler> HANDLER_MAP = new ConcurrentHashMap<>();

    /**
     * handler 解析缓存（key 为请求类型，类型数量有限且运行期稳定，有界）
     */
    private static final Map<Class<?>, RequestDealHandler> HANDLER_CACHE = new ConcurrentHashMap<>();

    /**
     * 默认回退 handler：servlet 请求处理器
     */
    private static final RequestDealHandler DEFAULT_HANDLER = new HttpServletRequestHandler();

    static {
        HANDLER_MAP.put(ReflectConstants.HTTP_SERVLET_REQUEST_PACKAGE, new HttpServletRequestHandler());

        HANDLER_MAP.put(ReflectConstants.REACTIVE_REQUEST_PACKAGE, new ServerRequestHandler());
    }

    /**
     * 注册处理对象
     *
     * @param dealClassName the dealClassName
     * @param handler       the handler
     * @return void
     * @date 2026/05/06
     */
    public static void registerHandler(String dealClassName, RequestDealHandler handler) {
        HANDLER_MAP.put(dealClassName, handler);
        HANDLER_CACHE.clear();
    }

    /**
     * 获取指定header
     *
     * @param request       the request
     * @param specifyHeader the specifyHeader
     * @return String
     * @date 2026/05/06
     */
    public static <T> String getSpecifyHeader(T request, String specifyHeader) {
        Class<?> aClass = request.getClass();
        RequestInstance<T> tRequestInstance = new RequestInstance<>(aClass, request);
        RequestDealHandler requestDealHandler = getHandler(aClass, request);
        return requestDealHandler.getSpecifyHeader(tRequestInstance, specifyHeader);
    }

    /**
     * 获取所有的header
     *
     * @param request the request
     * @return MultiValueMap<String, String>
     * @date 2026/05/06
     */
    public static <T> MultiValueMap<String, String> getAllHeaders(T request) {
        Class<?> aClass = request.getClass();
        RequestDealHandler requestDealHandler = getHandler(aClass, request);
        RequestInstance<T> tRequestInstance = new RequestInstance<>(aClass, request);

        return requestDealHandler.getAllHeaders(tRequestInstance);
    }

    public static <T> String getIp(T request) {
        Class<?> aClass = request.getClass();
        RequestDealHandler requestDealHandler = getHandler(aClass, request);
        RequestInstance<T> tRequestInstance = new RequestInstance<>(aClass, request);
        return requestDealHandler.getIp(tRequestInstance);
    }

    /**
     * 获取handler：标准类型 instanceof 快速判定（O(1) 无反射），自定义类型按 Class 缓存解析
     *
     * @param aClass  请求类型
     * @param request 请求对象
     * @return RequestDealHandler
     * @date 2026/05/06
     */
    private static <T> RequestDealHandler getHandler(Class<?> aClass, T request) {
        // 快速路径：标准 servlet / 响应式请求直接判定，无任何反射开销
        if (request instanceof HttpServletRequest) {
            return HANDLER_MAP.get(ReflectConstants.HTTP_SERVLET_REQUEST_PACKAGE);
        }
        if (request instanceof ServerHttpRequest) {
            return HANDLER_MAP.get(ReflectConstants.REACTIVE_REQUEST_PACKAGE);
        }
        // 自定义类型：每个 Class 仅解析一次（解析结果稳定，缓存有界）
        return HANDLER_CACHE.computeIfAbsent(aClass, RequestHeaderFactory::resolveHandler);
    }

    /**
     * 解析自定义请求类型对应的 handler：收集类层次包名后与注册 key 匹配；
     * 未命中或解析异常时回退默认 servlet handler（结果同样缓存，避免重复异常开销）
     *
     * @param requestClass 请求类型
     * @return RequestDealHandler
     */
    private static RequestDealHandler resolveHandler(Class<?> requestClass) {
        try {
            Set<String> packageNames = ConcurrentHashMap.newKeySet();
            collectPackageNames(requestClass, packageNames);
            packageNames.add(requestClass.getName());
            for (Map.Entry<String, RequestDealHandler> entry : HANDLER_MAP.entrySet()) {
                String key = entry.getKey();
                boolean matched = packageNames.stream().anyMatch(name -> name.equals(key) || name.contains(key));
                if (matched) {
                    return entry.getValue();
                }
            }
            log.warn("No registered handler matched for request type [{}], fallback to default servlet handler",
                    requestClass.getName());
        } catch (Exception e) {
            log.error("Resolve request handler failed for type [{}], fallback to default servlet handler",
                    requestClass.getName(), e);
        }
        return DEFAULT_HANDLER;
    }

    /**
     * 收集类层次（父类 + 接口）的所有包名（原实现接口递归传参错误导致层次收集不完整，已修正）
     *
     * @param aClass 起始类型
     * @param names  包名收集结果
     */
    private static void collectPackageNames(Class<?> aClass, Set<String> names) {
        if (Objects.isNull(aClass)) {
            return;
        }
        Package aPackage = aClass.getPackage();
        if (Objects.nonNull(aPackage)) {
            names.add(aPackage.getName());
        }
        Class<?> superclass = aClass.getSuperclass();
        if (Objects.nonNull(superclass)) {
            collectPackageNames(superclass, names);
        }
        for (Class<?> interfaceClass : aClass.getInterfaces()) {
            collectPackageNames(interfaceClass, names);
        }
    }
}
