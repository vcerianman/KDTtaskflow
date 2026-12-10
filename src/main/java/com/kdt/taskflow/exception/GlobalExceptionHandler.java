package com.kdt.taskflow.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.connector.ClientAbortException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Gom xử lý lỗi về một chỗ để mọi endpoint trả JSON lỗi nhất quán.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 404 — không tìm thấy tài nguyên. */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex,
            HttpServletRequest req) {
        ApiError body = ApiError.of(404, "Not Found", ex.getMessage(), req.getRequestURI());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
    }

    /** 400 — dữ liệu gửi lên không hợp lệ (Bean Validation). */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex,
            HttpServletRequest req) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.put(fe.getField(), fe.getDefaultMessage());
        }
        ApiError body = ApiError.validation("Not Valid Data", req.getRequestURI(), fieldErrors);
        return ResponseEntity.badRequest().body(body);
    }

    /** 400 — Tham số / logic gửi lên không hợp lệ. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex,
            HttpServletRequest req) {
        ApiError body = ApiError.of(400, "Bad Request", ex.getMessage(), req.getRequestURI());
        return ResponseEntity.badRequest().body(body);
    }

    /** 429 — Vượt quá giới hạn tần suất request. */
    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiError> handleRateLimit(RateLimitExceededException ex,
            HttpServletRequest req) {
        ApiError body = ApiError.of(429, "Too Many Requests", ex.getMessage(), req.getRequestURI());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(body);
    }

    /** 403 — Không có quyền truy cập. */
    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex,
            HttpServletRequest req) {
        ApiError body = ApiError.of(403, "Forbidden", ex.getMessage(), req.getRequestURI());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    /** Client ngắt kết nối (đóng tab / reload khi đang mở SSE stream). */
    @ExceptionHandler({ AsyncRequestNotUsableException.class, ClientAbortException.class })
    public ResponseEntity<Void> handleClientDisconnect(Exception ex, HttpServletRequest req) {
        log.debug("Client disconnected at URL: {} ({})", req.getRequestURI(), ex.getMessage());
        return null;
    }

    /** 500 — lỗi ngoài dự kiến (lưới an toàn cuối cùng). */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleGeneric(
            Exception ex,
            HttpServletRequest req,
            HttpServletResponse res) {

        if (isClientDisconnect(ex)
                || res.isCommitted()
                || MediaType.TEXT_EVENT_STREAM_VALUE.equalsIgnoreCase(res.getContentType())) {
            log.debug("Ignoring disconnected/SSE stream exception at URL: {} ({})",
                    req.getRequestURI(), ex.getMessage());
            return null;
        }

        log.error("Internal server error at URL: {}", req.getRequestURI(), ex);
        String detailMessage = (ex.getMessage() != null && !ex.getMessage().isBlank())
                ? ex.getMessage()
                : "The great server has fallen!";
        ApiError body = ApiError.of(500, "Internal Server Error", detailMessage, req.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    private boolean isClientDisconnect(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof ClientAbortException || current instanceof AsyncRequestNotUsableException) {
                return true;
            }
            if (current instanceof IOException ioEx && ioEx.getMessage() != null) {
                String msg = ioEx.getMessage().toLowerCase();
                if (msg.contains("broken pipe") || msg.contains("connection reset")) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }
}