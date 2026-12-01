package com.mujin.commons.mybatis.interceptor;

import com.mujin.commons.mybatis.SelectASConstants;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.mapping.ParameterMode;
import org.apache.ibatis.mapping.ResultMap;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.apache.ibatis.type.TypeHandlerRegistry;

import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SelectAs 查询结果类型拦截器（参照 mybatis-plus-join 的 MPJInterceptor 机制）
 * <p>
 * 拦截 {@code Executor.query}：当语句为 SelectAs 唯一注入方法 {@code selectListAs}
 * （selectOneAs / selectPageAs 均委托该语句）时，从参数中取出 {@link SelectASConstants#CLAZZ} 指定的 class，
 * 以空 ResultMap（type=clazz，依赖列属性别名自动映射）重建 MappedStatement 替换 resultType，
 * 使查询结果直接映射为指定 DTO 类型而不是实体类。
 * <p>
 * 只替换 resultType，不改写 SQL，与 MybatisPlusInterceptor（分页等 InnerInterceptor）解耦；
 * 重建结果按「语句 id + clazz + Configuration」缓存，热路径仅一次字符串后缀判断与一次本地缓存读取。
 *
 * @author wuchenglin
 * @date 2026-11-30
 */
@Intercepts({
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
        @Signature(type = Executor.class, method = "query",
                args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class,
                        CacheKey.class, BoundSql.class})
})
public class SelectAsInterceptor implements Interceptor {

    /**
     * 重建后的 MappedStatement 缓存：key = 语句 id#clazz 名称，value = 重建后的语句
     */
    private final Map<String, MappedStatement> statementCache = new ConcurrentHashMap<>();

    /**
     * 拦截 Executor.query：命中 SelectAs 注入方法时替换 resultType 后放行，否则原样透传
     *
     * @param invocation 调用信息
     * @return Object 查询结果
     * @throws Throwable 反射调用异常
     * @author wuchenglin
     * @date 2026-11-30
     */
    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        Object[] args = invocation.getArgs();
        MappedStatement ms = (MappedStatement) args[0];
        if (!isSelectAsStatement(ms)) {
            return invocation.proceed();
        }
        Class<?> clazz = extractClazz(args[1]);
        if (clazz == null) {
            return invocation.proceed();
        }
        Object parameter = args[1];
        RowBounds rowBounds = (RowBounds) args[2];
        ResultHandler<?> resultHandler = (ResultHandler<?>) args[3];
        MappedStatement newMs = getOrBuildMappedStatement(ms, clazz);
        BoundSql boundSql = args.length == 4 ? newMs.getBoundSql(parameter) : (BoundSql) args[5];
        // cacheKey 追加 clazz 名称，避免同一语句不同 clazz 参数命中同一级缓存拿到错误类型
        CacheKey cacheKey = buildCacheKey(newMs, parameter, rowBounds, boundSql, clazz);
        Executor executor = (Executor) invocation.getTarget();
        return executor.query(newMs, parameter, rowBounds, resultHandler, cacheKey, boundSql);
    }

    /**
     * 代理目标对象
     *
     * @param target 目标对象
     * @return Object 代理对象
     * @author wuchenglin
     * @date 2026-11-30
     */
    @Override
    public Object plugin(Object target) {
        return Plugin.wrap(target, this);
    }

    /**
     * 读取插件配置属性（当前无配置项）
     *
     * @param properties 配置属性
     * @author wuchenglin
     * @date 2026-11-30
     */
    @Override
    public void setProperties(Properties properties) {
        // 无配置项
    }

    /**
     * 判断语句是否为 SelectAs 唯一注入方法 selectListAs 对应的查询语句
     *
     * @param ms 待判断的语句
     * @return boolean true 表示是 SelectAs 语句
     * @author wuchenglin
     * @date 2026-11-30
     */
    private boolean isSelectAsStatement(MappedStatement ms) {
        if (ms.getSqlCommandType() != SqlCommandType.SELECT) {
            return false;
        }
        return ms.getId().endsWith("." + SelectASConstants.SELECT_LIST_AS);
    }

    /**
     * 从参数 Map 中取出 clazz 参数指定的类型
     *
     * @param parameter 查询参数对象
     * @return Class&lt;?&gt; 结果映射类型，未指定时返回 null
     * @author wuchenglin
     * @date 2026-11-30
     */
    private Class<?> extractClazz(Object parameter) {
        if (parameter instanceof Map<?, ?> paramMap) {
            Object clazz = paramMap.get(SelectASConstants.CLAZZ);
            if (clazz instanceof Class<?> clazzType) {
                return clazzType;
            }
        }
        return null;
    }

    /**
     * 获取重建后的 MappedStatement（带缓存，缓存与 Configuration 绑定避免多数据源误用）
     *
     * @param ms    原始语句
     * @param clazz 结果映射类型
     * @return MappedStatement resultType 为 clazz 的语句
     * @author wuchenglin
     * @date 2026-11-30
     */
    private MappedStatement getOrBuildMappedStatement(MappedStatement ms, Class<?> clazz) {
        String key = ms.getId() + "#" + clazz.getName();
        MappedStatement cached = statementCache.get(key);
        if (cached != null && cached.getConfiguration() == ms.getConfiguration()) {
            return cached;
        }
        MappedStatement rebuilt = rebuildMappedStatement(ms, clazz);
        statementCache.put(key, rebuilt);
        return rebuilt;
    }

    /**
     * 以空 ResultMap（type=clazz）重建语句，其余属性与原语句保持一致
     *
     * @param ms    原始语句
     * @param clazz 结果映射类型
     * @return MappedStatement 重建后的语句
     * @author wuchenglin
     * @date 2026-11-30
     */
    private MappedStatement rebuildMappedStatement(MappedStatement ms, Class<?> clazz) {
        org.apache.ibatis.session.Configuration configuration = ms.getConfiguration();
        // ResultMap 全局 id 必须唯一：语句 id + clazz 全限定名可保证
        String resultMapId = ms.getId() + "_" + clazz.getName();
        ResultMap resultMap = new ResultMap.Builder(configuration, resultMapId, clazz, Collections.emptyList()).build();
        MappedStatement.Builder builder = new MappedStatement.Builder(configuration, ms.getId(), ms.getSqlSource(),
                ms.getSqlCommandType());
        builder.resource(ms.getResource())
                .fetchSize(ms.getFetchSize())
                .statementType(ms.getStatementType())
                .keyGenerator(ms.getKeyGenerator())
                .databaseId(ms.getDatabaseId())
                .lang(ms.getLang())
                .resultOrdered(ms.isResultOrdered())
                .resultSetType(ms.getResultSetType())
                .flushCacheRequired(ms.isFlushCacheRequired())
                .useCache(ms.isUseCache())
                .cache(ms.getCache())
                .resultMaps(Collections.singletonList(resultMap));
        if (ms.getTimeout() != null) {
            builder.timeout(ms.getTimeout());
        }
        if (ms.getKeyProperties() != null && ms.getKeyProperties().length > 0) {
            builder.keyProperty(String.join(",", ms.getKeyProperties()));
        }
        if (ms.getKeyColumns() != null && ms.getKeyColumns().length > 0) {
            builder.keyColumn(String.join(",", ms.getKeyColumns()));
        }
        return builder.build();
    }

    /**
     * 构建查询缓存 key（复刻 BaseExecutor 逻辑并追加 clazz 名称）
     *
     * @param ms          语句
     * @param parameter   查询参数
     * @param rowBounds   分页范围
     * @param boundSql    绑定 SQL
     * @param clazz       结果映射类型
     * @return CacheKey 缓存 key
     * @author wuchenglin
     * @date 2026-11-30
     */
    private CacheKey buildCacheKey(MappedStatement ms, Object parameter, RowBounds rowBounds, BoundSql boundSql,
                                   Class<?> clazz) {
        org.apache.ibatis.session.Configuration configuration = ms.getConfiguration();
        CacheKey cacheKey = new CacheKey();
        cacheKey.update(ms.getId());
        cacheKey.update(rowBounds.getOffset());
        cacheKey.update(rowBounds.getLimit());
        cacheKey.update(boundSql.getSql());
        // 关键：把 clazz 纳入缓存 key，同一语句不同 clazz 不共用缓存
        cacheKey.update(clazz.getName());
        TypeHandlerRegistry typeHandlerRegistry = configuration.getTypeHandlerRegistry();
        for (ParameterMapping parameterMapping : boundSql.getParameterMappings()) {
            if (parameterMapping.getMode() != ParameterMode.OUT) {
                String propertyName = parameterMapping.getProperty();
                Object value;
                if (boundSql.hasAdditionalParameter(propertyName)) {
                    value = boundSql.getAdditionalParameter(propertyName);
                } else if (parameter == null) {
                    value = null;
                } else if (typeHandlerRegistry.hasTypeHandler(parameter.getClass())) {
                    value = parameter;
                } else {
                    MetaObject metaObject = configuration.newMetaObject(parameter);
                    value = metaObject.getValue(propertyName);
                }
                cacheKey.update(value);
            }
        }
        if (configuration.getEnvironment() != null) {
            cacheKey.update(configuration.getEnvironment().getId());
        }
        return cacheKey;
    }
}
