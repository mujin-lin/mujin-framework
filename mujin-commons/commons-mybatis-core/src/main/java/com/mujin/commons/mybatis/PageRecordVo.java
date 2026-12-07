package com.mujin.commons.mybatis;

import lombok.Data;

import java.util.Collections;
import java.util.List;

/**
 * 分页数据返回 vo 移除 mybatis-plus 自带的 Page 对象多余的数据信息
 *
 * @author mujin
 * @date 2026-12-02
 */
@Data
public class PageRecordVo<T> {

    /**
     * 查询数据列表
     */
    private List<T> records = Collections.emptyList();

    /**
     * 总数
     */
    private long total = 0;

    /**
     * 每页显示条数，默认 10
     */
    private long size = 10;

    /**
     * 当前页
     */
    private long current = 1;

    public PageRecordVo() {
    }

    public PageRecordVo(long total, long size, long current) {
        this.total = total;
        this.size = size;
        this.current = current;
    }

    public PageRecordVo(long total, long size, long current, List<T> records) {
        this.total = total;
        this.size = size;
        this.current = current;
        this.records = records;
    }
}
