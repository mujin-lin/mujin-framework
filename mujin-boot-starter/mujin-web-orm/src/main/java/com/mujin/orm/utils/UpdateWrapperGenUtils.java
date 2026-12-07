package com.mujin.orm.utils;


import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.mujin.commons.lang.exception.FrameworkException;
import com.mujin.commons.mybatis.annotations.UpdateColumn;
import com.mujin.orm.dto.AutoFillDto;
import com.mujin.orm.handler.UpdateFillColumnHandler;
import com.mujin.orm.handler.UpdateFillHandlerHolder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 实体反射工具类：根据更新参数对象自动构建 MyBatis-Plus {@link UpdateWrapper} 更新条件
 * <p>
 * 仅识别 {@link UpdateColumn} 注解进行抽取（不使用 {@code @TableField} / {@code @SearchColumn} 等其他注解），
 * 字段值非空才参与构建：
 * <ul>
 *     <li>{@link UpdateColumn#whereCondition()} 为 true 的字段生成 {@code eq} where 条件；</li>
 *     <li>其余字段生成 {@code set} 更新内容。</li>
 * </ul>
 * 字段元数据的解析与缓存统一由 {@link WrapperFieldMetaCache} 承担（与 {@link QueryWrapperGenUtils} 共享，
 * 同一个类上同时标注 {@code @SearchColumn} 与 {@code @UpdateColumn} 时也只反射解析一次）。
 * <p>
 * 自动填充：{@code mapper.update(null, wrapper)} 不经过 MyBatis-Plus 的 MetaObjectHandler，
 * 使用 {@link #createUpdateWrapper2Field(Object, Class)} 传入实体 Class 后，
 * 会读取实体上 {@code @TableField(fill = UPDATE / INSERT_UPDATE)} 声明的列，
 * 并逐次调用用户注册的 {@link UpdateFillColumnHandler} 实时取值写入 wrapper（每次调用取新鲜值）；
 * source 中已显式赋值的列不会被填充覆盖（与 strictUpdateFill 只填空值的语义一致）。
 * <p>
 * 安全拦截：构建完成后若没有任何 where 条件，直接抛出 {@link FrameworkException}，
 * 防止更新语句退化为全表更新。
 *
 * @author mujin
 * @date 2026/12/4
 */
@SuppressWarnings({"unused"})
public final class UpdateWrapperGenUtils {

    private UpdateWrapperGenUtils() {
    }

    /**
     * 通过更新参数对象构建 UpdateWrapper，不做自动填充。
     *
     * @param source 更新参数对象（字段需标注 {@link UpdateColumn}）
     * @param <T>    实体类型
     * @return UpdateWrapper
     * @throws FrameworkException source 为 null 或解析后没有任何 where 条件时抛出
     */
    public static <T> UpdateWrapper<T> createUpdateWrapper2Field(Object source) {
        checkSource(source);
        UpdateWrapper<T> wrapper = new UpdateWrapper<>();
        int whereCount = fillFromSource(wrapper, source, null);
        assertWhereCondition(whereCount, source.getClass());
        return wrapper;
    }

    /**
     * 通过更新参数对象构建 UpdateWrapper，并基于实体 Class 追加 update 自动填充列。
     * <p>
     * 先按 source 字段值生成 set / where 条件，再读取实体上
     * {@code @TableField(fill = UPDATE / INSERT_UPDATE)} 声明的属性，
     * 逐一调用 {@link UpdateFillHandlerHolder} 中已排序的用户自定义
     * {@link UpdateFillColumnHandler} 实时取值，匹配的列以 {@code set} 写入 wrapper；
     * source 中已显式赋值的列跳过不覆盖。
     *
     * @param source      更新参数对象（字段需标注 {@link UpdateColumn}）
     * @param entityClass 实体 Class，用于解析需要 update 自动填充的列
     * @param <T>         实体类型
     * @return UpdateWrapper
     * @throws FrameworkException source / entityClass 为 null、解析后没有任何 where 条件、
     *                            或实体未在 MyBatis-Plus 注册时抛出
     */
    public static <T> UpdateWrapper<T> createUpdateWrapper2Field(Object source, Class<T> entityClass) {
        checkSource(source);
        if (entityClass == null) {
            throw new FrameworkException("Failed to build UpdateWrapper: entityClass must not be null "
                    + "when update auto fill is required");
        }
        UpdateWrapper<T> wrapper = new UpdateWrapper<>();
        Set<String> manualSetColumns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        int whereCount = fillFromSource(wrapper, source, manualSetColumns);
        assertWhereCondition(whereCount, source.getClass());
        appendUpdateAutoFill(wrapper, entityClass, manualSetColumns);
        return wrapper;
    }

    /**
     * 按 source 字段值生成 set 更新内容与 eq where 条件
     *
     * @param wrapper          条件构造器
     * @param source           更新参数对象
     * @param manualSetColumns 收集被显式 set 的列名（大小写不敏感），不需要收集时传 null
     * @return 实际生成的 where 条件数量
     */
    private static <T> int fillFromSource(UpdateWrapper<T> wrapper, Object source, Set<String> manualSetColumns) {
        int whereCount = 0;
        for (WrapperFieldMetaCache.UpdateMeta meta : WrapperFieldMetaCache.resolve(source.getClass()).updatable()) {
            Object value = WrapperFieldMetaCache.invokeGetter(meta.getter(), source);
            if (WrapperFieldMetaCache.isEmptyValue(value, meta.isString())) {
                continue;
            }
            if (meta.whereCondition()) {
                wrapper.eq(meta.column(), value);
                whereCount++;
            } else {
                wrapper.set(meta.column(), value);
                if (manualSetColumns != null) {
                    manualSetColumns.add(meta.column());
                }
            }
        }
        return whereCount;
    }

    /**
     * 追加 update 自动填充列：按实体的填充属性反查 {@link UpdateFillHandlerHolder} 的
     * 属性名索引（O(1)），只调用匹配的 {@link UpdateFillColumnHandler} 实时取值写入 wrapper；
     * 实体填充属性通常远少于处理器总数，避免每次全量遍历所有处理器
     *
     * @param wrapper          条件构造器
     * @param entityClass      实体 Class
     * @param manualSetColumns source 中已显式 set 的列名（大小写不敏感）
     */
    private static <T> void appendUpdateAutoFill(UpdateWrapper<T> wrapper, Class<T> entityClass,
                                                 Set<String> manualSetColumns) {
        if (UpdateFillHandlerHolder.isEmpty()) {
            return;
        }
        TableInfo tableInfo = TableInfoHelper.getTableInfo(entityClass);
        if (tableInfo == null) {
            throw new FrameworkException(String.format(
                    "Failed to apply update auto fill: entity class [%s] is not registered in MyBatis-Plus "
                            + "(no TableInfo found); make sure it is a mapped entity",
                    entityClass.getName()));
        }
        // 实体上标记了 update 自动填充的属性 -> 真实列名
        Map<String, String> fillPropertyToColumn = new HashMap<>();
        for (TableFieldInfo tfi : tableInfo.getFieldList()) {
            if (tfi.getFieldFill() == FieldFill.UPDATE || tfi.getFieldFill() == FieldFill.INSERT_UPDATE) {
                fillPropertyToColumn.put(tfi.getProperty(), tfi.getColumn());
            }
        }
        if (fillPropertyToColumn.isEmpty()) {
            return;
        }
        for (Map.Entry<String, String> fillEntry : fillPropertyToColumn.entrySet()) {
            String column = fillEntry.getValue();
            // 用户已在 source 中显式赋值（手动优先，不覆盖）
            if (manualSetColumns.contains(column)) {
                continue;
            }
            for (UpdateFillColumnHandler handler : UpdateFillHandlerHolder.updateHandlers(fillEntry.getKey())) {
                AutoFillDto fillDto = handler.updateFill();
                if (fillDto == null) {
                    continue;
                }
                if (fillDto.getFillVal() == null && !fillDto.isNullVal()) {
                    continue;
                }
                wrapper.set(column, fillDto.getFillVal());
            }
        }
    }

    /**
     * source 非空校验：为 null 时没有字段可抽取，必然没有 where 条件，直接拦截
     *
     * @param source 更新参数对象
     */
    private static void checkSource(Object source) {
        if (source == null) {
            throw new FrameworkException("Failed to build UpdateWrapper: source must not be null, "
                    + "otherwise the missing where condition would cause a full-table update");
        }
    }

    /**
     * where 条件数量校验：为 0 时拦截，避免全表更新
     *
     * @param whereCount 实际生成的 where 条件数量
     * @param clazz      更新参数对象的 Class
     */
    private static void assertWhereCondition(int whereCount, Class<?> clazz) {
        if (whereCount == 0) {
            throw new FrameworkException(String.format(
                    "Failed to build UpdateWrapper: no where condition found in [%s]; "
                            + "mark at least one field with @UpdateColumn(whereCondition = true) "
                            + "and ensure its value is non-null",
                    clazz.getName()));
        }
    }
}
