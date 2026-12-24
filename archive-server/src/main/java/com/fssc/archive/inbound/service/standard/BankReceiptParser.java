package com.fssc.archive.inbound.service.standard;

import java.time.LocalDate;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class BankReceiptParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.BANK_RECEIPT;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        return builder()
                .voucherUniqueNo(required(document, "NumberOfBankElectronicReceipt", "IdentifyingCode"))
                .issueDate(date(document, "IssueDate"))
                .amount(decimal(document, "TransactionAmountInFigures"))
                .currency(currency(document))
                .buyerName(text(document, "AccountNameOfPayer"))
                .sellerName(text(document, "AccountNameOfPayee"))
                .build();
    }

    private static LocalDate date(Document document, String name) {
        String value = text(document, name);
        return value == null ? null : LocalDate.parse(value.substring(0, 10));
    }
}
