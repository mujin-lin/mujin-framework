package com.mujin.orm.dto;


import com.mujin.orm.entity.BaseEntity;
import jakarta.validation.Valid;
import lombok.Data;
import lombok.EqualsAndHashCode;


/**
 * 利用实体类做搜索模版的分页查询
 *
 * @author mujin
 * @date 2025/12/27
 */
@EqualsAndHashCode(callSuper = true)
@Data
@SuppressWarnings("rawtypes")
public class EntityPageDto<T extends BaseEntity> extends PageDto<T, T> {
    /**
     * 查询模板是实体类
     */
    @Valid
    private T searchExample;

}
