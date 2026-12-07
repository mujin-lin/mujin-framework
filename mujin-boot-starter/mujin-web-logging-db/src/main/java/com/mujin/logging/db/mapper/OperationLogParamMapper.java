package com.mujin.logging.db.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.mujin.logging.db.entity.OperationLogParamEntity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 操作日志参数表 Mapper
 *
 * @author mujin
 * @date 2026/08/09
 */
public interface OperationLogParamMapper extends BaseMapper<OperationLogParamEntity> {

    /**
     * 批量插入参数行（单条 SQL 多 VALUES，替代逐条 insert 的 N+1 写入）
     *
     * @param tableName 参数表名（含前缀，如 mujin_operation_log_param）
     * @param entities  参数实体列表
     * @return int 插入行数
     */
    @Insert("<script>"
            + "INSERT INTO ${tableName} (log_id, param_type, param_index, param_name, param_value) VALUES "
            + "<foreach collection='entities' item='item' separator=','>"
            + "(#{item.logId}, #{item.paramType}, #{item.paramIndex}, #{item.paramName}, #{item.paramValue})"
            + "</foreach>"
            + "</script>")
    int insertBatch(@Param("tableName") String tableName, @Param("entities") List<OperationLogParamEntity> entities);
}
