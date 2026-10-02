package com.xihack.vocational.common;

public enum ErrorCode {
    INVALID_PARAMETER("参数错误"),
    RESOURCE_NOT_FOUND("资源不存在"),
    BUSINESS_ERROR("业务处理失败"),
    INTERNAL_ERROR("系统内部错误");

    private final String message;

    ErrorCode(String message) {
        this.message = message;
    }

    public String getMessage() {
        return message;
    }
}
