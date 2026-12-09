package com.eveningcodes.payops.ledger;

import java.math.BigDecimal;
import java.util.List;

/** Result records returned by the MCP tools (serialised to JSON by the MCP SDK). */
public final class Models {

    private Models() {}

    public record Account(
            String accountId,
            String holder,
            String status,
            String currency,
            BigDecimal balance,
            BigDecimal dailyLimit,
            BigDecimal usedToday,
            BigDecimal remainingDailyLimit,
            String type) {}

    public record AccountCheck(String accountNumber, boolean valid, String kind, String status, String currency, String reason) {}

    public record WatchlistMatch(String listId, String listedName, double score) {}

    public record SanctionsResult(String screenedName, String decision, double topScore, List<WatchlistMatch> matches) {}

    public record DuplicateCandidate(String paymentId, String submittedAt, String status) {}

    public record DuplicateResult(String paymentId, boolean duplicateFound, List<DuplicateCandidate> candidates) {}
}
