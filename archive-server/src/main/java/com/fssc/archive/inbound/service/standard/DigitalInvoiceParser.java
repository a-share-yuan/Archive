package com.fssc.archive.inbound.service.standard;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class DigitalInvoiceParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.DIGITAL_INVOICE;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        return builder()
                .voucherUniqueNo(required(document, "InvoiceNumber"))
                .issueDate(date(document, "RequestTime", "IssueDate"))
                .amount(decimal(document, "TotalTax-includedAmount", "TotalAmount"))
                .taxAmount(decimal(document, "TotalTaxAm", "TaxAmount"))
                .currency(currency(document))
                .sellerName(text(document, "SellerName"))
                .sellerTin(text(document, "SellerIdNum"))
                .buyerName(text(document, "BuyerName"))
                .buyerTin(text(document, "BuyerIdNum"))
                .build();
    }

    private static LocalDate date(Document document, String... names) {
        String value = text(document, names);
        return value == null ? null : LocalDate.parse(value.substring(0, 10));
    }
}
