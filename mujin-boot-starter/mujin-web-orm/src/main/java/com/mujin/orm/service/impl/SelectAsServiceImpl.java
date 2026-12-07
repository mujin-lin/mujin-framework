package com.mujin.orm.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.ArrayUtils;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.mujin.commons.mybatis.PageRecordVo;
import com.mujin.commons.mybatis.annotations.UpdateColumn;
import com.mujin.commons.mybatis.mapper.SelectAsMapper;
import com.mujin.orm.dto.PageDto;
import com.mujin.orm.dto.QueryOrder;
import com.mujin.orm.service.SelectAsService;
import com.mujin.orm.utils.QueryWrapperGenUtils;
import com.mujin.orm.utils.UpdateWrapperGenUtils;
import org.springframework.transaction.annotation.Transactional;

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
 * @author mujin
 * @date 2026-11-30
 */
public class SelectAsServiceImpl<M extends SelectAsMapper<T>, T> extends ServiceImpl<M, T> implements SelectAsService<T> {

    /**
     * 查询全部记录映射成指定 class 对象（无条件、不分页）
     *
     * @param clazz 结果映射类型
     * @param <DTO> 结果映射类型
     * @return List&lt;DTO&gt; 全部记录集合
     * @date 2026-11-30
     */
    @Override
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
     * @date 2026-11-30
     */
    @Override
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
     * @date 2026-11-30
     */
    @Override
    public <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return super.getBaseMapper().selectOneAs(clazz, queryWrapper, true);
    }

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
    @Override
    public <DTO> DTO getOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper, boolean throwEx) {
        return super.getBaseMapper().selectOneAs(clazz, queryWrapper, throwEx);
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
     * @date 2026-11-30
     */
    @Override
    public <DTO, P extends IPage<DTO>> P pageAs(Class<DTO> clazz, P page, Wrapper<T> queryWrapper) {
        return super.getBaseMapper().selectPageAs(clazz, page, queryWrapper);
    }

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
    @Override
    public <DTO, P extends IPage<DTO>> P pageAs(Class<DTO> clazz, P page) {
        return super.getBaseMapper().selectPageAs(clazz, page);
    }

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
    @Override
    public <DTO, P extends IPage<T>> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, P page, Wrapper<T> queryWrapper) {
        Page<DTO> dtoPage = Page.of(page.getCurrent(), page.getSize());
        Page<DTO> nowDtoPage = super.getBaseMapper().selectPageAs(clazz, dtoPage, queryWrapper);
        return new PageRecordVo<>(nowDtoPage.getTotal(), nowDtoPage.getSize(), nowDtoPage.getCurrent(), nowDtoPage.getRecords());
    }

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
    @Override
    public <DTO, P extends IPage<T>> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, P page) {
        return this.pageAsRecord(clazz, page, null);
    }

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
    @Override
    public <DTO, S> PageRecordVo<DTO> pageAsRecord(Class<DTO> clazz, PageDto<DTO, S> searchPageDto, QueryOrder... queryOrders) {
        Page<DTO> page = searchPageDto.getPage();
        QueryWrapper<T> pageWrapper2Field = QueryWrapperGenUtils.createPageWrapper2Field(searchPageDto.getSearchExample());
        if (ArrayUtils.isNotEmpty(queryOrders)) {
            for (QueryOrder queryOrder : queryOrders) {
                page.addOrder(queryOrder.convertOrderItem());
            }
        }
        Page<DTO> nowDtoPage = super.getBaseMapper().selectPageAs(clazz, page, pageWrapper2Field);
        return new PageRecordVo<>(nowDtoPage.getTotal(), nowDtoPage.getSize(), nowDtoPage.getCurrent(), nowDtoPage.getRecords());
    }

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
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateByDto(Object updateDto) {
        UpdateWrapper<T> updateWrapper = UpdateWrapperGenUtils.createUpdateWrapper2Field(updateDto, getEntityClass());
        return super.update(updateWrapper);
    }
}
