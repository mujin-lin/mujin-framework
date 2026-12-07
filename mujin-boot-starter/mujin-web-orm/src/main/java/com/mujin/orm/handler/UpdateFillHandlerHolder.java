package com.mujin.orm.handler;


import cn.hutool.core.util.StrUtil;
import com.mujin.commons.lang.exception.FrameworkException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 更新自动填充处理器的静态持有器
 * <p>
 * {@code OrmAutoConfiguration} 在构建 MetaObjectHandler 时把排序后的
 * {@link UpdateFillColumnHandler} 发布到这里，并按 {@link UpdateFillColumnHandler#getFillColumnName()}
 * 建立 填充属性名 -> 处理器列表 的索引（同一属性多个处理器时保持 getUpdateFillOrder 顺序），
 * 供没有 Spring 上下文的静态工具类（如 {@code UpdateWrapperGenUtils}）按属性名 O(1) 查找，
 * 只调用与实体填充列匹配的处理器并实时取值，避免全量遍历所有处理器。
 *
 * @author mujin
 * @date 2026/12/4
 */
public final class UpdateFillHandlerHolder {

    /**
     * 填充属性名 -> 该属性的处理器列表（已按 getUpdateFillOrder 排序），默认空索引
     */
    private static volatile Map<String, List<UpdateFillColumnHandler>> updateHandlersByColumn = Map.of();

    private UpdateFillHandlerHolder() {
    }

    /**
     * 发布更新填充处理器并建立按属性名的索引（由自动配置类在容器启动时调用）
     *
     * @param handlers 已排序的更新填充处理器，为 null 或空时按空索引处理
     * @throws FrameworkException 处理器未提供填充属性名（getFillColumnName 为空白）时抛出
     */
    public static void initUpdateHandlers(List<UpdateFillColumnHandler> handlers) {
        if (handlers == null || handlers.isEmpty()) {
            updateHandlersByColumn = Map.of();
            return;
        }
        Map<String, List<UpdateFillColumnHandler>> index = new LinkedHashMap<>();
        for (UpdateFillColumnHandler handler : handlers) {
            String columnName = handler.getFillColumnName();
            if (StrUtil.isBlank(columnName)) {
                throw new FrameworkException(String.format(
                        "Failed to register update fill handler [%s]: getFillColumnName() must not be blank",
                        handler.getClass().getName()));
            }
            index.computeIfAbsent(columnName, key -> new ArrayList<>()).add(handler);
        }
        Map<String, List<UpdateFillColumnHandler>> immutableIndex = new LinkedHashMap<>();
        index.forEach((key, value) -> immutableIndex.put(key, List.copyOf(value)));
        updateHandlersByColumn = Map.copyOf(immutableIndex);
    }

    /**
     * 索引是否为空（没有已发布的更新填充处理器）
     *
     * @return true 空索引，false 存在已发布的处理器
     */
    public static boolean isEmpty() {
        return updateHandlersByColumn.isEmpty();
    }

    /**
     * 按填充属性名 O(1) 查找处理器列表，未发布或该属性无处理器时返回空列表
     *
     * @param fillColumnName 填充的实体属性名
     * @return 该属性对应的处理器列表（保持 getUpdateFillOrder 排序）
     */
    public static List<UpdateFillColumnHandler> updateHandlers(String fillColumnName) {
        return updateHandlersByColumn.getOrDefault(fillColumnName, List.of());
    }
}
