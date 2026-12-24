package com.fssc.archive.inbound.enums;

import java.util.Arrays;

public enum StandardVoucherKind {
    DIGITAL_INVOICE("全面数字化的电子发票"),
    RAIL_TICKET("铁路电子客票"),
    FLIGHT_ITINERARY("航空运输电子客票行程单"),
    FISCAL_RECEIPT("财政电子票据"),
    BANK_RECEIPT("银行电子回单"),
    BANK_STATEMENT("银行电子对账单");

    private final String label;

    StandardVoucherKind(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static StandardVoucherKind fromCode(String value) {
        return Arrays.stream(values())
                .filter(kind -> kind.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("不支持的电子凭证品类：" + value));
    }
}
