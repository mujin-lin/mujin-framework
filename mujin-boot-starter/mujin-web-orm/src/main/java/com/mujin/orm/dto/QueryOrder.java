package com.mujin.orm.dto;

import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.mujin.orm.utils.QueryWrapperGenUtils;
import lombok.Getter;

/**
 * 排序规则
 * <p>
 * 传入对应的实体类的 lambda 列信息自动解析出列名
 *
 * @author wuchenglin
 * @date 2026-12-04
 */
@Getter
public class QueryOrder {
    /**
     * 是否正序
     */
    private final boolean asc;
    /**
     * 列名
     */
    private final String columnName;

    /**
     * 私有全参构造
     *
     * @param asc    是否正序
     * @param column 列名的 lambda
     */
    private <T> QueryOrder(boolean asc, SFunction<T, ?> column) {
        this.columnName = QueryWrapperGenUtils.getColumnName(column);
        this.asc = asc;
    }

    /**
     * 转换成 order item 方便 page 进行排序
     *
     * @return 排序规则
     */
    public OrderItem convertOrderItem() {
        return new OrderItem().setAsc(asc).setColumn(columnName);
    }

    /**
     * 将当前列名正序
     *
     * @param column 列的 SerializedLambda
     * @param <T>    实体类类型
     * @return 排序对象
     */
    public static <T> QueryOrder asc(SFunction<T, ?> column) {
        return of(true, column);
    }

    /**
     * 将当前列名倒序
     *
     * @param column 列的 SerializedLambda
     * @param <T>    实体类类型
     * @return 排序对象
     */
    public static <T> QueryOrder desc(SFunction<T, ?> column) {
        return of(false, column);
    }

    /**
     * 将当前列名倒序
     *
     * @param column 列的 SerializedLambda
     * @param asc    是否正序
     * @param <T>    实体类类型
     * @return 排序对象
     */
    public static <T> QueryOrder of(boolean asc, SFunction<T, ?> column) {
        return new QueryOrder(asc, column);
    }


}
