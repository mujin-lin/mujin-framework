package com.mujin.commons.mybatis.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.mujin.commons.mybatis.mapper.SelectAsMapper;

import java.util.List;

/**
 * 查询表映射成指定 class 对象的 service 基类
 * <p>
 * 继承 MyBatis-Plus {@link ServiceImpl}，在其方法签名基础上提供
 * 「As 系列」方法（命名与 {@code ServiceImpl} 的 list / getOne / page 保持一致），
 * 最终查询统一委托 {@code SelectAsMapper#selectListAs} 注入语句，
 * 结果由 {@code SelectAsInterceptor} 映射为 clazz 指定的 DTO 类型而不是实体类。
 *
 * @param <M> mapper 类型，需继承 SelectAsMapper
 * @param <T> 实体类型
 * @author wuchenglin
 * @date 2026-11-30
 */
public class SelectAsServiceImpl<M extends SelectAsMapper<T>, T> extends ServiceImpl<M, T> {

    /**
     * 查询全部记录映射成指定 class 对象（无条件、不分页）
     *
     * @param clazz 结果映射类型
     * @param <DTO> 结果映射类型
     * @return List&lt;DTO&gt; 全部记录集合
     * @author wuchenglin
     * @date 2026-11-30
     */
    public <DTO> List<DTO> listAs(Class<DTO> clazz) {
        return super.getBaseMapper().selectListAs(clazz);
    }

    /**
     * 按条件查询记录集合映射成指定 class 对象
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return List&lt;DTO&gt; 结果集合
     * @author wuchenglin
     * @date 2026-11-30
     */
    public <DTO> List<DTO> listAs(Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return super.getBaseMapper().selectListAs(clazz, queryWrapper);
    }

    /**
     * 按条件查询一条记录映射成指定 class 对象，查询到多条记录时抛出异常
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @author wuchenglin
     * @date 2026-11-30
     */
    public <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return super.getBaseMapper().selectOneAs(clazz, queryWrapper,true);
    }

    /**
     * 按条件查询一条记录映射成指定 class 对象
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param throwEx      查询到多条记录时是否抛出异常，false 时取第一条
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @author wuchenglin
     * @date 2026-11-30
     */
    public <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper, boolean throwEx) {
        return super.getBaseMapper().selectOneAs(clazz, queryWrapper,throwEx);
    }

    /**
     * 分页查询记录集合映射成指定 class 对象，records 元素为 clazz 指定类型
     *
     * @param page         分页对象
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        分页返回对象类型
     * @param <P>          分页对象类型
     * @return P 分页对象（records 已填充）
     * @author wuchenglin
     * @date 2026-11-30
     */
    public <DTO, P extends IPage<DTO>> P pageAs(P page, Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return super.getBaseMapper().selectPageAs(page, clazz, queryWrapper);
    }
}
