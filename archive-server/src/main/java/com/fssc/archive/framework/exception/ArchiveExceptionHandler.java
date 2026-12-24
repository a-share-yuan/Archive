package com.fssc.archive.framework.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.Result;
import com.fssc.archive.common.exception.BizException;

import lombok.extern.slf4j.Slf4j;

/**
 * 全局异常处理 —— 统一错误响应体。
 *
 * <p><b>与会计系统一致</b>：前端响应拦截器按 {@code code != 0} 判失败，
 * 两个系统返回结构必须一致，否则档案前端复用会计系统拦截器会误判。
 */
@Slf4j
@RestControllerAdvice
public class ArchiveExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ArchiveExceptionHandler.class);

    /** 业务异常 */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException ex) {
        LOG.warn("档案系统业务异常: {} - {}", ex.getCode(), ex.getMessage());
        return Result.fail(ex.getCode(), ex.getMessage());
    }

    /** 认证异常（登录/口令策略） */
    @ExceptionHandler(com.fssc.archive.auth.AuthException.class)
    public Result<Void> handleAuth(com.fssc.archive.auth.AuthException ex) {
        LOG.warn("档案系统认证失败: {}", ex.getMessage());
        return Result.fail(ErrorCode.UNAUTHORIZED.getCode(), ex.getMessage());
    }

    /** 参数校验异常（含密码策略 IllegalArgumentException） */
    @ExceptionHandler(IllegalArgumentException.class)
    public Result<Void> handleIllegalArg(IllegalArgumentException ex) {
        return Result.fail(ErrorCode.PARAM_INVALID.getCode(), ex.getMessage());
    }

    /** 参数校验异常 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValid(MethodArgumentNotValidException ex) {
        String msg = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getField() + ": " + e.getDefaultMessage())
                .findFirst()
                .orElse("参数不合法");
        return Result.fail(ErrorCode.PARAM_INVALID.getCode(), msg);
    }

    /**
     * 路径不存在：必须与真实系统故障区分开。
     *
     * <p>没有这条规则时 {@link #handleOther} 会把 {@code NoResourceFoundException}
     * 一并包成 HTTP 200 + {@code code=500“系统异常”}，路径拼错与线上故障同形，排障成本极高。
     * 这里返回 HTTP 404 与可定位的 msg。</p>
     */
    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    public ResponseEntity<Result<Void>> handleNotFound(Exception ex) {
        String path = ex instanceof org.springframework.web.servlet.resource.NoResourceFoundException nrf
                ? nrf.getResourcePath() : null;
        LOG.warn("档案系统请求了不存在的端点: {}", ex.getMessage());
        String msg = "接口不存在" + (path == null || path.isBlank() ? "" : "：" + path) + "，请核对请求地址";
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.fail(ErrorCode.NOT_FOUND.getCode(), msg));
    }

    /**
     * 请求体缺失或 JSON 格式错误。
     *
     * <p>用错 Content-Type、漏传 body 都属<b>调用方参数问题</b>；没有这条规则时会落到
     * {@link #handleOther} 包成 HTTP 200 + {@code code=500“系统异常”}，
     * 与真实系统故障同形（现场「纯接口调用返回系统异常」即此）。</p>
     */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleUnreadableBody(
            org.springframework.http.converter.HttpMessageNotReadableException ex) {
        LOG.warn("档案系统请求体不可读: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.PARAM_INVALID.getCode(),
                        "请求体缺失或格式不正确：请以 JSON 提交并带上必填字段"));
    }

    /** Content-Type 不受支持（如漏了 application/json）：同样是参数问题，不能记成 500 */
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMediaType(
            org.springframework.web.HttpMediaTypeNotSupportedException ex) {
        LOG.warn("档案系统不支持的 Content-Type: {}", ex.getContentType());
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(Result.fail(ErrorCode.PARAM_INVALID.getCode(),
                        "Content-Type 不支持，请使用 application/json"));
    }

    /** 兜底 */
    @ExceptionHandler(Exception.class)
    public Result<Void> handleOther(Exception ex) {
        LOG.error("档案系统未捕获异常", ex);
        return Result.fail(ErrorCode.SYSTEM_ERROR.getCode(), "系统异常，请联系管理员");
    }
}
