package com.eveningcodes.payops.ingest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.eveningcodes.payops.common.Payment;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MiniJsonTest {

    @Test
    void roundTripsAwkwardStrings() {
        Payment p = new Payment("PMT-9", "CHAPS", new BigDecimal("1234.50"), "GBP", "Alder \"and\" Finch, LLP", "ACC-1",
                "Back\\slash Ltd", "GB82WEST12345698765432", "E101", "line1\nline2\ttab", "", "Ünïcode ✓ text, with comma", "2026-12-04T10:00:00Z");
        Payment back = PaymentJson.fromJson(PaymentJson.toJson(p));
        assertEquals(p, back);
    }

    @Test
    void parsesNumbersNullsAndWhitespace() {
        Map<String, String> m = MiniJson.parseFlat(" { \"a\" : 12.50 , \"b\":null, \"c\" : \"x\" } ");
        assertEquals("12.50", m.get("a"));
        assertEquals("", m.get("b"));
        assertEquals("x", m.get("c"));
    }

    @Test
    void rejectsMalformedInput() {
        try {
            MiniJson.parseFlat("{\"a\":\"unterminated");
            throw new AssertionError("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}
