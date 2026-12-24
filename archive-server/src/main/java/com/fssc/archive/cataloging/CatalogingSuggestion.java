package com.fssc.archive.cataloging;

import java.util.List;

/**
 * 智能著录建议。所有字段均为待确认状态，调用方必须经人工核对后才能写入业务表。
 */
public record CatalogingSuggestion(String engine, String message, List<FieldSuggestion> fields) {

    public record FieldSuggestion(String code, String label, String value, double confidence, String status) {
    }
}
