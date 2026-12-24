package com.fssc.archive.inbound.service.standard;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class FlightItineraryParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.FLIGHT_ITINERARY;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        return builder()
                .voucherUniqueNo(required(document, "ElectronicInvoiceAirTransportReceiptNumber", "ETicketNumber"))
                .issueDate(date(document, "IssueDate"))
                .amount(decimal(document, "TotalAmount"))
                .taxAmount(decimal(document, "VatTaxAmount"))
                .currency(currency(document))
                .sellerName(text(document, "IssueParty"))
                .buyerName(text(document, "NameOfPurchaser"))
                .buyerTin(text(document, "UnifiedSocialCreditCodeOfPurchaser"))
                .build();
    }

    private static LocalDate date(Document document, String name) {
        String value = text(document, name);
        return value == null ? null : LocalDate.parse(value.substring(0, 10));
    }
}
