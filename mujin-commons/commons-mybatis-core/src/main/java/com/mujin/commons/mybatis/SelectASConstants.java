package com.mujin.commons.mybatis;

/**
 * 常量类
 *
 * @author wuchenglin
 * @date 2026-11-30
 */
public final class SelectASConstants {

    private SelectASConstants() {
    }

    /**
     * 查询结果映射成指定 class 对象的参数名
     */
    public static final String CLAZZ = "resultType_class_Euo";

    /**
     * 分页对象参数名
     */
    public static final String PAGE = "selectAs_page_Euo";

    /**
     * 注入方法名：查询集合映射成指定 class 对象（SelectAs 系列唯一注入语句）
     */
    public static final String SELECT_LIST_AS = "selectListAs";
}
