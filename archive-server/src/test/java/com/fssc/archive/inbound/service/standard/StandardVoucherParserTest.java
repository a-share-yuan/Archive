package com.fssc.archive.inbound.service.standard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

import com.fssc.archive.inbound.enums.StandardVoucherKind;

class StandardVoucherParserTest {

    private final StandardVoucherParserRegistry registry = new StandardVoucherParserRegistry(List.of(
            new DigitalInvoiceParser(), new RailwayTicketParser(), new FlightItineraryParser(),
            new FiscalReceiptParser(), new BankReceiptParser(), new BankStatementParser()));

    static Stream<Arguments> officialSamples() {
        return Stream.of(
                Arguments.of(StandardVoucherKind.DIGITAL_INVOICE, "digital-invoice.xml", "22442000000921291350"),
                Arguments.of(StandardVoucherKind.RAIL_TICKET, "railway-ticket.xml", "1000100255T2119012345"),
                Arguments.of(StandardVoucherKind.FLIGHT_ITINERARY, "flight-itinerary.xml", "12345678901234567891"),
                Arguments.of(StandardVoucherKind.FISCAL_RECEIPT, "fiscal-receipt.xml", "2800070000-12103000"),
                Arguments.of(StandardVoucherKind.BANK_RECEIPT, "bank-receipt.xml", "201903039029660024300000000001"),
                Arguments.of(StandardVoucherKind.BANK_STATEMENT, "bank-statement.xml", "C1030311000455|001|62XX000000010001|2021|08"));
    }

    @ParameterizedTest
    @MethodSource("officialSamples")
    void parsesOfficialSamples(StandardVoucherKind kind, String fixture, String uniqueNo) throws Exception {
        String xml = Files.readString(new ClassPathResource("vouchers/" + fixture).getFile().toPath(), StandardCharsets.UTF_8);
        var parsed = registry.get(kind).parse(xml);
        assertEquals(uniqueNo, parsed.voucherUniqueNo());
        assertNotNull(parsed.amount());
        assertFalse(parsed.amount().signum() < 0);
    }

    @ParameterizedTest
    @MethodSource("officialSamples")
    void rejectsDoctypeAndExternalEntities(StandardVoucherKind kind, String fixture, String uniqueNo) throws Exception {
        String xml = Files.readString(new ClassPathResource("vouchers/" + fixture).getFile().toPath(), StandardCharsets.UTF_8);
        String malicious = "<!DOCTYPE xbrli:xbrl [<!ENTITY external SYSTEM \"file:///etc/passwd\">]>"
                + xml.replace("?>", "?>&external;");
        assertThrows(IllegalArgumentException.class, () -> registry.get(kind).parse(malicious));
    }

    @ParameterizedTest
    @MethodSource("officialSamples")
    void rejectsNonXbrlDocuments(StandardVoucherKind kind, String fixture, String uniqueNo) {
        assertThrows(IllegalArgumentException.class, () -> registry.get(kind).parse("<root/>"));
    }
}
