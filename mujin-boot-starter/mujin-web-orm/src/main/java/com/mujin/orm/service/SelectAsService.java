package com.mujin.orm.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.IService;
import com.mujin.commons.mybatis.PageRecordVo;
import com.mujin.commons.mybatis.annotations.UpdateColumn;
import com.mujin.orm.dto.PageDto;
import com.mujin.orm.dto.QueryOrder;
import com.mujin.orm.utils.UpdateWrapperGenUtils;

import java.util.List;

/**
 * 查询表映射成指定 class 对象的 service 接口
 *
 * @param <T> 实体类型
 * @author wuchenglin
 * @date 2026-12-04
 */
public interface SelectAsService<T> extends IService<T> {

    /**
     * 查询全部记录映射成指定 class 对象（无条件、不分页）
     *
     * @param clazz 结果映射类型
     * @param <DTO> 结果映射类型
     * @return List&lt;DTO&gt; 全部记录集合
     * @date 2026-11-30
     */
    <DTO> List<DTO> listAs(Class<DTO> clazz);

    /**
     * 按条件查询记录集合映射成指定 class 对象
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return List&lt;DTO&gt; 结果集合
     * @date 2026-11-30
     */
    <DTO> List<DTO> listAs(Class<DTO> clazz, Wrapper<T> queryWrapper);

    /**
     * 按条件查询一条记录映射成指定 class 对象，查询到多条记录时抛出异常
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @date 2026-11-30
     */
    <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper);

    /**
     * 按条件查询一条记录映射成指定 class 对象
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param throwEx      查询到多条记录时是否抛出异常，false 时取第一条
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @date 2026-11-30
     */
    <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper, boolean throwEx);

    /**
     * 分页查询记录集合映射成指定 class 对象，records 元素为 clazz 指定类型
     *
     * @param page         分页对象
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        分页返回对象类型
     * @param <P>          分页对象类型
     * @return P 分页对象（records 已填充）
     * @date 2026-11-30
     */
    <DTO, P extends IPage<DTO>> P pageAs(Class<DTO> clazz, P page, Wrapper<T> queryWrapper);

    /**
     * 分页查询记录集合映射成指定 class 对象，records 元素为 clazz 指定类型
     *
     * @param page  分页对象
     * @param clazz 结果映射类型
     * @param <DTO> 分页返回对象类型
     * @param <P>   分页对象类型
     * @return P 分页对象（records 已填充）
     * @date 2026-11-30
     */
    <DTO, P extends IPage<DTO>> P pageAs(Class<DTO> clazz, P page);

    /**
     * 分页查询记录集合映射成指定 class 对象，records 元素为 clazz 指定类型
     *
     * @param page         分页对象
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        分页返回对象类型
     * @param <P>          分页对象类型当前方法传入的分页对象类型要为 entity
     * @return PageRecordVo 分页对象（records 已填充）
     * @date 2026-11-30
     */
    <DTO, P extends IPage<T>> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, P page, Wrapper<T> queryWrapper);

    /**
     * 分页查询记录集合映射成指定 class 对象，records 元素为 clazz 指定类型
     *
     * @param page  分页对象
     * @param clazz 结果映射类型
     * @param <DTO> 分页返回对象类型
     * @param <P>   分页对象类型当前方法传入的分页对象类型要为 entity
     * @return PageRecordVo 分页对象（records 已填充）
     * @date 2026-11-30
     */
    <DTO, P extends IPage<T>> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, P page);

    /**
     * 根据传入的查询模板查询数据
     *
     * @param clazz         结果映射类型
     * @param searchPageDto 分页查询模板信息
     * @param queryOrders   排序规则
     * @param <DTO>         分页返回对象类型
     * @param <S>           搜索模板类型
     * @return PageRecordVo 分页对象（records 已填充）
     */
    <DTO, S> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, PageDto<DTO, S> searchPageDto, QueryOrder... queryOrders);

    /**
     * 根据指定的数据接收类反射获取出对应的更新 wrapper 对数据进行更新
     * <br/>
     * 通过{@link UpdateWrapperGenUtils#createUpdateWrapper2Field(Object, Class)}方法，根据{@link UpdateColumn} 中的注解标记的属性进行解析，同时必须要有至少一个 where 条件才允许返回 UpdateWrapper
     * <br/>
     * {@link UpdateWrapperGenUtils#createUpdateWrapper2Field(Object, Class)}方法会自动调用当前 orm 扩展的自动填充属性的操作类进行自动填充 UpdateWrapper
     *
     * @param updateDto 数据更新的类，需要当前数据类中的属性标注了  注解
     * @return 是否有行变更
     */
    boolean updateByDto(Object updateDto);
}
