package com.fssc.archive.inbound.service.standard;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class FiscalReceiptParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.FISCAL_RECEIPT;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        return builder()
                .voucherUniqueNo(required(document, "EInvoiceID"))
                .issueDate(date(document, "IssueDate"))
                .amount(decimal(document, "TotalAmount"))
                .currency(currency(document))
                .buyerName(text(document, "PayerPartyName"))
                .buyerTin(text(document, "PayerPartyCode"))
                .sellerName(text(document, "InvoicingPartyName"))
                .sellerTin(text(document, "InvoicingPartyCode"))
                .build();
    }

    private static LocalDate date(Document document, String name) {
        String value = text(document, name);
        return value == null ? null : LocalDate.parse(value.substring(0, 10));
    }
}
