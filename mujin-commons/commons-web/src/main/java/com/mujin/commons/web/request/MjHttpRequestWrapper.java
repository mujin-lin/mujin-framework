package com.mujin.commons.web.request;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.collection.IteratorEnumeration;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.StrUtil;
import com.mujin.commons.lang.RegexUtils;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import lombok.Getter;
import org.apache.tomcat.util.http.FastHttpDateFormat;
import org.springframework.util.StreamUtils;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 请求对象的封装
 *
 * @author mujin
 * @date 2025/11/23
 */
public class MjHttpRequestWrapper extends HttpServletRequestWrapper {

    /**
     * 默认 body 缓存阈值：10MB（超过该大小的请求不缓存 body，避免大文件/大报文撑爆堆内存）
     */
    public static final int DEFAULT_MAX_CACHED_BODY_SIZE = 10 * 1024 * 1024;

    /**
     * 请求体（{@link #bodyCached} 为 false 时为 null）
     */
    private final byte[] body;
    /**
     * 是否已缓存 body（超阈值请求不缓存，getInputStream 透传原始流）
     * -- GETTER --
     *  body 是否已缓存（false 表示请求超过缓存阈值，可重复读能力不可用）
     *
     */
    @Getter
    private final boolean bodyCached;
    /**
     * 请求头
     */
    private final Map<String, List<String>> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    public MjHttpRequestWrapper(HttpServletRequest request) throws IOException {
        this(request, DEFAULT_MAX_CACHED_BODY_SIZE);
    }

    public MjHttpRequestWrapper(HttpServletRequest request, int maxCachedBodySize) throws IOException {
        super(request);
        long contentLength = request.getContentLengthLong();
        // 已知长度超阈值或长度未知（chunked 流式上传，长度不可信）均不缓存：
        // 防止大报文撑爆堆内存；可重复读能力降级，但业务通过透流的原始流读取不受影响
        if (contentLength < 0 || contentLength > maxCachedBodySize) {
            this.body = null;
            this.bodyCached = false;
        } else {
            this.body = StreamUtils.copyToByteArray(request.getInputStream());
            this.bodyCached = true;
        }
        this.initHeader(request);

    }

    /**
     * 创建对象的时候读取 header
     *
     * @param request the request
     * @date 2025/11/23
     */
    private void initHeader(HttpServletRequest request) {
        // 读取 header
        Enumeration<String> headerNames = request.getHeaderNames();
        while (headerNames.hasMoreElements()) {
            String headerName = headerNames.nextElement();
            Enumeration<String> requestHeaders = request.getHeaders(headerName);
            List<String> headerValues = this.headers.get(headerName);
            if (CollectionUtil.isEmpty(headerValues)) {
                headerValues = new ArrayList<>();
                this.headers.put(headerName, headerValues);
            }
            // 添加 header
            while (requestHeaders.hasMoreElements()) {
                String requestHeader = requestHeaders.nextElement();
                headerValues.add(requestHeader);
            }
        }
    }

    /**
     * 获取 body 字符串形式（未缓存 body 的超大请求返回空串）
     *
     * @return String
     * @date 2025/11/23
     */
    public String getBodyJsonStr() {
        if (!this.bodyCached) {
            return StrUtil.EMPTY;
        }
        return new String(this.body, StandardCharsets.UTF_8);
    }

    /**
     * 添加 header
     *
     * @param name   header 名
     * @param values header 值集合
     * @date 2025/11/23
     */
    public void addHeader(String name, String... values) {
        if (ArrayUtil.isEmpty(values)) {
            return;
        }
        List<String> headerValues = this.headers.get(name);
        if (CollectionUtil.isEmpty(headerValues)) {
            headerValues = new ArrayList<>();
            this.headers.put(name, headerValues);
        }
        headerValues.addAll(CollectionUtil.newArrayList(values));

    }

    /**
     * 获取真实的 request
     *
     * @return HttpServletRequest
     * @date 2025/12/10
     */
    public ServletRequest getHttpServletRequest() {
        return super.getRequest();
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        List<String> headerValues = this.headers.get(name);
        if (CollectionUtil.isEmpty(headerValues)) {
            return new IteratorEnumeration<>(Collections.emptyIterator());
        }
        return new IteratorEnumeration<>(headerValues.iterator());
    }

    @Override
    public String getHeader(String name) {
        List<String> headerValues = this.headers.get(name);
        if (Objects.isNull(headerValues)) {
            return super.getHeader(name);
        }
        if (CollectionUtil.isEmpty(headerValues)) {
            return StrUtil.EMPTY;
        }
        return headerValues.getFirst();
    }

    @Override
    public int getIntHeader(String name) {
        String value = this.getHeader(name);
        if (Objects.isNull(value)) {
            return -1;
        }
        if (!RegexUtils.isNumber(value)) {
            return -1;
        }
        return Integer.parseInt(value);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
        Iterator<String> iterator = this.headers.keySet().stream().filter(Objects::nonNull).iterator();
        return new IteratorEnumeration<>(iterator);
    }

    @Override
    public long getDateHeader(String name) {
        String value = getHeader(name);
        if (value == null) {
            return -1L;
        }
        // Attempt to convert the date header in a variety of formats
        long result = FastHttpDateFormat.parseDate(value);
        if (result != (-1L)) {
            return result;
        }
        throw new IllegalArgumentException(value);
    }

    /**
     * 获取请求内容
     *
     * @return BufferedReader
     * @throws IOException I/O 异常
     */
    @Override
    public BufferedReader getReader() throws IOException {
        return new BufferedReader(new InputStreamReader(getInputStream()));
    }

    /**
     * 返回请求内容字节流：已缓存 body 时返回可重复读流（符合 Servlet 规范的
     * isFinished/isReady 语义）；未缓存（超阈值）时透传原始流
     *
     * @return ServletInputStream
     */
    @Override
    public ServletInputStream getInputStream() {
        if (!this.bodyCached) {
            try {
                return super.getInputStream();
            } catch (IOException e) {
                // 保持与缓存模式一致的无受检异常签名
                throw new UncheckedIOException(e);
            }
        }

        return new ServletInputStream() {

            private ByteArrayInputStream buffer = new ByteArrayInputStream(body);

            private boolean closed = false;


            @Override
            public int read() throws IOException {
                return this.buffer.read();
            }

            @Override
            public boolean isFinished() {
                return this.closed || this.buffer.available() == 0;
            }

            @Override
            public boolean isReady() {
                // 阻塞式流，始终就绪（原实现恒返回 false 违反 Servlet 规范）
                return true;
            }

            @Override
            public void setReadListener(ReadListener arg0) {

            }

            @Override
            public void close() throws IOException {
                super.close();
                this.closed = true;
                this.buffer.close();
                this.buffer = null;
            }

        };

    }
}
