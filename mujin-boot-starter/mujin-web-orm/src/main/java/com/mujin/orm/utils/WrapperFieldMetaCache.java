package com.mujin.orm.utils;


import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.annotation.TableField;
import com.mujin.commons.lang.constants.BaseDataTypeConstants;
import com.mujin.commons.mybatis.annotations.SearchColumn;
import com.mujin.commons.mybatis.annotations.SearchColumnGroup;
import com.mujin.commons.mybatis.annotations.UpdateColumn;
import com.mujin.commons.web.constants.ReflectConstants;
import lombok.extern.slf4j.Slf4j;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 字段元数据缓存层：{@link QueryWrapperGenUtils} 与 {@link UpdateWrapperGenUtils} 共用的反射元数据解析与缓存
 * <p>
 * 每个 Class 只沿继承链反射解析一次（到 Object 为止），同时产出查询与更新两个视图，
 * 因此同一个类上同时标注 {@link SearchColumn} 与 {@link UpdateColumn} 时也只解析一次，两个工具类各取所需：
 * <ul>
 *     <li>查询视图 {@link ClassMeta#searchable()}：参与判定优先级为
 *     {@code @TableField(exist)} > {@code @SearchColumnGroup(value 非空)} > {@code @SearchColumn(exist)} > 非 static/final，
 *     且仅基本数据类型与 String 参与；</li>
 *     <li>更新视图 {@link ClassMeta#updatable()}：仅抽取标注 {@link UpdateColumn} 的字段。</li>
 * </ul>
 * getter 调用统一使用 {@link MethodHandle}：访问检查在 unreflect 时一次性完成，
 * 后续调用没有 {@code Method.invoke} 逐次访问检查与参数适配的开销，热路径上更易被 JIT 内联；
 * handle 创建成本较高，由本缓存按 Class 摊销。
 *
 * @author mujin
 * @date 2026/12/4
 */
@Slf4j
final class WrapperFieldMetaCache {

    /**
     * 参与自动建查询条件的标量类型 simpleName（HashSet 保证 O(1) 判定）
     */
    private static final Set<String> SEARCHABLE_TYPES;

    static {
        Set<String> types = new HashSet<>(BaseDataTypeConstants.getDataTypeList());
        types.add(ReflectConstants.STRING_SIMPLE_NAME);
        SEARCHABLE_TYPES = Set.copyOf(types);
    }

    /**
     * Class -> 解析后的双视图元数据；computeIfAbsent 保证同一 Class 只反射解析一次
     */
    private static final Map<Class<?>, ClassMeta> CLASS_META_CACHE = new ConcurrentHashMap<>();

    private WrapperFieldMetaCache() {
    }

    /**
     * 单个 Class 的解析结果：查询视图 + 更新视图，同一类上两种注解共存时共享同一次反射解析
     *
     * @param searchable 查询视图（供 {@link QueryWrapperGenUtils} 回退分支使用）
     * @param updatable  更新视图（供 {@link UpdateWrapperGenUtils} 使用）
     */
    record ClassMeta(List<SearchMeta> searchable, List<UpdateMeta> updatable) {
    }

    /**
     * 查询字段元数据
     *
     * @param getter   字段 getter 的 MethodHandle（访问检查已在 unreflect 时完成）
     * @param columns  数据库列名列表：组查询为多列（@SearchColumnGroup.value），
     *                 单列场景为 size=1 列表（@TableField.value > @SearchColumn.value > 驼峰转下划线）
     * @param logic    多列逻辑关系，组查询取 @SearchColumnGroup.logic，单列场景为 null
     * @param like     是否模糊查询（true 生成 like，false 生成 eq）
     * @param isString 字段是否为字符串类型（用于空值判定）
     */
    record SearchMeta(MethodHandle getter, List<String> columns, SearchColumnGroup.Logic logic, boolean like,
                      boolean isString) {
    }

    /**
     * 更新字段元数据
     *
     * @param getter         字段 getter 的 MethodHandle（访问检查已在 unreflect 时完成）
     * @param column         数据库列名（@UpdateColumn.value > 驼峰转下划线）
     * @param isString       字段是否为字符串类型（用于空值判定）
     * @param whereCondition 是否作为 update 的 where 条件
     */
    record UpdateMeta(MethodHandle getter, String column, boolean isString, boolean whereCondition) {
    }

    /**
     * 获取指定 Class 的双视图元数据，按 Class 缓存，重复构建不重复反射
     *
     * @param clazz 实体 / 搜索模板 / 更新参数对象的 Class
     * @return 查询视图与更新视图的元数据
     */
    static ClassMeta resolve(Class<?> clazz) {
        return CLASS_META_CACHE.computeIfAbsent(clazz, WrapperFieldMetaCache::buildClassMeta);
    }

    /**
     * 反射调用 getter 取值，调用失败（内部异常等）时记录 debug 日志并返回 null；Error 直接抛出不做吞噬
     *
     * @param getter 字段 getter 的 MethodHandle
     * @param target 目标对象
     * @return 字段值，调用失败时返回 null
     */
    static Object invokeGetter(MethodHandle getter, Object target) {
        try {
            return getter.invoke(target);
        } catch (Error e) {
            throw e;
        } catch (Throwable e) {
            log.debug("invoke getter failed: {}", getter, e);
            return null;
        }
    }

    /**
     * 空值判定：String 走空白判断，其他类型仅判 null
     *
     * @param value    对象中获取到的字段值
     * @param isString 当前属性是否为字符串类型
     * @return 当前获取出来的值是否为空
     */
    static boolean isEmptyValue(Object value, boolean isString) {
        if (value == null) {
            return true;
        }
        return isString && StrUtil.isBlank(value.toString());
    }

    /**
     * 是否模糊查询：根据字段类型匹配注解传递的查询类型——
     * 字符串默认模糊（{@link SearchColumn#stringLike()}），基本数据类型默认等于（{@link SearchColumn#basicLike()}）
     *
     * @param searchColumn 查询列注解，可为 null
     * @param isString     查询列是否为字符串
     * @return 当前查询列查询时为精准匹配还是模糊匹配
     */
    static boolean isFuzzy(SearchColumn searchColumn, boolean isString) {
        if (isString) {
            return searchColumn == null || searchColumn.stringLike();
        }
        return searchColumn != null && searchColumn.basicLike();
    }

    /**
     * 反射解析类的字段元数据：沿继承链向上扫描到 Object 为止，
     * 一个字段可同时进入查询视图与更新视图（同一类上 @SearchColumn 与 @UpdateColumn 共存场景）
     *
     * @param clazz 待解析的 Class
     * @return 查询视图与更新视图的元数据
     */
    private static ClassMeta buildClassMeta(Class<?> clazz) {
        List<SearchMeta> searchable = new ArrayList<>();
        List<UpdateMeta> updatable = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                boolean search = isSearchable(field)
                        && SEARCHABLE_TYPES.contains(field.getType().getSimpleName());
                UpdateColumn updateColumn = field.getAnnotation(UpdateColumn.class);
                if (!search && updateColumn == null) {
                    continue;
                }
                MethodHandle getter = findGetterHandle(field.getName(), c, clazz);
                if (getter == null) {
                    continue;
                }
                boolean isString = field.getType() == String.class;
                if (search) {
                    SearchColumnGroup group = field.getAnnotation(SearchColumnGroup.class);
                    if (group != null && group.value().length > 0) {
                        searchable.add(new SearchMeta(getter, List.of(group.value()), group.logic(),
                                group.like(), isString));
                    } else {
                        searchable.add(new SearchMeta(getter, List.of(resolveSearchColumn(field)), null,
                                isFuzzy(field.getAnnotation(SearchColumn.class), isString), isString));
                    }
                }
                if (updateColumn != null) {
                    updatable.add(new UpdateMeta(getter, resolveUpdateColumn(field, updateColumn),
                            isString, updateColumn.whereCondition()));
                }
            }
        }
        return new ClassMeta(List.copyOf(searchable), List.copyOf(updatable));
    }

    /**
     * 字段是否参与查询建条件（忽略 static/final 及注解标记不存在的字段）。
     * 优先级：{@code @TableField(exist)} > {@code @SearchColumnGroup(value 非空)} > {@code @SearchColumn(exist)} > 非 static/final；
     * 组注解 value 非空时直接视为可搜索，不再受 {@code @SearchColumn(exist=false)} 影响
     *
     * @param field 反射字段
     * @return true 参与构造查询条件，false 跳过
     */
    private static boolean isSearchable(Field field) {
        TableField tableField = field.getAnnotation(TableField.class);
        if (tableField != null) {
            return tableField.exist();
        }
        SearchColumnGroup group = field.getAnnotation(SearchColumnGroup.class);
        if (group != null && group.value().length > 0) {
            return true;
        }
        SearchColumn searchColumn = field.getAnnotation(SearchColumn.class);
        if (searchColumn != null) {
            return searchColumn.exist();
        }
        int modifiers = field.getModifiers();
        return !(Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers));
    }

    /**
     * 查询列名解析：优先级：{@code @TableField.value} > {@code @SearchColumn.value} > 字段名驼峰转下划线
     *
     * @param field 反射字段
     * @return 数据库列名
     */
    private static String resolveSearchColumn(Field field) {
        TableField tableField = field.getAnnotation(TableField.class);
        if (tableField != null && StrUtil.isNotBlank(tableField.value())) {
            return tableField.value();
        }
        SearchColumn searchColumn = field.getAnnotation(SearchColumn.class);
        if (searchColumn != null && StrUtil.isNotBlank(searchColumn.value())) {
            return searchColumn.value();
        }
        return StrUtil.toUnderlineCase(field.getName());
    }

    /**
     * 更新列名解析：优先级：{@link UpdateColumn#value()} > 字段名驼峰转下划线
     *
     * @param field        反射字段
     * @param updateColumn 字段上的更新列注解
     * @return 数据库列名
     */
    private static String resolveUpdateColumn(Field field, UpdateColumn updateColumn) {
        if (StrUtil.isNotBlank(updateColumn.value())) {
            return updateColumn.value();
        }
        return StrUtil.toUnderlineCase(field.getName());
    }

    /**
     * 查找字段对应的 getter 并转成 MethodHandle：先在声明类上找，找不到再回退到原始子类上找
     * （兼容父类字段、子类重写场景）。
     * <p>
     * 不调用 {@code Method.setAccessible(true)}（它会篡改共享 Method 对象的 accessible 标志，
     * 且在 JPMS 命名模块下会抛 InaccessibleObjectException）；改用
     * {@link MethodHandles#privateLookupIn(Class, MethodHandles.Lookup)} 向方法声明类借用
     * 私有访问权限的 Lookup，由 Lookup 携带访问权，访问检查只在 unreflect 时发生一次
     *
     * @param fieldName 字段名
     * @param declared  字段的声明类
     * @param origin    原始 Class
     * @return getter 的 MethodHandle，找不到或转换失败时返回 null
     */
    private static MethodHandle findGetterHandle(String fieldName, Class<?> declared, Class<?> origin) {
        String name = StrUtil.genGetter(fieldName);
        Method method = findGetterMethod(name, declared, origin);
        if (method == null) {
            return null;
        }
        try {
            MethodHandles.Lookup lookup =
                    MethodHandles.privateLookupIn(method.getDeclaringClass(), MethodHandles.lookup());
            return lookup.unreflect(method);
        } catch (IllegalAccessException | SecurityException e) {
            log.debug("unreflect getter failed: {}", name, e);
            return null;
        }
    }

    /**
     * 查找 getter 方法：先在声明类上找，找不到再回退到原始子类上找
     *
     * @param name     getter 方法名
     * @param declared 字段的声明类
     * @param origin   原始 Class
     * @return getter 方法，找不到时返回 null
     */
    private static Method findGetterMethod(String name, Class<?> declared, Class<?> origin) {
        try {
            return declared.getMethod(name);
        } catch (NoSuchMethodException e) {
            try {
                return origin.getMethod(name);
            } catch (NoSuchMethodException ignore) {
                log.debug("getter not found: {}", name);
                return null;
            }
        }
    }
}
