package com.fssc.archive.document.event;

public record AutoArchiveEvent(Long tenantId, String sourceType, Long sourceId) {
}
