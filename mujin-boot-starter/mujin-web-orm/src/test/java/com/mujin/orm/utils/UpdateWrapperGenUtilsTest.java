package com.mujin.orm.utils;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.mujin.commons.lang.exception.FrameworkException;
import com.mujin.orm.dto.AutoFillDto;
import com.mujin.orm.handler.UpdateFillColumnHandler;
import com.mujin.orm.handler.UpdateFillHandlerHolder;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link UpdateWrapperGenUtils#appendUpdateAutoFill} 追加式 update 自动填充的单元测试
 * <p>
 * 断言基于 {@code wrapper.getSqlSet()} 与 {@code wrapper.getParamNameValuePairs()}，
 * MP 参数占位为 {@code #{ew.paramNameValuePairs.MPGENVALx}}，故 SQL 片段一律用 contains 而非全等；
 * 填充值只应出现在参数表中（参数化），不应以字面值拼进 SQL
 *
 * @author mujin
 * @date 2026/12/11
 */
class UpdateWrapperGenUtilsTest {

    private static final String AUTO_UPDATE_BY = "auto-caller";

    private static final LocalDateTime AUTO_UPDATE_TIME = LocalDateTime.of(2026, 12, 11, 10, 30, 0);

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, FillEntity.class);
    }

    @BeforeEach
    void registerHandlers() {
        UpdateFillHandlerHolder.initUpdateHandlers(List.of(
                new FixedFillHandler(AutoFillDto.builder()
                        .fillColumnName("updateBy").fillVal(AUTO_UPDATE_BY).fillClass(String.class).build()),
                new FixedFillHandler(AutoFillDto.builder()
                        .fillColumnName("updateTime").fillVal(AUTO_UPDATE_TIME).fillClass(LocalDateTime.class).build())));
    }

    @AfterEach
    void resetHandlers() {
        UpdateFillHandlerHolder.initUpdateHandlers(null);
    }

    /**
     * UpdateWrapper：手动 set 过的填充列跳过不覆盖（不重复出现、值不被替换），其余填充列正常追加
     */
    @Test
    void updateWrapperSkipsManuallySetFillColumn() {
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1).set("update_by", "manual-caller");
        UpdateWrapper<FillEntity> result = UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        assertSame(wrapper, result, "填充后应返回原 wrapper 以支持链式调用");
        String sqlSet = wrapper.getSqlSet();
        assertEquals(1, countOccurrences(sqlSet, "update_by="), "sqlSet: " + sqlSet);
        assertTrue(sqlSet.contains("update_time="), "sqlSet: " + sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue("manual-caller"));
        assertFalse(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_BY));
    }

    /**
     * UpdateWrapper：未手动 set 时追加全部填充列，原有 set 数据保持不变
     */
    @Test
    void updateWrapperAppendsAllFillColumns() {
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1).set("name", "original");
        UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("name="), "sqlSet: " + sqlSet);
        assertTrue(sqlSet.contains("update_by=#{"), "填充值应参数化, sqlSet: " + sqlSet);
        assertTrue(sqlSet.contains("update_time="), "sqlSet: " + sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue("original"));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_BY));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_TIME));
    }

    /**
     * LambdaUpdateWrapper：追加填充列且填充值参数化（不拼字面值）
     */
    @Test
    void lambdaUpdateWrapperAppendsFillColumns() {
        LambdaUpdateWrapper<FillEntity> wrapper = new LambdaUpdateWrapper<>(FillEntity.class);
        wrapper.eq(FillEntity::getId, 1).set(FillEntity::getName, "original");
        LambdaUpdateWrapper<FillEntity> result = UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        assertSame(wrapper, result, "填充后应返回原 wrapper 以支持链式调用");
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("update_by=#{"), "填充值应参数化, sqlSet: " + sqlSet);
        assertTrue(sqlSet.contains("update_time=#{"), "填充值应参数化, sqlSet: " + sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_BY));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_TIME));
    }

    /**
     * LambdaUpdateWrapper：手动 set 过的填充列跳过不覆盖，其余填充列正常追加
     */
    @Test
    void lambdaUpdateWrapperSkipsManuallySetFillColumn() {
        LambdaUpdateWrapper<FillEntity> wrapper = new LambdaUpdateWrapper<>(FillEntity.class);
        wrapper.eq(FillEntity::getId, 1).set(FillEntity::getUpdateBy, "manual-caller");
        UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        String sqlSet = wrapper.getSqlSet();
        assertEquals(1, countOccurrences(sqlSet, "update_by="), "sqlSet: " + sqlSet);
        assertTrue(sqlSet.contains("update_time="), "sqlSet: " + sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().containsValue("manual-caller"));
        assertFalse(wrapper.getParamNameValuePairs().containsValue(AUTO_UPDATE_BY));
    }

    /**
     * 无 where 条件：抛 {@link FrameworkException} 防全表更新，且拒绝填充时 wrapper 保持原样
     */
    @Test
    void noWhereConditionThrows() {
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.set("name", "original");
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class));
        assertFalse(wrapper.getSqlSet().contains("update_by"), "拒绝填充时 wrapper 应保持原样: " + wrapper.getSqlSet());
    }

    /**
     * LambdaUpdateWrapper 无 where 条件：同样抛 {@link FrameworkException}
     */
    @Test
    void lambdaNoWhereConditionThrows() {
        LambdaUpdateWrapper<FillEntity> wrapper = new LambdaUpdateWrapper<>(FillEntity.class);
        wrapper.set(FillEntity::getName, "original");
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class));
    }

    /**
     * wrapper / entityClass 为 null：抛 {@link FrameworkException}
     */
    @Test
    void nullArgumentsThrow() {
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1);
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, null));
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill((UpdateWrapper<FillEntity>) null, FillEntity.class));
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill((LambdaUpdateWrapper<FillEntity>) null, FillEntity.class));
    }

    /**
     * 实体未在 MyBatis-Plus 注册（无 TableInfo）：抛 {@link FrameworkException}
     */
    @Test
    void unregisteredEntityThrows() {
        UpdateWrapper<Object> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1);
        assertThrows(FrameworkException.class,
                () -> UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, Object.class));
    }

    /**
     * 无填充处理器：静默跳过，wrapper 不被改动
     */
    @Test
    void emptyHandlersLeavesWrapperUntouched() {
        UpdateFillHandlerHolder.initUpdateHandlers(null);
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1).set("name", "original");
        String before = wrapper.getSqlSet();
        UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        assertEquals(before, wrapper.getSqlSet());
    }

    /**
     * nullVal(true) 的处理器：显式写入 null 参数（而非跳过该列）
     */
    @Test
    void nullFillValueWritesNullParam() {
        UpdateFillHandlerHolder.initUpdateHandlers(List.of(new FixedFillHandler(AutoFillDto.builder()
                .fillColumnName("updateBy").fillClass(Object.class).nullVal(true).build())));
        UpdateWrapper<FillEntity> wrapper = new UpdateWrapper<>();
        wrapper.eq("id", 1);
        UpdateWrapperGenUtils.appendUpdateAutoFill(wrapper, FillEntity.class);
        String sqlSet = wrapper.getSqlSet();
        assertTrue(sqlSet.contains("update_by=#{"), "sqlSet: " + sqlSet);
        assertTrue(wrapper.getParamNameValuePairs().values().stream().anyMatch(Objects::isNull),
                "应写入 null 参数: " + wrapper.getParamNameValuePairs());
    }

    /**
     * 统计 token 在文本中出现的次数（用于断言同一列不被重复 set）
     *
     * @param text  文本
     * @param token 统计目标
     * @return 出现次数
     */
    private static int countOccurrences(String text, String token) {
        return text.split(Pattern.quote(token), -1).length - 1;
    }

    /**
     * 固定返回预构建 {@link AutoFillDto} 的测试处理器
     */
    private static class FixedFillHandler implements UpdateFillColumnHandler {

        private final AutoFillDto fillDto;

        FixedFillHandler(AutoFillDto fillDto) {
            this.fillDto = fillDto;
        }

        @Override
        public AutoFillDto updateFill() {
            return fillDto;
        }

        @Override
        public String getFillColumnName() {
            return fillDto.getFillColumnName();
        }

        @Override
        public int getUpdateFillOrder() {
            return 0;
        }
    }

    /**
     * MP 注册实体：updateBy / updateTime 为 update 自动填充列
     */
    @TableName("test_fill")
    static class FillEntity {

        @TableId
        private Long id;

        private String name;

        @TableField(fill = FieldFill.UPDATE)
        private String updateBy;

        @TableField(fill = FieldFill.UPDATE)
        private LocalDateTime updateTime;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getUpdateBy() {
            return updateBy;
        }

        public void setUpdateBy(String updateBy) {
            this.updateBy = updateBy;
        }

        public LocalDateTime getUpdateTime() {
            return updateTime;
        }

        public void setUpdateTime(LocalDateTime updateTime) {
            this.updateTime = updateTime;
        }
    }
}
