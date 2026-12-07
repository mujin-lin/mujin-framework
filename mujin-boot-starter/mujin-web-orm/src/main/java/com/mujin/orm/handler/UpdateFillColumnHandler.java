package com.mujin.orm.handler;

import com.mujin.orm.dto.AutoFillDto;

/**
 * 自动更新列的处理类，由用户自己事项
 *
 * @author mujin
 * @date 2025/12/27 21:31
 */
public interface UpdateFillColumnHandler {
    /**
     * 获取更新时自动数据的方法
     *
     * @return AutoFillDto
     * @date 2025/12/27
     */
    AutoFillDto updateFill();

    /**
     * 当前处理器负责填充的实体属性名（如 updateTime）。
     * <p>
     * 框架按该属性名建立索引（O(1) 查找），构建 UpdateWrapper / 执行自动填充时只调用
     * 与实体填充列匹配的处理器，避免每次全量遍历所有处理器；
     * 返回值必须与 {@link AutoFillDto#getFillColumnName()} 中携带的属性名保持一致
     *
     * @return 实体属性名
     */
    String getFillColumnName();

    /**
     * 获取 update 自动填充时的顺序
     *
     * @return int
     * @date 2025/12/27
     */
    int getUpdateFillOrder();
}
