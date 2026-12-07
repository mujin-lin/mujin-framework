package com.mujin.orm.configuration;


import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.mujin.orm.dto.AutoFillDto;
import com.mujin.orm.handler.FillSupplier;
import org.apache.ibatis.reflection.MetaObject;

import java.util.List;

/**
 * 自动填充处理实现类
 * <p>
 * 持有 {@link FillSupplier} 列表而非 AutoFillDto 列表：填充值在每次 insert / update
 * 触发时才调用 {@link FillSupplier#getFillDto()} 实时计算，
 * 避免 Bean 创建时一次性取值导致时间类 / 上下文类填充值被冻结为启动时刻的值。
 *
 * @author mujin
 * @date 2025/12/27
 */
public class MybatisPlusMetaHandler implements MetaObjectHandler {

    private final List<FillSupplier> insertFillSuppliers;

    private final List<FillSupplier> updateFillSuppliers;

    public MybatisPlusMetaHandler(List<FillSupplier> insertFillSuppliers, List<FillSupplier> updateFillSuppliers) {
        this.insertFillSuppliers = insertFillSuppliers;
        this.updateFillSuppliers = updateFillSuppliers;
    }

    @Override
    public void insertFill(MetaObject metaObject) {
        for (FillSupplier supplier : this.insertFillSuppliers) {
            AutoFillDto fillDto = supplier.getFillDto();
            if (fillDto == null) {
                continue;
            }
            this.strictInsertFill(metaObject, fillDto.getFillColumnName(), fillDto.getFillClass(), fillDto.getFillVal());
        }
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        for (FillSupplier supplier : this.updateFillSuppliers) {
            AutoFillDto fillDto = supplier.getFillDto();
            if (fillDto == null) {
                continue;
            }
            this.strictUpdateFill(metaObject, fillDto.getFillColumnName(), fillDto.getFillClass(), fillDto.getFillVal());
        }
    }
}
