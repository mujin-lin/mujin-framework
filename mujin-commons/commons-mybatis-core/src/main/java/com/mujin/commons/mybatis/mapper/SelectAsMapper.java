package com.mujin.commons.mybatis.mapper;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.mujin.commons.mybatis.SelectASConstants;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.exceptions.TooManyResultsException;

import java.util.List;

/**
 * 查询表映射成指定 class 对象的 mapper
 * <p>
 * 仅注入一条查询语句 {@link #selectListAs(Class, Wrapper, IPage)}，
 * {@link #selectOneAs(Class, Wrapper, boolean)} 与 {@link #selectPageAs(IPage, Class, Wrapper)}
 * 均为 default 方法，最终数据查询统一走 selectListAs，与 MyBatis-Plus 3.5.x
 * {@code BaseMapper.selectOne} 基于 default 方法实现的模式一致。
 * <p>
 * 使用 MyBatis-Plus 标准 Wrapper（如 LambdaQueryWrapper）即可，无需自定义 Wrapper；
 * 列以实体属性别名输出，DTO 属性名与实体属性名一致时自动映射。
 *
 * @param <T> 实体类型
 * @author wuchenglin
 * @date 2026-11-30
 */
public interface SelectAsMapper<T> extends BaseMapper<T> {

    /**
     * 查询集合映射成指定 class 对象（唯一注入语句）
     * <p>
     * page 参数传 null 时为普通查询；传分页对象时由 PaginationInnerInterceptor
     * 识别并自动执行 count 与 LIMIT，适合 selectPageAs 内部复用。
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param page         分页对象（可以为 null，传 null 不分页）
     * @param <DTO>        结果映射类型
     * @param <P>          分页对象类型
     * @return List&lt;DTO&gt; 结果集合
     * @author wuchenglin
     * @date 2026-11-30
     */
    <DTO, P extends IPage<DTO>> List<DTO> selectListAs(@Param(SelectASConstants.CLAZZ) Class<DTO> clazz,
                                                       @Param(Constants.WRAPPER) Wrapper<T> queryWrapper,
                                                       @Param(SelectASConstants.PAGE) P page);

    /**
     * 查询集合映射成指定 class 对象
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return List&lt;DTO&gt; 结果集合
     * @author wuchenglin
     * @date 2026-11-30
     */
    default <DTO> List<DTO> selectListAs(Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return selectListAs(clazz, queryWrapper, null);
    }

    /**
     * 查询全部记录映射成指定 class 对象（无条件、不分页，Wrapper 与 Page 均为空）
     *
     * @param clazz 结果映射类型
     * @param <DTO> 结果映射类型
     * @return List&lt;DTO&gt; 全部记录集合
     * @author wuchenglin
     * @date 2026-11-30
     */
    default <DTO> List<DTO> selectListAs(Class<DTO> clazz) {
        return selectListAs(clazz, null, null);
    }

    /**
     * 查询一条记录映射成指定 class 对象
     * <p>
     * 与 MyBatis-Plus selectOne 语义一致：查询到多条记录时抛出异常。
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @author wuchenglin
     * @date 2026-11-30
     */
    default <DTO> DTO selectOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper) {
        return this.selectOneAs(clazz, queryWrapper, true);
    }


    /**
     * 查询一条记录映射成指定 class 对象
     * <p>
     * 与 MyBatis-Plus selectOne 语义一致：查询到多条记录时抛出异常。
     *
     * @param clazz        结果映射类型
     * @param queryWrapper 条件构造器（标准 Wrapper，可以为 null）
     * @param throwEx      有多个 result 是否抛出异常
     * @param <DTO>        结果映射类型
     * @return DTO 查询结果，无记录时返回 null
     * @author wuchenglin
     * @date 2026-11-30
     */
    default <DTO> DTO selectOneAs(Class<DTO> clazz, Wrapper<T> queryWrapper, boolean throwEx) {
        List<DTO> list = selectListAs(clazz, queryWrapper);
        int size = list.size();
        if (size == 1) {
            return list.getFirst();
        }
        if (size > 1 && throwEx) {
            throw new TooManyResultsException("Expected one result (or null) to be returned by selectOne(), but found: " + size);
        }
        return null;
    }

    /**
     * 查询返回记录集合并分页，records 元素为 clazz 指定类型
     *
     * @param page  分页对象
     * @param clazz 结果映射类型
     * @param <DTO> 分页返回对象类型
     * @param <P>   分页对象类型
     * @return P 分页对象（records 已填充）
     * @author wuchenglin
     * @date 2026-11-30
     */
    default <DTO, P extends IPage<DTO>> P selectPageAs(P page, Class<DTO> clazz) {
        page.setRecords(selectListAs(clazz, null, page));
        return page;
    }

    /**
     * 查询返回记录集合并分页，records 元素为 clazz 指定类型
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
    default <DTO, P extends IPage<DTO>> P selectPageAs(P page, Class<DTO> clazz, Wrapper<T> queryWrapper) {
        page.setRecords(selectListAs(clazz, queryWrapper, page));
        return page;
    }
}
