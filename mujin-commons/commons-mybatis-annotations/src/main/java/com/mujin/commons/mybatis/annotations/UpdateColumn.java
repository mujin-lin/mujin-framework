package com.mujin.commons.mybatis.annotations;

import java.lang.annotation.*;

/**
 * 更新列的注解，可以直接注解在接收参数类上，通过接收参数类直接更新当前数据
 *
 * @author wuchenglin
 * @date 2026-12-04
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.ANNOTATION_TYPE})
public @interface UpdateColumn {
    /**
     * 列名
     * <p>
     * 如果没有值则直接使用当前数据类的字段名进行下划线转换成对应的列名
     * </p>
     *
     * @return String 列名
     * @date 2025/12/27
     */
    String value() default "";

    /**
     * 是否座位 update 的 where 条件，默认为 false
     *
     * @return boolean
     */
    boolean whereCondition() default false;
}
