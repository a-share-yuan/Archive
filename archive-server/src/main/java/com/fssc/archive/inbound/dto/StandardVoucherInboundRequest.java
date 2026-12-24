package com.fssc.archive.inbound.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StandardVoucherInboundRequest(
        @NotBlank @Size(max = 32) String kind,
        @Size(max = 64) String voucherNo,
        @Size(max = 128) String sourceFileId,
        @NotBlank String contentBase64) {
}
