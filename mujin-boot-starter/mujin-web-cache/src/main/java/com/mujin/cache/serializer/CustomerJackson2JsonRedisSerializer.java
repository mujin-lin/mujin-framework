package com.mujin.cache.serializer;


import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.type.TypeFactory;
import com.mujin.commons.lang.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

import java.nio.charset.StandardCharsets;

/**
 * Redis 使用 jackson 序列化
 * <p>
 * 纯 JSON 序列化，无 {@code @class} 字段，反序列化与类全名无关（按构造时声明的类型还原）。
 * 兼容 Spring Cache 的 null 值哨兵（{@code NullValue}）：
 * 序列化为字面量 {@code null}，反序列化时还原为哨兵实例（运行时反射获取，
 * 不同 Spring Data Redis 版本该类的可见性有差异），交由 RedisCache 转换为 null。
 *
 * @author chenglin.wu
 */
@Slf4j
@SuppressWarnings("unused")
public class CustomerJackson2JsonRedisSerializer<T> implements RedisSerializer<T> {

    /**
     * null 值的字面量标记
     */
    private static final String NULL_LITERAL = "null";

    /**
     * Spring Data Redis null 值哨兵类的类名
     */
    private static final String NULL_VALUE_CLASS_NAME = "org.springframework.data.redis.cache.NullValue";

    /**
     * null 值哨兵实例（运行时反射获取，获取失败时为 null，反序列化时回退为普通 null）
     */
    private static final Object NULL_VALUE_SENTINEL = resolveNullValueSentinel();

    /**
     * 需要序列化的对象
     */
    private final Class<T> clazz;


    public CustomerJackson2JsonRedisSerializer(Class<T> clazz) {
        super();
        this.clazz = clazz;
    }

    @Override
    public byte[] serialize(T t) {
        // 允许缓存 null 值时，RedisCache 传入 null 哨兵对象，序列化为 null 字面量
        if (t == null || isNullValueSentinel(t)) {
            return NULL_LITERAL.getBytes(StandardCharsets.UTF_8);
        }
        String str = JsonUtil.toJson(t);
        return str.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    @SuppressWarnings("unchecked")
    public T deserialize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        String json = new String(bytes, StandardCharsets.UTF_8);
        // 还原 null 值哨兵，交由 RedisCache 转换为 null；哨兵不可用时回退为普通 null（语义一致）
        if (NULL_LITERAL.equals(json)) {
            return (T) NULL_VALUE_SENTINEL;
        }
        try {
            return JsonUtil.toObject(json, clazz);
        } catch (Exception e) {
            log.debug("Failed to deserialize object:", e);
            throw new SerializationException("Failed to deserialize object");
        }
    }

    protected JavaType getJavaType(Class<?> clazz) {
        return TypeFactory.defaultInstance().constructType(clazz);
    }

    /**
     * 运行时反射获取 Spring Data Redis 的 null 值哨兵实例
     *
     * @return Object 哨兵实例，获取失败时返回 null
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private static Object resolveNullValueSentinel() {
        try {
            Class<?> nullValueType = Class.forName(NULL_VALUE_CLASS_NAME);
            return nullValueType.getField("INSTANCE").get(null);
        } catch (ReflectiveOperationException e) {
            log.debug("Failed to obtain the Redis null-value sentinel instance, null cache values will be treated as plain null", e);
            return null;
        }
    }

    /**
     * 判断待序列化对象是否为 null 值哨兵
     *
     * @param value 待序列化对象
     * @return boolean true 表示是哨兵
     * @author chenglin.wu
     * @date 2026-12-01
     */
    private static boolean isNullValueSentinel(Object value) {
        return NULL_VALUE_SENTINEL != null && NULL_VALUE_SENTINEL.equals(value)
                || NULL_VALUE_CLASS_NAME.equals(value.getClass().getName());
    }
}
