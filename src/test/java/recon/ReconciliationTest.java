package recon;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import recon.model.Row;
import recon.util.PaymentParser;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static recon.service.ReconciliationService.reconcile;

class ReconciliationTest {
    private static final String HEADER = "id,currency,amount";

    @Test
    void reportsAllOutcomesInIdOrderIgnoringDecimalScale() {
        var ledger = List.of(HEADER, "A,INR,10", "B,USD,1", "C,EUR,1", "D,USD,1",
                "E,INR,1", "E,INR,2");
        var settlement = List.of(HEADER, "F,USD,1", "D,USD,2", "C,USD,1", "A,INR,10.00");
        assertEquals(List.of(
                new Row("A", "MATCH"),
                new Row("B", "MISSING_SETTLEMENT"),
                new Row("C", "CURRENCY_MISMATCH"),
                new Row("D", "AMOUNT_MISMATCH"),
                new Row("E", "DUPLICATE_ID"),
                new Row("F", "MISSING_LEDGER")), reconcile(ledger, settlement));
    }

    @ParameterizedTest
    @ValueSource(strings = {"X,INR,1.001", "X,INR,-1", "A,EUR,0", "=D,USD,1", "X,GBP,1",
            "X,USD", "", "X,USD,", "X,USD,1,", "X,USD,1e2", "X,USD, 1", "X,USD,0.00",
            "X,USD,100000000000000"})
    void rejectsInvalidRowsWithLineNumber(String row) {
        var error = assertThrows(IllegalArgumentException.class,
                () -> PaymentParser.parse(List.of(HEADER, "A,USD,1", row)));
        assertEquals("Invalid row 3", error.getMessage());
    }

    @Test
    void requiresExactHeaderButAllowsEmptyReports() {
        assertThrows(IllegalArgumentException.class, () -> PaymentParser.parse(List.of()));
        assertThrows(IllegalArgumentException.class, () -> PaymentParser.parse(List.of("ID,currency,amount")));
        assertTrue(reconcile(List.of(HEADER), List.of(HEADER)).isEmpty());
    }

    @Test
    void settlementDuplicatesOverrideMissingAndCurrencyOverridesAmount() {
        assertEquals(List.of(new Row("A", "DUPLICATE_ID"), new Row("a", "CURRENCY_MISMATCH")),
                reconcile(List.of(HEADER, "a,USD,1"),
                        List.of(HEADER, "A,USD,1", "A,USD,1", "a,EUR,2")));
    }

    @Test
    void acceptsMaximumLengthsAndDistinguishesOneCent() {
        String id = "A".repeat(64);
        assertEquals(List.of(new Row(id, "AMOUNT_MISMATCH")),
                reconcile(List.of(HEADER, id + ",USD,99999999999999.99"),
                        List.of(HEADER, id + ",USD,99999999999999.98")));
        assertThrows(IllegalArgumentException.class,
                () -> PaymentParser.parse(List.of(HEADER, id + "A,USD,1")));
    }
}
