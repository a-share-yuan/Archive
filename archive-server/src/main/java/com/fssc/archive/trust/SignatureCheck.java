package com.fssc.archive.trust;

public record SignatureCheck(String status, String message) {

    public static final String PASS = "PASS";
    public static final String WARN = "WARN";
    public static final String FAIL = "FAIL";
    public static final String UNSIGNED = "UNSIGNED";
    public static final String UNSUPPORTED = "UNSUPPORTED";
}
