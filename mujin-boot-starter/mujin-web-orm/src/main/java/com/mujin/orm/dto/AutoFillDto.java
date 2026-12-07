package com.mujin.orm.dto;


import cn.hutool.core.util.ObjectUtil;
import com.mujin.commons.lang.exception.FrameworkException;
import lombok.Data;

/**
 * 自动注入的配置信息
 *
 * @author mujin
 * @date 2025/12/27 21:31
 */
@Data
public class AutoFillDto {
    /**
     * 自动注入的列名
     */
    private String fillColumnName;
    /**
     * 自动注入的值
     */
    private Object fillVal;
    /**
     * 自动注入数据的class对象
     */
    private Class<Object> fillClass;

    /**
     * value值是否能为null
     */
    private boolean nullVal;


    private AutoFillDto() {
    }

    public static Builder builder() {
        return new Builder(new AutoFillDto());
    }


    public static class Builder {

        private final AutoFillDto fillDto;

        public Builder(AutoFillDto fillDto) {
            this.fillDto = fillDto;
        }

        public Builder fillColumnName(String fillColumnName) {
            this.fillDto.fillColumnName = fillColumnName;
            return this;
        }

        public Builder fillVal(Object fillVal) {
            this.fillDto.fillVal = fillVal;
            return this;
        }

        @SuppressWarnings("unchecked")
        public Builder fillClass(Class fillClass) {
            this.fillDto.fillClass = fillClass;
            return this;
        }

        public Builder nullVal(boolean nullVal) {
            this.fillDto.nullVal = nullVal;
            return this;
        }

        public AutoFillDto build() {
            // fillClass / fillColumnName 任何场景都必须非空（原逻辑用 && 连接，fillVal 非空时会漏过校验）
            if (ObjectUtil.hasNull(this.fillDto.fillClass, this.fillDto.fillColumnName)) {
                throw new FrameworkException(String.format(
                        "Failed to build AutoFillDto: fillClass and fillColumnName must not be null, column name: [%s]",
                        this.fillDto.fillColumnName));
            }
            if (!this.fillDto.nullVal && this.fillDto.fillVal == null) {
                throw new FrameworkException(String.format(
                        "Failed to build AutoFillDto: fillVal must not be null for column [%s] "
                                + "(set nullVal(true) to allow a null value)", this.fillDto.fillColumnName));
            }
            return this.fillDto;
        }
    }

}
