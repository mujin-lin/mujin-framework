package com.mujin.orm.utils;


import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableFieldInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.baomidou.mybatisplus.core.toolkit.LambdaUtils;
import com.baomidou.mybatisplus.core.toolkit.support.ColumnCache;
import com.baomidou.mybatisplus.core.toolkit.support.LambdaMeta;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.mujin.commons.mybatis.annotations.SearchColumn;
import com.mujin.commons.mybatis.annotations.SearchColumnGroup;
import com.mujin.commons.web.constants.ReflectConstants;
import com.mujin.orm.dto.PageExtra;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.SystemMetaObject;
import org.apache.ibatis.reflection.property.PropertyNamer;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 实体反射工具类：根据实体 / 搜索模板对象自动构建 MyBatis-Plus {@link QueryWrapper} 查询条件
 * <p>
 * 构建分两条分支：
 * <ul>
 *     <li>【实体分支】source 已被 MP 注册（能取到 {@link TableInfo}）时，直接复用 MP 缓存的字段列表，
 *     列名、exist、逻辑删除均由 MP 处理；</li>
 *     <li>【回退反射分支】source 为未注册的搜索模板 DTO 时，字段元数据的解析与缓存统一由
 *     {@link WrapperFieldMetaCache} 承担（与 {@link UpdateWrapperGenUtils} 共享，同一 Class 只解析一次），
 *     仅基本数据类型与 String 参与建条件。</li>
 * </ul>
 * 匹配规则：字段值非空才生成条件；字符串默认 {@code like} 模糊查询、基本数据类型默认 {@code eq} 等于查询，
 * 可通过 {@link SearchColumn#stringLike()} / {@link SearchColumn#basicLike()} 按字段覆写。
 *
 * @author mujin
 * @date 2025/12/27 10:57
 */
@SuppressWarnings({"unused"})
public final class QueryWrapperGenUtils {

    /**
     * LambdaUtil 获取对应的排序列信息
     */
    private static Map<String, ColumnCache> columnMap = null;
    /**
     * 是否已经缓存
     */
    private static volatile boolean initColumnMap = false;

    private QueryWrapperGenUtils() {
    }

    /**
     * 通过实体 / 搜索对象构建 QueryWrapper（统一入口）。
     * <p>
     * 先按字段值生成等值 / 模糊条件，再追加 extras 中的区间条件；
     * MP 已注册实体走 {@link #buildByTableInfo}，否则走 {@link #buildByReflection}。
     *
     * @param source 实体或搜索模板对象，可为 null
     * @param extras 额外的区间查询条件，可为 null 或空
     * @param <T>    实体类型
     * @return QueryWrapper，source 为 null 时返回空 wrapper
     */
    public static <T> QueryWrapper<T> createPageWrapper2Field(Object source, List<PageExtra> extras) {
        QueryWrapper<T> wrapper = new QueryWrapper<>();
        if (Objects.isNull(source)) {
            return wrapper;
        }
        Class<?> clazz = source.getClass();
        // MP 是否已缓存该实体的元数据：能拿到说明是注册过的实体，直接走 TableInfo；否则回退反射
        TableInfo tableInfo = TableInfoHelper.getTableInfo(clazz);
        if (tableInfo != null) {
            buildByTableInfo(wrapper, tableInfo, source);
            appendRangeConditions(wrapper, extras, tableInfo);
        } else {
            buildByReflection(wrapper, clazz, source);
            appendRangeConditions(wrapper, extras, null);
        }
        return wrapper;
    }

    /**
     * 兼容原单参调用：不追加区间条件，等价于 {@code createPageWrapper2Field(source, null)}
     *
     * @param source 实体或搜索模板对象，可为 null
     * @param <T>    实体类型
     * @return QueryWrapper，source 为 null 时返回空 wrapper
     */
    public static <T> QueryWrapper<T> createPageWrapper2Field(Object source) {
        return createPageWrapper2Field(source, null);
    }

    /**
     * 根据 SerializedLambda 获取出实体类的对应列名
     *
     * @param column 实体类的列 SerializedLambda
     * @param <T>    实体类
     * @return 获取出来的列名
     */
    public static <T> String getColumnName(SFunction<T, ?> column) {
        return getColumnCache(column).getColumn();
    }

    /**
     * 获取 SerializedLambda 对应的列信息，从 lambda 表达式中推测实体类
     * <p>
     * 如果获取不到列信息，那么本次条件组装将会失败
     * <p>
     * 当前传入的 SFunction 必须为实体类调用的
     *
     * @return 列
     */
    private static <T> ColumnCache getColumnCache(SFunction<T, ?> column) {
        LambdaMeta meta = LambdaUtils.extract(column);
        String fieldName = PropertyNamer.methodToProperty(meta.getImplMethodName());
        Class<?> instantiatedClass = meta.getInstantiatedClass();
        tryInitCache(instantiatedClass);
        return getColumnCache(fieldName, instantiatedClass);
    }

    /**
     * 获取当前缓存是否已经初始化
     *
     * @param lambdaClass 推测出来的实体类 Class 对象
     * @date 2026/12/4
     */
    private static void tryInitCache(Class<?> lambdaClass) {
        if (!initColumnMap) {
            columnMap = LambdaUtils.getColumnMap(lambdaClass);
            Assert.notNull(columnMap, "can not find lambda cache for this entity [%s]", lambdaClass.getName());
            initColumnMap = true;
        }
    }

    /**
     * 获取缓存列信息
     *
     * @param fieldName   字段名
     * @param lambdaClass 推测出来的实体类 Class 对象
     * @return mybatis 缓存的列信息 {@link com.baomidou.mybatisplus.core.toolkit.support.ColumnCache}
     */
    private static ColumnCache getColumnCache(String fieldName, Class<?> lambdaClass) {
        ColumnCache columnCache = columnMap.get(LambdaUtils.formatKey(fieldName));
        Assert.notNull(
                columnCache, "can not find lambda cache for this property [%s] of entity [%s]", fieldName,
                lambdaClass.getName());
        return columnCache;
    }

    /**
     * 实体分支：直接复用 MP 已缓存的字段列表，列名 / exist / 逻辑删除全部交由 MP 处理
     *
     * @param wrapper   条件构造器
     * @param tableInfo MP 缓存的实体表元数据
     * @param entity    实体对象，按属性取值作为条件值
     * @param <T>       实体类型
     */
    private static <T> void buildByTableInfo(QueryWrapper<T> wrapper, TableInfo tableInfo, Object entity) {
        MetaObject meta = SystemMetaObject.forObject(entity);
        for (TableFieldInfo tfi : tableInfo.getFieldList()) {
            // 逻辑删除字段由 MP 自动追加条件，这里跳过，避免重复甚至冲突
            if (tfi.isLogicDelete()) {
                continue;
            }
            String property = tfi.getProperty();
            if (StrUtil.isBlank(property) || !meta.hasGetter(property)) {
                continue;
            }
            Object value = meta.getValue(property);
            boolean isString = String.class == tfi.getPropertyType();
            if (WrapperFieldMetaCache.isEmptyValue(value, isString)) {
                continue;
            }
            // 多列关联查询组优先：列名直接使用组注解声明的真实列名，不做属性->列映射
            SearchColumnGroup group = tfi.getField() == null ? null : tfi.getField().getAnnotation(SearchColumnGroup.class);
            if (group != null && group.value().length > 0) {
                appendGroupCondition(wrapper, Arrays.asList(group.value()), group.logic(), group.like(), value);
                continue;
            }
            // 列名直接取 MP 计算好的真实列名（含 @TableField.value / 全局驼峰下划线配置）
            // 查询类型按字段类型匹配 @SearchColumn 传递的开关：字符串看 stringLike，基本数据类型看 basicLike
            if (WrapperFieldMetaCache.isFuzzy(fieldSearchColumn(tfi), isString)) {
                wrapper.like(tfi.getColumn(), value);
            } else {
                wrapper.eq(tfi.getColumn(), value);
            }
        }
    }

    /**
     * 回退分支：非实体（搜索模板 DTO）——MP 未注册 TableInfo，
     * 字段元数据取自共享缓存 {@link WrapperFieldMetaCache} 的查询视图。
     * 多列 OR 组用 {@code wrapper.and(w -> ...)} 包裹为嵌套条件（如 (a like ? or b like ?)），
     * 单列与多列 AND 组均平铺追加（如 a = ? and b = ?）
     *
     * @param wrapper 条件构造器
     * @param clazz   搜索模板对象的 Class
     * @param source  搜索模板对象，按 getter 取值作为条件值
     * @param <T>     实体类型
     */
    private static <T> void buildByReflection(QueryWrapper<T> wrapper, Class<?> clazz, Object source) {
        for (WrapperFieldMetaCache.SearchMeta meta : WrapperFieldMetaCache.resolve(clazz).searchable()) {
            Object value = WrapperFieldMetaCache.invokeGetter(meta.getter(), source);
            if (WrapperFieldMetaCache.isEmptyValue(value, meta.isString())) {
                continue;
            }
            appendGroupCondition(wrapper, meta.columns(), meta.logic(), meta.like(), value);
        }
    }

    /**
     * 按组声明的多列追加查询条件：多列 OR 组用 {@code wrapper.and(w -> ...)} 包裹为嵌套条件
     * （如 (a like ? or b like ?)），单列与多列 AND 组均平铺追加（如 a = ? and b = ?）。
     * 实体分支与反射分支共用同一套组生成逻辑
     *
     * @param wrapper 条件构造器
     * @param columns 真实数据库列名集合（非空）
     * @param logic   多列之间的逻辑关系
     * @param like    true 生成 like 模糊条件，false 生成 eq 等于条件
     * @param value   条件值（已判定非空）
     */
    private static void appendGroupCondition(QueryWrapper<?> wrapper, List<String> columns,
                                             SearchColumnGroup.Logic logic, boolean like, Object value) {
        if (columns.size() > 1 && logic == SearchColumnGroup.Logic.OR) {
            wrapper.and(w -> {
                applyColumnCondition(w, columns.get(0), like, value);
                for (int i = 1; i < columns.size(); i++) {
                    w.or();
                    applyColumnCondition(w, columns.get(i), like, value);
                }
            });
        } else {
            for (String column : columns) {
                applyColumnCondition(wrapper, column, like, value);
            }
        }
    }

    /**
     * 按 like 开关为指定列追加 like / eq 条件
     *
     * @param wrapper 条件构造器
     * @param column  数据库列名
     * @param like    true 生成 like 模糊条件，false 生成 eq 等于条件
     * @param value   条件值（已判定非空）
     */
    private static void applyColumnCondition(QueryWrapper<?> wrapper, String column, boolean like, Object value) {
        if (like) {
            wrapper.like(column, value);
        } else {
            wrapper.eq(column, value);
        }
    }

    /**
     * 区间条件：有 TableInfo 时把属性名映射成真实列名，否则回退驼峰转换。
     * 按 {@link PageExtra#judgmentSection()} 生成 between / gt+lt / ge+lt / gt+le 四种区间
     *
     * @param wrapper   条件构造器
     * @param extras    区间查询条件集合，为 null 或空时直接返回
     * @param tableInfo MP 缓存的实体表元数据，回退分支传 null
     */
    private static void appendRangeConditions(QueryWrapper<?> wrapper, List<PageExtra> extras, TableInfo tableInfo) {
        if (extras == null || extras.isEmpty()) {
            return;
        }
        for (PageExtra extra : extras) {
            String column = resolveRangeColumn(tableInfo, extra.getColumnName());
            switch (extra.judgmentSection()) {
                case ReflectConstants.OPEN_ALL:
                    wrapper.between(column, extra.getBeginValue(), extra.getEndValue());
                    break;
                case ReflectConstants.CLOSE_ALL:
                    wrapper.gt(column, extra.getBeginValue()).lt(column, extra.getEndValue());
                    break;
                case ReflectConstants.CLOSE_LEFT_AND_OPEN_RIGHT:
                    wrapper.ge(column, extra.getBeginValue()).lt(column, extra.getEndValue());
                    break;
                case ReflectConstants.OPEN_LEFT_AND_CLOSE_RIGHT:
                    wrapper.gt(column, extra.getBeginValue()).le(column, extra.getEndValue());
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * 区间列名解析：优先 TableInfo 属性->列名映射，找不到再退回驼峰转下划线
     *
     * @param tableInfo  MP 缓存的实体表元数据，回退分支为 null
     * @param columnName 区间条件传入的列名（可为属性名或真实列名）
     * @return 真实数据库列名
     */
    private static String resolveRangeColumn(TableInfo tableInfo, String columnName) {
        if (tableInfo != null && StrUtil.isNotBlank(columnName)) {
            for (TableFieldInfo tfi : tableInfo.getFieldList()) {
                if (columnName.equalsIgnoreCase(tfi.getProperty())
                        || columnName.equalsIgnoreCase(tfi.getColumn())) {
                    return tfi.getColumn();
                }
            }
        }
        return StrUtil.toUnderlineCase(columnName);
    }

    /**
     * 实体分支：从 TableFieldInfo 对应的反射字段上读取 @SearchColumn，可能为 null
     *
     * @param tfi mybatis-plus 缓存的实体类表数据信息
     * @return SearchColumn 对象
     */
    private static SearchColumn fieldSearchColumn(TableFieldInfo tfi) {
        Field field = tfi.getField();
        return field == null ? null : field.getAnnotation(SearchColumn.class);
    }
}
