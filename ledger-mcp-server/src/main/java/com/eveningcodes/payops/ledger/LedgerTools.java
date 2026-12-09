package com.eveningcodes.payops.ledger;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.ledger.Models.Account;
import com.eveningcodes.payops.ledger.Models.AccountCheck;
import com.eveningcodes.payops.ledger.Models.DuplicateResult;
import com.eveningcodes.payops.ledger.Models.SanctionsResult;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/**
 * MCP tools exposed to the agent-service. Every method is read-only: agents can investigate but never move money.
 * Method names become tool names (snake_case, set explicitly below).
 */
@Component
public class LedgerTools {

    private final LedgerService ledger = LedgerService.fromClasspath();

    @McpTool(name = "get_payment", description = "Fetch a payment (failed or settled) from the ledger by payment id, e.g. PMT-1003.")
    public Payment getPayment(@McpToolParam(description = "Payment id, e.g. PMT-1003", required = true) String paymentId) {
        return ledger.payment(paymentId).orElseThrow(() -> new IllegalArgumentException("Unknown paymentId: " + paymentId));
    }

    @McpTool(name = "get_account", description = "Fetch an on-us account: status (OPEN/CLOSED), currency, balance, daily limit and amount used today.")
    public Account getAccount(@McpToolParam(description = "Account id, e.g. ACC-20003", required = true) String accountId) {
        return ledger.account(accountId).orElseThrow(() -> new IllegalArgumentException("Unknown accountId: " + accountId));
    }

    @McpTool(name = "validate_account_number", description = "Validate a beneficiary account number: IBAN checksum (mod-97) or on-us account existence and status.")
    public AccountCheck validateAccountNumber(@McpToolParam(description = "IBAN or on-us account id", required = true) String accountNumber) {
        return ledger.validateAccountNumber(accountNumber);
    }

    @McpTool(name = "screen_sanctions", description = "Screen a party name against the (synthetic) sanctions watchlist. Returns CLEAR or POTENTIAL_MATCH with scores.")
    public SanctionsResult screenSanctions(@McpToolParam(description = "Beneficiary or originator name", required = true) String partyName) {
        return ledger.screen(partyName);
    }

    @McpTool(name = "find_duplicate_payments", description = "Find other payments with the same originator, beneficiary, amount and currency within 24 hours of the given payment.")
    public DuplicateResult findDuplicatePayments(@McpToolParam(description = "Payment id to check", required = true) String paymentId) {
        return ledger.findDuplicates(paymentId);
    }
}
