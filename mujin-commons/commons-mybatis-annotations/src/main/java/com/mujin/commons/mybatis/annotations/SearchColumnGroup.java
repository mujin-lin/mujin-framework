package com.mujin.commons.mybatis.annotations;

import java.lang.annotation.*;

/**
 * 多列关联查询入口注解，只有标注了当前注解的字段才会生成多列关联查询条件
 * <p>
 * {@link #value()} 为真实数据库列名数组；
 * {@link Logic#OR} 时将多列条件构造为嵌套条件（如 (a like ? or b like ?)），
 * {@link Logic#AND} 时将多列条件构造为平铺条件（如 a = ? and b = ?）；
 * 同一字段同时标注 {@link SearchColumn} 与本注解时，本注解优先；
 * {@link #value()} 为空数组时视为未标注本注解
 *
 * @author mujin
 * @date 2026/12/08
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
public @interface SearchColumnGroup {

    /**
     * 真实数据库列名数组，必填，无默认值
     * 为空数组时视为未标注本注解
     *
     * @return String[] 真实数据库列名数组
     * @date 2026/12/08
     */
    String[] value();

    /**
     * 多列之间的逻辑关系
     * 默认 OR：多列条件嵌套（如 (a like ? or b like ?)）
     * AND：多列条件平铺（如 a = ? and b = ?）
     *
     * @return Logic 多列之间的逻辑关系
     * @date 2026/12/08
     */
    Logic logic() default Logic.OR;

    /**
     * 是否使用模糊查询
     * 默认 true 模糊查询（like），false 等于查询（eq）
     *
     * @return boolean
     * @date 2026/12/08
     */
    boolean like() default true;

    /**
     * 多列之间的逻辑关系
     *
     * @author mujin
     * @date 2026/12/08
     */
    enum Logic {
        /**
         * 或：多列条件嵌套
         */
        OR,
        /**
         * 且：多列条件平铺
         */
        AND
    }
}
