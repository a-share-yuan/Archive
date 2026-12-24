package com.fssc.archive.auth;

/** 认证异常（照搬 BCP BcpAuthException）。 */
public class AuthException extends RuntimeException {
    public AuthException(String msg) { super(msg); }
}
