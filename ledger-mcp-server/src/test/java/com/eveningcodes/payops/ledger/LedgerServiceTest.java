package com.eveningcodes.payops.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LedgerServiceTest {

    private final LedgerService ledger = LedgerService.fromClasspath();

    @Test
    void loadsExceptionsFromCommonModule() {
        assertTrue(ledger.payment("PMT-1001").isPresent());
        assertTrue(ledger.payment("PMT-901").isPresent(), "settled history must be queryable too");
    }

    @Test
    void invalidIbanFailsChecksum() {
        // PMT-1001 is an E101 case: corrupted IBAN
        String iban = ledger.payment("PMT-1001").orElseThrow().beneficiaryAccount();
        assertFalse(ledger.validateAccountNumber(iban).valid());
    }

    @Test
    void closedOnUsAccountIsInvalid() {
        // PMT-1008 is an E108 case: beneficiary account closed
        String acc = ledger.payment("PMT-1008").orElseThrow().beneficiaryAccount();
        var check = ledger.validateAccountNumber(acc);
        assertFalse(check.valid());
        assertEquals("CLOSED", check.status());
    }

    @Test
    void sanctionedBeneficiaryIsPotentialMatch() {
        String name = ledger.payment("PMT-1002").orElseThrow().beneficiaryName();
        assertEquals("POTENTIAL_MATCH", ledger.screen(name).decision());
        assertEquals("CLEAR", ledger.screen("Fernhill Bakery Ltd").decision());
    }

    @Test
    void duplicateIsFoundAgainstSettledTwin() {
        assertTrue(ledger.findDuplicates("PMT-1003").duplicateFound());
        assertFalse(ledger.findDuplicates("PMT-1001").duplicateFound());
    }

    @Test
    void limitBreachAccountHasLessRoomThanPayment() {
        var p = ledger.payment("PMT-1004").orElseThrow();
        var acc = ledger.account(p.originatorAccount()).orElseThrow();
        assertTrue(p.amount().compareTo(acc.remainingDailyLimit()) > 0);
    }
}
