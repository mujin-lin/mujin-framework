package com.mujin.commons.web.filter;


import cn.hutool.core.util.StrUtil;
import com.mujin.commons.web.configuration.RequestInfoPrintProperties;
import com.mujin.commons.web.constants.RequestConstants;
import com.mujin.commons.web.request.MjHttpRequestWrapper;
import com.mujin.commons.web.utils.RequestHeaderFactory;
import com.mujin.commons.web.utils.TokenUtil;
import jakarta.annotation.Nonnull;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Locale;

/**
 * 请求信息打印过滤器：按 {@link RequestInfoPrintProperties} 配置开关打印请求上下文
 * <p>
 * 输出为单行 INFO 日志（logger 为本类），字段间以 {@code |} 分隔，便于日志采集与检索：
 * {@code uri=xxx | ip=xxx | os=xxx | source=xxx | browser=xxx | param=xxx | body=xxx}
 * <p>
 * 行为说明：
 * <ul>
 *     <li>全部开关关闭时直接跳过（一次布尔判断的开销，无字符串构建）</li>
 *     <li>body 打印依赖可重复读能力：请求已被 {@link MjHttpRequestWrapper} 包装时直接复用其缓存；
 *     否则由本过滤器包装后传递（body 可重复读，Controller 读取不受影响）</li>
 *     <li>multipart（文件上传）请求跳过 body 打印（读流无意义且可能超大），其余信息照常输出</li>
 *     <li>body / param 超长时截断，防止大报文刷爆日志</li>
 * </ul>
 *
 * @author mujin
 * @date 2026-12-02
 */
@Slf4j
public class RequestInfoPrintFilter extends OncePerRequestFilter {

    /**
     * 单个字段输出长度上限（字符），防止大报文刷爆日志
     */
    private static final int MAX_FIELD_LENGTH = 2048;

    /**
     * 截断标记
     */
    private static final String TRUNCATED_SUFFIX = "...(truncated)";

    /**
     * 请求信息打印配置
     */
    private final RequestInfoPrintProperties properties;

    public RequestInfoPrintFilter(RequestInfoPrintProperties properties) {
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(@Nonnull HttpServletRequest request) {
        // 全部开关关闭时直接跳过
        return !(properties.isPrintUri() || properties.isPrintRequestIp() || properties.isPrintRequestOs()
                || properties.isPrintRequestSource() || properties.isPrintRequestBrowser()
                || properties.isPrintRequestParam() || properties.isPrintRequestBody());
    }

    @Override
    protected void doFilterInternal(@Nonnull HttpServletRequest request, @Nonnull HttpServletResponse response, @Nonnull FilterChain filterChain)
            throws ServletException, IOException {
        // body 打印需要可重复读：优先复用已有 wrapper，否则自行包装后传递
        HttpServletRequest delegate = request;
        MjHttpRequestWrapper wrapper = null;
        if (properties.isPrintRequestBody()) {
            if (request instanceof MjHttpRequestWrapper existing && existing.isBodyCached()) {
                wrapper = existing;
            } else if (request instanceof MjHttpRequestWrapper) {
                // 已有 wrapper 但 body 未缓存（超大/流式请求）：跳过 body 打印
                wrapper = null;
            } else if (!isMultipart(request)) {
                wrapper = new MjHttpRequestWrapper(request);
                delegate = wrapper;
                if (!wrapper.isBodyCached()) {
                    // 包装后发现不可缓存（chunked/超大）：不使用缓存视图打印 body
                    wrapper = null;
                }
            }
        }

        try {
            if (log.isInfoEnabled()) {
                log.info(buildLogMessage(request, wrapper));
            }
        } catch (Exception e) {
            // 打印失败不影响请求主流程
            log.debug("Print request info failed, uri: {}", request.getRequestURI(), e);
        }

        filterChain.doFilter(delegate, response);
    }

    /**
     * 构建单行日志内容
     *
     * @param request 请求对象（原始 request）
     * @param wrapper 可重复读包装（未启用 body 打印或 multipart 时为 null）
     * @return String 日志内容
     */
    private String buildLogMessage(HttpServletRequest request, MjHttpRequestWrapper wrapper) {
        StringBuilder sb = new StringBuilder(128);
        if (properties.isPrintUri()) {
            appendField(sb, "uri", request.getMethod() + " " + request.getRequestURI());
        }
        if (properties.isPrintRequestIp()) {
            appendField(sb, "ip", RequestHeaderFactory.getIp(request));
        }
        if (properties.isPrintRequestOs()) {
            appendField(sb, "os", resolveOs(request.getHeader(RequestConstants.USER_AGENT)));
        }
        if (properties.isPrintRequestSource()) {
            appendField(sb, "source", TokenUtil.getRequestSource(request));
        }
        if (properties.isPrintRequestBrowser()) {
            appendField(sb, "browser", resolveBrowser(request.getHeader(RequestConstants.USER_AGENT)));
        }
        if (properties.isPrintRequestParam()) {
            appendField(sb, "param", truncate(request.getQueryString()));
        }
        if (properties.isPrintRequestBody()) {
            // multipart / 超大 / chunked 请求无 body 缓存，打印跳过标记与空 body 区分
            String body = wrapper == null ? "(skipped: multipart, too large or streaming)"
                    : truncate(wrapper.getBodyJsonStr());
            appendField(sb, "body", body);
        }
        return sb.toString();
    }

    /**
     * 追加一个字段（空值跳过）
     *
     * @param sb    拼接目标
     * @param name  字段名
     * @param value 字段值
     */
    private void appendField(StringBuilder sb, String name, String value) {
        if (!sb.isEmpty()) {
            sb.append(" | ");
        }
        sb.append(name).append('=').append(value == null ? StrUtil.EMPTY : value);
    }

    /**
     * 是否 multipart（文件上传）请求
     *
     * @param request 请求对象
     * @return boolean
     */
    private boolean isMultipart(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    /**
     * 从 User-Agent 解析操作系统（轻量判定，仅供日志参考）
     *
     * @param userAgent User-Agent 头
     * @return String 未知时返回 "unknown"
     */
    private String resolveOs(String userAgent) {
        if (StrUtil.isBlank(userAgent)) {
            return "unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("windows")) {
            return "Windows";
        }
        if (ua.contains("mac os") || ua.contains("macintosh")) {
            return "macOS";
        }
        if (ua.contains("iphone") || ua.contains("ipad")) {
            return "iOS";
        }
        if (ua.contains("android")) {
            return "Android";
        }
        if (ua.contains("linux")) {
            return "Linux";
        }
        return "unknown";
    }

    /**
     * 从 User-Agent 解析浏览器（轻量判定，仅供日志参考；
     * 判定顺序敏感：Edge/OPR 内核串包含 Chrome，需先于 Chrome 判定）
     *
     * @param userAgent User-Agent 头
     * @return String 未知时返回 "unknown"
     */
    private String resolveBrowser(String userAgent) {
        if (StrUtil.isBlank(userAgent)) {
            return "unknown";
        }
        String ua = userAgent.toLowerCase(Locale.ROOT);
        if (ua.contains("edg/")) {
            return "Edge";
        }
        if (ua.contains("opr/") || ua.contains("opera")) {
            return "Opera";
        }
        if (ua.contains("chrome")) {
            return "Chrome";
        }
        if (ua.contains("firefox")) {
            return "Firefox";
        }
        if (ua.contains("safari")) {
            return "Safari";
        }
        return "unknown";
    }

    /**
     * 超长截断
     *
     * @param value 原始值
     * @return String 未超长原样返回，超长截断并追加标记
     */
    private String truncate(String value) {
        if (value == null || value.length() <= MAX_FIELD_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_FIELD_LENGTH) + TRUNCATED_SUFFIX;
    }
}
