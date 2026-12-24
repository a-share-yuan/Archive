package com.fssc.archive.cataloging;

/**
 * 智能著录抽取入参：二选一，粘贴文本或上传文件内容（Base64）。
 */
public record CatalogingAssistRequest(String fileName, String contentBase64, String text) {
}
