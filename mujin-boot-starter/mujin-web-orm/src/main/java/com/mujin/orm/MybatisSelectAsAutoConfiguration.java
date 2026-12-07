package com.mujin.orm;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.injector.ISqlInjector;
import com.mujin.commons.mybatis.interceptor.SelectAsInterceptor;
import com.mujin.commons.mybatis.injector.SelectAsSqlInjector;
import com.mujin.orm.constants.OrmConfigurationConstants;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * SelectAs 相关自动配置类
 * <p>
 * 注册 {@code SelectAsSqlInjector}（注入 selectListAs 查询语句）
 * 与 {@code SelectAsInterceptor}（运行时将结果映射为 clazz 指定类型）。
 * MyBatis-Plus 自动配置会收集容器中的 Interceptor Bean 挂载到 SqlSessionFactory。
 * <p>
 * 生效条件（任一不满足时整体退避，避免 Bean 注入了却无法运行）：
 * 1. 类路径存在 SqlSessionFactory 与 BaseMapper（MyBatis-Plus 就绪）；
 * 2. 配置 {@code mujin.orm.select-as.enabled=true}（默认开启，可显式关闭）；
 * 3. 容器中已有 SqlSessionFactory（MyBatis-Plus 自动配置或用户定义的工厂）时才注册拦截器，
 *    保证拦截器能被挂载，注意：若应用自定义 SqlSessionFactory 而未走 MyBatis-Plus 自动配置，
 *    需将该拦截器手动加入插件链；
 * 4. 容器中不存在其他 ISqlInjector 时才注册注入器，避免静默覆盖用户自定义注入器。
 *
 * @author mujin
 * @date 2026-11-30
 */
@AutoConfiguration
@AutoConfigureAfter(MybatisPlusAutoConfiguration.class)
@ConditionalOnClass({SqlSessionFactory.class, BaseMapper.class})
@ConditionalOnProperty(prefix = OrmConfigurationConstants.MJ_ORM_CONFIG_KEY,name ="select-as-enable", matchIfMissing = true)
public class MybatisSelectAsAutoConfiguration {

    /**
     * 注册 SelectAs 系列方法的 sql 注入器，存在用户自定义注入器时退避
     *
     * @return SelectAsSqlInjector
     * @date 2026-11-30
     */
    @Bean
    @ConditionalOnMissingBean(ISqlInjector.class)
    public SelectAsSqlInjector selectAsSqlInjector() {
        return new SelectAsSqlInjector();
    }

    /**
     * 注册 SelectAs 查询结果类型拦截器，仅在容器中存在 SqlSessionFactory 时生效，
     * 避免拦截器 Bean 注入了却未挂载到任何工厂而静默失效
     *
     * @return SelectAsInterceptor
     * @date 2026-11-30
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(SqlSessionFactory.class)
    public SelectAsInterceptor selectAsInterceptor() {
        return new SelectAsInterceptor();
    }
}
