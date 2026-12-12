package com.mujin.commons.lang.exception;


import com.mujin.commons.lang.code.BaseErrorCode;
import com.mujin.commons.lang.code.ErrorCodeDefinition;
import lombok.Getter;

import java.util.Arrays;

/**
 * 业务异常
 *
 * @author mujin
 * @date 2025/12/27
 */
@SuppressWarnings("unused")
public class BusinessException extends CommonsException {

    /**
     * 异常参数，用于国际化或动态错误信息替换
     */
    @Getter
    private final Object[] args;

    @Getter
    private final boolean strFormat;

    /**
     * 核心私有构造方法，统一处理逻辑
     *
     * @param errCode   异常编码
     * @param errMsg    异常消息
     * @param cause     异常对象
     * @param strFormat 国际化的配置是否包含 %s 中间字符串格式化，如果是则会将参数数组更改为逗号分割的一个整体数据
     * @param args      待国际化格式的参数
     */
    private BusinessException(ErrorCodeDefinition errCode, String errMsg, Throwable cause, boolean strFormat, Object... args) {
        super(errCode, errMsg, cause);
        // 防御性拷贝，防止外部修改数组内容
        this.args = (args != null) ? Arrays.copyOf(args, args.length) : null;
        this.strFormat = strFormat;
    }

    // ==================== 静态工厂方法 ====================

    /**
     * 基础业务异常（带动态参数）
     *
     * @param errMsg 异常消息
     * @param args   待国际化格式的参数
     */
    public static BusinessException of(String errMsg, Object... args) {
        return new BusinessException(BaseErrorCode.BUSINESS_ERROR, errMsg, null, false, args);
    }

    /**
     * 基础业务异常（带动态参数）
     *
     * @param errMsg    异常消息
     * @param strFormat 国际化的配置是否包含 %s 中间字符串格式化，如果是则会将参数数组更改为逗号分割的一个整体数据
     * @param args      待国际化格式的参数
     */
    public static BusinessException of(String errMsg, boolean strFormat, Object... args) {
        return new BusinessException(BaseErrorCode.BUSINESS_ERROR, errMsg, null, strFormat, args);
    }

    /**
     * 包装其他异常
     *
     * @param cause 异常对象
     */
    public static BusinessException of(Throwable cause) {
        // 修复空指针隐患
        String errMsg = (cause != null) ? cause.getMessage() : "未知系统异常";
        return new BusinessException(BaseErrorCode.BUSINESS_ERROR, errMsg, cause, false);
    }

    /**
     * 自定义错误码
     *
     * @param errCode 异常编码
     * @param errMsg  异常消息
     */
    public static BusinessException of(ErrorCodeDefinition errCode, String errMsg) {
        return new BusinessException(errCode, errMsg, null, false);
    }

    /**
     * 自定义错误码及包装异常
     *
     * @param errCode 异常编码
     * @param errMsg  异常消息
     * @param cause   异常对象
     */
    public static BusinessException of(ErrorCodeDefinition errCode, String errMsg, Throwable cause) {
        return new BusinessException(errCode, errMsg, cause, false);
    }

    /**
     * 自定义错误码及动态参数
     *
     * @param errCode   异常编码
     * @param errMsg    异常消息
     * @param strFormat 国际化的配置是否包含 %s 中间字符串格式化，如果是则会将参数数组更改为逗号分割的一个整体数据
     * @param args      待国际化格式的参数
     */
    public static BusinessException of(ErrorCodeDefinition errCode, String errMsg, boolean strFormat, Object... args) {
        return new BusinessException(errCode, errMsg, null, strFormat, args);
    }

    /**
     * 自定义错误码、动态参数及包装异常
     *
     * @param errCode   异常编码
     * @param errMsg    异常消息
     * @param cause     异常对象
     * @param strFormat 国际化的配置是否包含 %s 中间字符串格式化，如果是则会将参数数组更改为逗号分割的一个整体数据
     * @param args      待国际化格式的参数
     */
    public static BusinessException of(ErrorCodeDefinition errCode, String errMsg, Throwable cause, boolean strFormat, Object... args) {
        return new BusinessException(errCode, errMsg, cause, strFormat, args);
    }

}
