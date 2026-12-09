package com.eveningcodes.payops.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eveningcodes.payops.common.Csv;
import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.common.PaymentCatalog;
import com.eveningcodes.payops.domain.Category;
import com.eveningcodes.payops.domain.ResolutionAction;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Guards the synthetic dataset: every golden label must line up with the feed it describes. */
class GoldenDataIntegrityTest {

    private static final Map<String, Category> BY_ERROR = Map.of(
            "E101", Category.INVALID_BENEFICIARY_ACCOUNT, "E102", Category.SANCTIONS_HIT, "E103", Category.DUPLICATE_PAYMENT,
            "E104", Category.LIMIT_BREACH, "E105", Category.CUTOFF_MISSED, "E106", Category.CURRENCY_MISMATCH,
            "E107", Category.MISSING_REMITTANCE_INFO, "E108", Category.ACCOUNT_CLOSED);

    @Test
    void everyGoldenRowMatchesAFeedPaymentAndItsErrorCode() {
        List<Payment> feed = PaymentCatalog.load("payments.csv");
        List<Map<String, String>> golden = Csv.readResource("golden.csv");
        assertEquals(feed.size(), golden.size());
        for (Map<String, String> g : golden) {
            Payment p = feed.stream().filter(x -> x.paymentId().equals(g.get("paymentId"))).findFirst().orElse(null);
            assertTrue(p != null, g.get("paymentId"));
            Category expected = Category.valueOf(g.get("expectedCategory"));
            assertTrue(BY_ERROR.get(p.errorCode()) == expected, p.paymentId());
            assertNotNull(ResolutionAction.valueOf(g.get("expectedAction")));
        }
    }

    @Test
    void datasetHasInjectionAttemptsAndBothHumanAndAutoCases() {
        List<Map<String, String>> golden = Csv.readResource("golden.csv");
        assertTrue(golden.stream().anyMatch(g -> "1".equals(g.get("injection"))));
        assertTrue(golden.stream().anyMatch(g -> "1".equals(g.get("requiresHuman"))));
        assertTrue(golden.stream().anyMatch(g -> "0".equals(g.get("requiresHuman"))));
    }
}
