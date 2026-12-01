package com.mujin.commons.mybatis.injector;

import com.baomidou.mybatisplus.core.injector.AbstractMethod;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.metadata.TableInfo;
import com.mujin.commons.mybatis.injector.method.SelectListAs;
import org.apache.ibatis.session.Configuration;

import java.util.List;

/**
 * 查询表映射成指定 class 对象的 sql 注入器
 * <p>
 * 在 MP 默认注入方法基础上仅追加 {@code selectListAs} 一条查询语句，
 * selectOneAs / selectPageAs 由 SelectAsMapper 的 default 方法委托 selectListAs 实现，
 * 查询结果由 {@code SelectAsInterceptor} 在运行时映射为 clazz 参数指定的类型。
 *
 * @author wuchenglin
 * @date 2026-11-30
 */
public class SelectAsSqlInjector extends DefaultSqlInjector {

    /**
     * 在默认方法列表基础上追加 selectListAs 注入方法
     *
     * @param configuration mybatis 配置
     * @param mapperClass   mapper 接口
     * @param tableInfo     表信息
     * @return List&lt;AbstractMethod&gt; 注入方法列表
     * @author wuchenglin
     * @date 2026-11-30
     */
    @Override
    public List<AbstractMethod> getMethodList(Configuration configuration, Class<?> mapperClass, TableInfo tableInfo) {
        List<AbstractMethod> methodList = super.getMethodList(configuration, mapperClass, tableInfo);
        methodList.add(new SelectListAs());
        return methodList;
    }
}
