package com.mujin.commons.lang.model;

import java.util.List;

/**
 * 构建树形的 tree model
 *
 * @author wuchenglin
 * @date 2026-12-10
 */
public interface TreeModel<E extends TreeModel<E,ID>,ID> {
    /**
     * 获取当前数据的 id
     */
    ID getId();

    /**
     * 当前数据的父级 id
     */
    ID getParentId();

    /**
     * 获取子集
     */
    List<E> getChildren();

    /**
     * 设置子集
     */
    void setChildren(List<E> children);

    /**
     * 获取当前节点层级
     */
    Integer getLevel();

    /**
     * 设置当前节点层级
     */
    void setLevel(Integer level);
}
