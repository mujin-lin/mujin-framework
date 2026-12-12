package com.mujin.orm.utils;


import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.Update;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
 * 对调用方手工构建的 wrapper，可用 {@link #appendUpdateAutoFill(UpdateWrapper, Class)} /
 * {@link #appendUpdateAutoFill(LambdaUpdateWrapper, Class)} 追加填充：解析 {@code getSqlSet()}
 * 识别已显式 set 的列并跳过不覆盖，同样要求存在 where 条件，否则抛出异常。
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
     * set 片段首列名的匹配模式：兼容反引号 / 双引号 / 中括号包裹与表别名前缀（如 `t`.`name`、name =）
     */
    private static final Pattern SET_COLUMN_PATTERN =
            Pattern.compile("^\\s*[`\"\\[]?([\\w.`\"\\]]+?)\\s*[`\"\\]]?\\s*=");

    /**
     * 向调用方手工构建的 UpdateWrapper 追加 update 自动填充列，不覆盖其已有数据。
     * <p>
     * 解析 {@code wrapper.getSqlSet()} 识别已显式 set 的列（含 {@code setSql} 片段的前导 列名=），
     * 这些列跳过不填充；其余实体填充列逐次调用 {@link UpdateFillColumnHandler} 实时取值，
     * 经 {@code setSql("列名={0}", value)} 参数化写入（生成的 SQL 片段与 {@code set()} 完全等价）。
     * 填充前先校验 where 条件：无任何 where 条件时直接抛出异常且 wrapper 保持原样，防全表更新。
     *
     * @param wrapper     调用方已构建的 UpdateWrapper（必须已含 where 条件）
     * @param entityClass 实体 Class，用于解析需要 update 自动填充的列
     * @param <T>         实体类型
     * @return 原 wrapper（支持链式调用）
     * @throws FrameworkException wrapper / entityClass 为 null、wrapper 没有任何 where 条件、
     *                            或实体未在 MyBatis-Plus 注册时抛出
     */
    public static <T> UpdateWrapper<T> appendUpdateAutoFill(UpdateWrapper<T> wrapper, Class<T> entityClass) {
        checkWrapper(wrapper, entityClass);
        assertWhereCondition(wrapper);
        appendUpdateAutoFill(wrapper, entityClass, extractManualSetColumns(wrapper.getSqlSet()));
        return wrapper;
    }

    /**
     * 向调用方手工构建的 LambdaUpdateWrapper 追加 update 自动填充列，不覆盖其已有数据。
     * <p>
     * 行为与 {@link #appendUpdateAutoFill(UpdateWrapper, Class)} 一致；
     * 因 {@code LambdaUpdateWrapper} 不支持按字符串列名 set，填充统一走
     * {@code setSql("列名={0}", value)} 参数化写入。
     *
     * @param wrapper     调用方已构建的 LambdaUpdateWrapper（必须已含 where 条件）
     * @param entityClass 实体 Class，用于解析需要 update 自动填充的列
     * @param <T>         实体类型
     * @return 原 wrapper（支持链式调用）
     * @throws FrameworkException wrapper / entityClass 为 null、wrapper 没有任何 where 条件、
     *                            或实体未在 MyBatis-Plus 注册时抛出
     */
    public static <T> LambdaUpdateWrapper<T> appendUpdateAutoFill(LambdaUpdateWrapper<T> wrapper, Class<T> entityClass) {
        checkWrapper(wrapper, entityClass);
        assertWhereCondition(wrapper);
        appendUpdateAutoFill(wrapper, entityClass, extractManualSetColumns(wrapper.getSqlSet()));
        return wrapper;
    }

    /**
     * wrapper / entityClass 非空校验
     *
     * @param wrapper     调用方传入的条件构造器
     * @param entityClass 实体 Class
     */
    private static void checkWrapper(Update<?, ?> wrapper, Class<?> entityClass) {
        if (wrapper == null) {
            throw new FrameworkException("Failed to append update auto fill: wrapper must not be null");
        }
        if (entityClass == null) {
            throw new FrameworkException("Failed to append update auto fill: entityClass must not be null "
                    + "when update auto fill is required");
        }
    }

    /**
     * 从 {@code getSqlSet()} 提取已显式 set 的列名（大小写不敏感）。
     * <p>
     * 按逗号切分后取每个片段的前导 列名=；{@code set()} / {@code setIncrBy()} 生成的片段格式固定可可靠识别，
     * {@code setSql()} 原生 SQL 仅尽力识别前导赋值列，识别不到的片段不阻塞其余列的填充
     *
     * @param sqlSet wrapper 的 set 片段（逗号拼接），可能为 null
     * @return 已显式 set 的列名集合（去反引号 / 引号 / 中括号与表别名前缀）
     */
    private static Set<String> extractManualSetColumns(String sqlSet) {
        Set<String> columns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (sqlSet == null || sqlSet.isEmpty()) {
            return columns;
        }
        for (String entry : sqlSet.split(",")) {
            Matcher matcher = SET_COLUMN_PATTERN.matcher(entry);
            if (matcher.find()) {
                String name = matcher.group(1).replaceAll("[`\"\\[\\]]", "");
                int dot = name.lastIndexOf('.');
                columns.add(dot >= 0 ? name.substring(dot + 1) : name);
            }
        }
        return columns;
    }

    /**
     * wrapper where 条件校验：表达式中没有任何 where 片段时拦截，避免全表更新
     *
     * @param wrapper 条件构造器
     */
    private static void assertWhereCondition(AbstractWrapper<?, ?, ?> wrapper) {
        if (wrapper.getExpression().getNormal().isEmpty()) {
            throw new FrameworkException("Failed to append update auto fill: no where condition found "
                    + "in the given wrapper; refusing to fill because the update statement "
                    + "would become a full-table update");
        }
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
     * 实体填充属性通常远少于处理器总数，避免每次全量遍历所有处理器。
     * <p>
     * 写入统一走 {@code setSql("列名={0}", value)}（{@link Update} 接口方法，UpdateWrapper 与
     * LambdaUpdateWrapper 均支持且值参数化，生成的片段与 {@code set()} 完全等价）；
     * 列名来自 TableInfo 元数据（可信），无注入面
     *
     * @param wrapper          条件构造器
     * @param entityClass      实体 Class
     * @param manualSetColumns 已显式 set 的列名（大小写不敏感），这些列跳过不覆盖
     */
    private static void appendUpdateAutoFill(Update<?, ?> wrapper, Class<?> entityClass,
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
            // 已显式赋值（手动优先，不覆盖）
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
                wrapper.setSql(column + "={0}", fillDto.getFillVal());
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
