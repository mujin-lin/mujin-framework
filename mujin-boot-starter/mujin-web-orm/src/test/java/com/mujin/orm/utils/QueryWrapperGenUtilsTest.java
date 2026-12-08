package com.mujin.orm.utils;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.mujin.commons.mybatis.annotations.SearchColumn;
import com.mujin.commons.mybatis.annotations.SearchColumnGroup;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link QueryWrapperGenUtils} 回退反射分支的单元测试
 * <p>
 * 测试 DTO 均为未被 MyBatis-Plus 注册的普通搜索模板对象，固定走反射分支；
 * 断言基于 {@code wrapper.getSqlSegment()}，MP 参数占位为
 * {@code #{ew.paramNameValuePairs.MPGENVALx}}，故一律用 contains 而非全等
 *
 * @author mujin
 * @date 2026/12/08
 */
class QueryWrapperGenUtilsTest {

    /**
     * 默认 OR 组 + 其他单列字段：组条件被括号包裹为整体，与其他字段以 AND 连接
     */
    @Test
    void orGroupWithOtherField() {
        KeywordDto dto = new KeywordDto();
        dto.setKeyword("张");
        dto.setStatus(1);
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        assertTrue(segment.contains("(user_name LIKE"), "segment: " + segment);
        assertTrue(segment.contains("OR nick_name LIKE"), "segment: " + segment);
        assertTrue(segment.contains("AND status ="), "segment: " + segment);
        // OR 组作为整体被括号包裹：右括号必须出现在第二列条件之后
        int open = segment.indexOf("(user_name LIKE");
        int orIdx = segment.indexOf("OR nick_name LIKE");
        int close = segment.indexOf(')', orIdx);
        assertTrue(open >= 0 && close > orIdx, "segment: " + segment);
    }

    /**
     * AND 组：多列条件平铺，无多余嵌套括号包裹该组
     */
    @Test
    void andGroupFlat() {
        AndKeywordDto dto = new AndKeywordDto();
        dto.setKeyword("张");
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        int userIdx = segment.indexOf("user_name LIKE");
        int andIdx = segment.indexOf("AND nick_name LIKE");
        assertTrue(userIdx >= 0, "segment: " + segment);
        assertTrue(andIdx > userIdx, "segment: " + segment);
        // 组条件平铺：除 getSqlSegment 自身的最外层括号外，无多余嵌套括号包裹该组
        assertEquals(segment.indexOf('('), segment.lastIndexOf('('), "segment: " + segment);
    }

    /**
     * like = false 时组内各列生成 eq 而非 like
     */
    @Test
    void groupEqWhenLikeFalse() {
        EqKeywordDto dto = new EqKeywordDto();
        dto.setKeyword("张");
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        assertTrue(segment.contains("user_name ="), "segment: " + segment);
        assertFalse(segment.contains("user_name LIKE"), "segment: " + segment);
    }

    /**
     * 同一字段同时标注 @SearchColumnGroup 与 @SearchColumn 时组优先：只出现组列名
     */
    @Test
    void groupTakesPrecedenceOverSearchColumn() {
        BothKeywordDto dto = new BothKeywordDto();
        dto.setKeyword("张");
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        assertTrue(segment.contains("user_name LIKE"), "segment: " + segment);
        assertTrue(segment.contains("nick_name LIKE"), "segment: " + segment);
        assertFalse(segment.contains("remark"), "segment: " + segment);
    }

    /**
     * @SearchColumnGroup value 为空数组时视为未标注，回退 @SearchColumn 单列行为
     */
    @Test
    void emptyGroupFallsBackToSearchColumn() {
        EmptyGroupDto dto = new EmptyGroupDto();
        dto.setKeyword("张");
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        assertTrue(segment.contains("remark LIKE"), "segment: " + segment);
        assertFalse(segment.contains("user_name"), "segment: " + segment);
    }

    /**
     * 组字段值为空白字符串时不生成任何组条件
     */
    @Test
    void blankValueSkipsGroup() {
        KeywordDto dto = new KeywordDto();
        dto.setKeyword(" ");
        dto.setStatus(1);
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(dto).getSqlSegment();
        assertFalse(segment.contains("user_name"), "segment: " + segment);
        assertFalse(segment.contains("nick_name"), "segment: " + segment);
        assertTrue(segment.contains("status ="), "segment: " + segment);
    }

    /**
     * 实体分支：MP 注册实体的默认 OR 组，组条件被括号包裹为整体，其他字段以 AND 连接
     */
    @Test
    void entityBranchOrGroup() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, TestEntity.class);
        TestEntity entity = new TestEntity();
        entity.setKeyword("张");
        entity.setStatus(1);
        String segment = QueryWrapperGenUtils.createPageWrapper2Field(entity).getSqlSegment();
        assertTrue(segment.contains("(real_name LIKE"), "segment: " + segment);
        assertTrue(segment.contains("OR nick_name LIKE"), "segment: " + segment);
        assertTrue(segment.contains("AND status ="), "segment: " + segment);
        // OR 组作为整体被括号包裹：右括号必须出现在第二列条件之后
        int open = segment.indexOf("(real_name LIKE");
        int orIdx = segment.indexOf("OR nick_name LIKE");
        int close = segment.indexOf(')', orIdx);
        assertTrue(open >= 0 && close > orIdx, "segment: " + segment);
    }

    /**
     * MP 注册实体：keyword 标注多列 OR 组（列名直接用真实列名，不做属性->列映射）
     */
    @TableName("test_user")
    static class TestEntity {

        @TableId
        private Long id;

        @SearchColumnGroup(value = {"real_name", "nick_name"})
        private String keyword;

        private Integer status;

        public Long getId() {
            return id;
        }

        public void setId(Long id) {
            this.id = id;
        }

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }

        public Integer getStatus() {
            return status;
        }

        public void setStatus(Integer status) {
            this.status = status;
        }
    }

    /**
     * 默认 OR 组 + 单列字段的搜索模板
     */
    static class KeywordDto {

        @SearchColumnGroup(value = {"user_name", "nick_name"})
        private String keyword;

        @SearchColumn("status")
        private Integer status;

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }

        public Integer getStatus() {
            return status;
        }

        public void setStatus(Integer status) {
            this.status = status;
        }
    }

    /**
     * AND 逻辑组搜索模板
     */
    static class AndKeywordDto {

        @SearchColumnGroup(value = {"user_name", "nick_name"}, logic = SearchColumnGroup.Logic.AND)
        private String keyword;

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }
    }

    /**
     * like = false 的精确匹配组搜索模板
     */
    static class EqKeywordDto {

        @SearchColumnGroup(value = {"user_name", "nick_name"}, like = false)
        private String keyword;

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }
    }

    /**
     * 同时标注 @SearchColumnGroup 与 @SearchColumn 的搜索模板（组应优先）
     */
    static class BothKeywordDto {

        @SearchColumnGroup(value = {"user_name", "nick_name"})
        @SearchColumn("remark")
        private String keyword;

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }
    }

    /**
     * 空数组组注解 + @SearchColumn 的搜索模板（应回退单列）
     */
    static class EmptyGroupDto {

        @SearchColumnGroup(value = {})
        @SearchColumn("remark")
        private String keyword;

        public String getKeyword() {
            return keyword;
        }

        public void setKeyword(String keyword) {
            this.keyword = keyword;
        }
    }
}
