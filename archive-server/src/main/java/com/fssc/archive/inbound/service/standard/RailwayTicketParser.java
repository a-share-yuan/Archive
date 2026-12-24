package com.fssc.archive.inbound.service.standard;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class RailwayTicketParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.RAIL_TICKET;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        return builder()
                .voucherUniqueNo(required(document, "ElectronicInvoiceRailwayETicketNumber", "ETicketNumber"))
                .issueDate(date(document, "DateOfIssue"))
                .amount(decimal(document, "Fare", "TotalAmountExcludingTax"))
                .taxAmount(decimal(document, "TaxAmount"))
                .currency(currency(document))
                .sellerName(text(document, "NameOfSeller"))
                .sellerTin(text(document, "UnifiedSocialCreditCodeOfSeller"))
                .buyerName(text(document, "NameOfPurchaser"))
                .buyerTin(text(document, "UnifiedSocialCreditCodeOfPurchaser"))
                .build();
    }

    private static LocalDate date(Document document, String name) {
        String value = text(document, name);
        return value == null ? null : LocalDate.parse(value.substring(0, 10));
    }
}
