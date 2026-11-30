package com.pixroom.common.exception;

import com.pixroom.common.api.Result;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Result<Object>> handleApi(ApiException e) {
        return ResponseEntity.status(e.getHttpStatus())
                .body(Result.error(e.getCode(), e.getMessage(), e.getData()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Object>> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        String message = fieldErrors.values().stream().findFirst().orElse("参数校验失败");
        return ResponseEntity.badRequest()
                .body(new Result<>(40001, message, Map.of("fieldErrors", fieldErrors)));
    }

    @ExceptionHandler({ConstraintViolationException.class, BindException.class})
    public ResponseEntity<Result<Object>> handleConstraint(Exception e) {
        String message = e instanceof BindException be
                ? be.getBindingResult().getFieldErrors().stream().findFirst().map(FieldError::getDefaultMessage).orElse("参数校验失败")
                : e.getMessage();
        return ResponseEntity.badRequest().body(Result.error(40001, message, null));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Object>> handleUnreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(Result.error(40001, "请求参数或请求格式错误", null));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Object>> handleUploadSize(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(413).body(Result.error(41301, "文件超过大小限制", null));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Object>> handleNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(404).body(Result.error(40401, "资源不存在", null));
    }

    /**
     * SSE/长连接客户端断开后容器会把响应标记为不可用；这里直接结束处理，
     * 避免再向 text/event-stream 写 JSON 错误体而触发二次异常。
     */
    @ExceptionHandler(org.springframework.web.context.request.async.AsyncRequestNotUsableException.class)
    public void clientDisconnected() {
        // no-op
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Object>> handleException(Exception e) {
        if (e instanceof ErrorResponse error) {
            int status = error.getStatusCode().value();
            String message = status >= 500 ? "服务器内部错误" : "请求失败";
            return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders())
                    .body(Result.error(status >= 500 ? 50001 : 40001, message, null));
        }
        log.error("未处理异常", e);
        return ResponseEntity.internalServerError().body(Result.error(50001, "服务器内部错误", null));
    }
}
