package com.pixroom.common.exception;

/**
 * 业务异常：code 为对外错误码，httpStatus 为 HTTP 状态。
 */
public class ApiException extends RuntimeException {

    private final int code;
    private final int httpStatus;
    private final Object data;

    public ApiException(int code, int httpStatus, String message) {
        this(code, httpStatus, message, null);
    }

    public ApiException(int code, int httpStatus, String message, Object data) {
        super(message);
        this.code = code;
        this.httpStatus = httpStatus;
        this.data = data;
    }

    public int getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public Object getData() {
        return data;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(40001, 400, message);
    }

    public static ApiException unauthorized() {
        return new ApiException(40101, 401, "未登录或登录已过期");
    }

    public static ApiException forbidden() {
        return new ApiException(40301, 403, "没有权限执行该操作");
    }

    public static ApiException notFound(String message) {
        return new ApiException(40401, 404, message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(40901, 409, message);
    }

    public static ApiException duplicate(String message) {
        return new ApiException(40902, 409, message);
    }

    /** 40903：同一活动/请求正在处理中，稍后重试即可。 */
    public static ApiException processing(String message) {
        return new ApiException(40903, 409, message);
    }

    /** 40904：资源存在，但当前状态不允许该操作（白天观星、未到反应点、章节不匹配等）。 */
    public static ApiException stateConflict(String message) {
        return new ApiException(40904, 409, message);
    }

    /** 42200：用户上传或媒体文件不合法（格式、内容、归属除外）。 */
    public static ApiException invalidMedia(String message) {
        return new ApiException(42200, 422, message);
    }

    /** 42201：模型输出不合法；仅此含义，前端可安全重试。 */
    public static ApiException invalidModelOutput(String message) {
        return new ApiException(42201, 422, message);
    }

    /** 42401：模型/视觉/语音能力当前不可用。 */
    public static ApiException aiUnavailable(String message) {
        return new ApiException(42401, 424, message);
    }

    /** 40801：模型响应超时。 */
    public static ApiException modelTimeout() {
        return new ApiException(40801, 408, "模型响应超时，可以重试");
    }

    /** 42902：本次共同活动的模型反应次数已用完。 */
    public static ApiException reactionBudgetExhausted(String message) {
        return new ApiException(42902, 429, message);
    }

    public static ApiException fileTooLarge() {
        return new ApiException(41301, 413, "文件超过大小限制");
    }

    public static ApiException fileTooLarge(String message) {
        return new ApiException(41301, 413, message);
    }

    public static ApiException unsupportedType() {
        return new ApiException(41501, 415, "只支持 PNG/JPEG 图片");
    }

    public static ApiException tooManyRequests(String message) {
        return new ApiException(42901, 429, message);
    }

    public static ApiException aiUnavailable() {
        return new ApiException(1001, 200, "AI 未配置，已切换到离线陪伴模式");
    }
}
