package com.mujin.orm.handler.impl;


import com.mujin.commons.lang.constants.IntConstants;
import com.mujin.orm.dto.AutoFillDto;
import com.mujin.orm.handler.InsertFillColumnHandler;
import com.mujin.orm.handler.UpdateFillColumnHandler;

import java.time.LocalDateTime;

/**
 * 更新时间的自动填充处理类
 *
 * @author mujin
 * @date 2025/12/27 21:31
 */
public class UpdateTimeFillHandler implements InsertFillColumnHandler, UpdateFillColumnHandler {

    /**
     * 更新时间属性名，getFillColumnName 与 AutoFillDto.fillColumnName 必须保持一致，统一收口到常量
     */
    private static final String UPDATE_TIME_PROPERTY = "updateTime";

    @Override
    public AutoFillDto insertFill() {
        return AutoFillDto.builder().fillColumnName(UPDATE_TIME_PROPERTY).fillVal(LocalDateTime.now()).fillClass(LocalDateTime.class).build();
    }


    @Override
    public AutoFillDto updateFill() {
        return AutoFillDto.builder().fillColumnName(UPDATE_TIME_PROPERTY).fillVal(LocalDateTime.now()).fillClass(LocalDateTime.class).build();
    }

    @Override
    public String getFillColumnName() {
        return UPDATE_TIME_PROPERTY;
    }

    @Override
    public int getInsertFillOrder() {
        return IntConstants.INT_1;
    }


    @Override
    public int getUpdateFillOrder() {
        return 0;
    }
}
