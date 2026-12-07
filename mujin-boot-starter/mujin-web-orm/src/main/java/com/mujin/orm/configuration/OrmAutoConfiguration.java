package com.mujin.orm.configuration;


import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.BlockAttackInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.mujin.orm.constants.OrmConfigurationConstants;
import com.mujin.orm.handler.FillSupplier;
import com.mujin.orm.handler.InsertFillColumnHandler;
import com.mujin.orm.handler.UpdateFillColumnHandler;
import com.mujin.orm.handler.UpdateFillHandlerHolder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * ORM 自动配置类
 * <p>
 * 仅在 {@code mujin.orm.enabled=true} 且已注册 {@link MjOrmConfig} 时生效。
 *
 * @author mujin
 * @date 2025/12/27
 */
@Configuration
@AutoConfigureAfter(MjOrmConfig.class)
@ConditionalOnProperty(prefix = OrmConfigurationConstants.MJ_ORM_CONFIG_KEY, name = "enabled")
public class OrmAutoConfiguration {

    /**
     * @param config the config
     * @return MybatisPlusInterceptor
     * @date 2025/12/27
     */
    @Bean
    @ConditionalOnBean(MjOrmConfig.class)
    public MybatisPlusInterceptor mybatisPlusInterceptor(MjOrmConfig config) {
        return MybatisPlusInterceptorBuilder
                .create()
                .openPage(config.isOpenPageInterceptor())
                .openOptimisticLocker(config.isOptimisticLocker())
                .openBlockAttackInner(config.isBlockAttackInner())
                .build();
    }

    /**
     * 注入自动填充数据。
     * <p>
     * 传递方法引用（{@link FillSupplier}）而非调用结果：填充值在每次 insert / update 时才实时计算，
     * 避免 Bean 创建时取值导致填充值被冻结为启动时刻的值；
     * 排序后的更新处理器同时发布到 {@link UpdateFillHandlerHolder}，
     * 供 UpdateWrapperGenUtils 构建 UpdateWrapper 时复用同一批用户自定义填充类
     *
     * @return MybatisPlusMetaHandler
     * @date 2025/12/27
     */
    @Bean
    @ConditionalOnMissingBean
    public MybatisPlusMetaHandler mybatisPlusMetaHandler(ObjectProvider<InsertFillColumnHandler> insertFillColumnHandlers, ObjectProvider<UpdateFillColumnHandler> updateFillColumnHandlers) {
        List<InsertFillColumnHandler> insertHandlers = insertFillColumnHandlers
                .stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(InsertFillColumnHandler::getInsertFillOrder))
                .toList();
        List<UpdateFillColumnHandler> updateHandlers = updateFillColumnHandlers
                .stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(UpdateFillColumnHandler::getUpdateFillOrder))
                .collect(Collectors.toList());
        UpdateFillHandlerHolder.initUpdateHandlers(updateHandlers);
        return new MybatisPlusMetaHandler(
                insertHandlers.stream()
                        .<FillSupplier>map(handler -> handler::insertFill)
                        .collect(Collectors.toList()),
                updateHandlers.stream()
                        .<FillSupplier>map(handler -> handler::updateFill)
                        .collect(Collectors.toList())
        );
    }

    /**
     * 插件管理
     *
     * @author mujin
     * @date 2025/12/27
     */
    static class MybatisPlusInterceptorBuilder {
        private final MybatisPlusInterceptor interceptor;
        private boolean openPage;

        private MybatisPlusInterceptorBuilder(MybatisPlusInterceptor interceptor) {
            this.interceptor = interceptor;
        }

        protected static MybatisPlusInterceptorBuilder create() {
            return new MybatisPlusInterceptorBuilder(new MybatisPlusInterceptor());
        }

        protected MybatisPlusInterceptorBuilder openPage(boolean openPage) {
            this.openPage = openPage;
            return this;
        }

        protected MybatisPlusInterceptorBuilder openOptimisticLocker(boolean openOptimisticLocker) {
            if (openOptimisticLocker) {
                this.interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
            }
            return this;
        }

        protected MybatisPlusInterceptorBuilder openBlockAttackInner(boolean blockAttackInner) {
            if (blockAttackInner) {
                this.interceptor.addInnerInterceptor(new BlockAttackInnerInterceptor());
            }
            return this;
        }


        protected MybatisPlusInterceptor build() {
            if (this.openPage) {
                PaginationInnerInterceptor paginationInnerInterceptor = new PaginationInnerInterceptor();
                this.interceptor.addInnerInterceptor(paginationInnerInterceptor);
            }
            return this.interceptor;
        }

    }
}
