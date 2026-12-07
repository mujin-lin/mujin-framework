package com.mujin.logging.db.persistence;

import com.mujin.logging.db.entity.OperationLogEntity;
import com.mujin.logging.db.entity.OperationLogParamEntity;
import com.mujin.logging.db.mapper.OperationLogMapper;
import com.mujin.logging.db.mapper.OperationLogParamMapper;
import com.mujin.logging.model.OperationLogContext;
import com.mujin.logging.model.OperationLogParam;
import com.mujin.logging.persistence.LogStorage;
import com.mujin.logging.serializer.ParamJsonSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据库存储策略：将 {@link OperationLogContext} 写入 {@code operation_log} 与
 * {@code operation_log_param} 两表
 * <p>
 * 写入流程：
 * <ol>
 *     <li>转换 {@link OperationLogContext} 为 {@link OperationLogEntity}，插入主表并返回主键</li>
 *     <li>遍历入参与出参，逐条插入参数表（{@code logId} 来自上一步）</li>
 *     <li>任何异常仅打 warn，不抛出（不污染业务主流程）</li>
 * </ol>
 *
 * @author mujin
 * @date 2026/08/09
 */
public class DbLogStorage implements LogStorage {

    private static final Logger LOG = LoggerFactory.getLogger(DbLogStorage.class);

    /**
     * 参数表名默认前缀（与 {@code mujin.logging.db.table-prefix} 默认值一致）
     */
    private static final String DEFAULT_TABLE_PREFIX = "mujin_";

    /**
     * 操作日志主表 Mapper
     */
    private final OperationLogMapper logMapper;

    /**
     * 操作日志参数表 Mapper
     */
    private final OperationLogParamMapper paramMapper;

    /**
     * 参数表名（含前缀，如 mujin_operation_log_param）
     */
    private final String paramTableName;

    public DbLogStorage(OperationLogMapper logMapper, OperationLogParamMapper paramMapper) {
        this(logMapper, paramMapper, DEFAULT_TABLE_PREFIX);
    }

    public DbLogStorage(OperationLogMapper logMapper, OperationLogParamMapper paramMapper, String tablePrefix) {
        this.logMapper = logMapper;
        this.paramMapper = paramMapper;
        this.paramTableName = tablePrefix + "operation_log_param";
    }

    @Override
    public void save(OperationLogContext context) {
        if (context == null) {
            return;
        }
        OperationLogEntity entity = toEntity(context);
        logMapper.insert(entity);
        Long logId = entity.getId();
        if (logId == null) {
            return;
        }

        List<OperationLogParam> params = context.getParams();
        List<OperationLogParamEntity> paramEntities = new ArrayList<>();
        if (params != null && !params.isEmpty()) {
            for (OperationLogParam param : params) {
                paramEntities.add(toParamEntity(logId, param));
            }
        }
        if (context.getResultParam() != null) {
            paramEntities.add(toParamEntity(logId, context.getResultParam()));
        }
        // 单条多 VALUES 批量插入参数表（替代原逐条 insert 的 N+1 写入）
        if (!paramEntities.isEmpty()) {
            paramMapper.insertBatch(this.paramTableName, paramEntities);
        }
    }

    /**
     * 将 {@link OperationLogContext} 转换为数据库实体
     *
     * @param context 操作日志上下文
     * @return OperationLogEntity 主表实体
     */
    private OperationLogEntity toEntity(OperationLogContext context) {
        OperationLogEntity entity = new OperationLogEntity();
        entity.setTraceId(context.getTraceId());
        entity.setBizId(context.getBizId());
        entity.setModule(context.getModule());
        entity.setMethod(context.getMethod());
        entity.setDescription(context.getDescription());
        entity.setOperator(context.getOperator());
        entity.setRequestUri(context.getRequestUri());
        entity.setHttpMethod(context.getHttpMethod());
        entity.setClientIp(context.getClientIp());
        entity.setUserAgent(context.getUserAgent());
        entity.setRequestHeaders(context.getRequestHeaders());
        entity.setResult(context.getResult());
        entity.setErrorMessage(context.getErrorMessage());
        entity.setCostMs(context.getCostMs());
        entity.setIsSlow(context.isSlow() ? 1 : 0);
        entity.setCreateTime(LocalDateTime.now());
        return entity;
    }

    /**
     * 将 {@link OperationLogParam} 转换为参数表实体
     *
     * @param logId 关联主表 ID
     * @param param 参数项
     * @return OperationLogParamEntity 参数表实体
     */
    private OperationLogParamEntity toParamEntity(Long logId, OperationLogParam param) {
        OperationLogParamEntity entity = new OperationLogParamEntity();
        entity.setLogId(logId);
        entity.setParamType(param.getParamType());
        entity.setParamIndex(param.getParamIndex());
        entity.setParamName(param.getParamName());
        entity.setParamValue(ParamJsonSerializer.resolveValue(param.getParamValue()));
        return entity;
    }
}
