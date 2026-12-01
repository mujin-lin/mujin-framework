package com.mujin.commons.mybatis.injector.method;

import com.baomidou.mybatisplus.core.enums.SqlMethod;
import com.baomidou.mybatisplus.core.injector.AbstractMethod;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.mujin.commons.mybatis.SelectASConstants;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlSource;

/**
 * 注入 selectListAs：SelectAs 系列唯一注入语句，按条件查询记录集合，
 * 运行时由 {@code SelectAsInterceptor} 依据 clazz 参数将结果映射为指定 class 对象。
 * selectOneAs / selectPageAs 由 SelectAsMapper 的 default 方法委托本语句实现。
 * <p>
 * SQL 复用 MyBatis-Plus 原生 selectList 模板拼装，因此完全兼容标准 Wrapper，
 * 无需自定义 Wrapper。列以属性别名输出，DTO 属性名与实体属性名一致时自动映射；
 * 参数中的分页对象由 PaginationInnerInterceptor 识别处理，SQL 模板本身不感知分页。
 *
 * @author wuchenglin
 * @date 2026-11-30
 */
public class SelectListAs extends AbstractMethod {

    /**
     * 构造方法，注入方法名为 selectListAs
     *
     * @author wuchenglin
     * @date 2026-11-30
     */
    public SelectListAs() {
        super(SelectASConstants.SELECT_LIST_AS);
    }

    /**
     * 注入 selectListAs 的 MappedStatement
     *
     * @param mapperClass mapper 接口
     * @param modelClass  实体类型
     * @param tableInfo   表信息
     * @return MappedStatement
     * @author wuchenglin
     * @date 2026-11-30
     */
    @Override
    public MappedStatement injectMappedStatement(Class<?> mapperClass, Class<?> modelClass, TableInfo tableInfo) {
        SqlMethod sqlMethod = SqlMethod.SELECT_LIST;
        // 与 MP 官方 SelectList 保持一致（3.5.19 起 getSql 被移除，改用 SqlMethod.format）：
        // first + 列别名 + 表名 + where + order + 注释，共 6 个占位符
        String sql = sqlMethod.format(sqlFirst(), sqlSelectColumns(tableInfo, true),
                tableInfo.getTableName(), sqlWhereEntityWrapper(true, tableInfo), sqlOrderBy(tableInfo), sqlComment());
        SqlSource sqlSource = createSqlSource(configuration, sql, modelClass);
        return this.addSelectMappedStatementForTable(mapperClass, methodName, sqlSource, tableInfo);
    }
}
