package com.fssc.archive.inbound.service.standard;

import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class BankStatementParser extends AbstractXbrlVoucherParser {

    @Override
    public StandardVoucherKind kind() {
        return StandardVoucherKind.BANK_STATEMENT;
    }

    @Override
    protected StandardVoucherDTO parseDocument(Document document) {
        String issuer = required(document, "IdentificationCodeOfIssuer");
        String branch = required(document, "NumberOfBankBranch");
        String account = required(document, "CustomerSettlementBankAccount");
        String year = required(document, "YearOfBankReconciliationStatement");
        String month = required(document, "MonthOfBankReconciliationStatement");
        return builder()
                .voucherUniqueNo(String.join("|", issuer, branch, account, year, month))
                .amount(decimal(document, "AccountBalanceAtTheEndOfReconciliationCycleAmount"))
                .currency(currency(document))
                .buyerName(text(document, "NameOfCustomerAccount"))
                .build();
    }
}
