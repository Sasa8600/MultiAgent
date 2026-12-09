package com.eveningcodes.payops.ledger;

import com.eveningcodes.payops.common.Csv;
import com.eveningcodes.payops.common.Iban;
import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.common.PaymentCatalog;
import com.eveningcodes.payops.ledger.Models.Account;
import com.eveningcodes.payops.ledger.Models.AccountCheck;
import com.eveningcodes.payops.ledger.Models.DuplicateCandidate;
import com.eveningcodes.payops.ledger.Models.DuplicateResult;
import com.eveningcodes.payops.ledger.Models.SanctionsResult;
import com.eveningcodes.payops.ledger.Models.WatchlistMatch;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Plain-Java ledger over synthetic CSV data. No framework dependency, so it is trivially unit-testable. */
public class LedgerService {

    static final double SANCTIONS_THRESHOLD = 0.8;
    private static final Set<String> NOISE_TOKENS = Set.of("ltd", "co", "plc", "llc", "inc", "gmbh", "ab", "bv", "sl", "fze", "the");

    private final Map<String, Payment> exceptions = new LinkedHashMap<>();
    private final List<Payment> settled;
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private final List<String[]> watchlist = new ArrayList<>();

    public LedgerService(List<Payment> exceptionPayments, List<Payment> settled, List<Account> accounts, List<String[]> watchlist) {
        exceptionPayments.forEach(p -> this.exceptions.put(p.paymentId(), p));
        this.settled = List.copyOf(settled);
        accounts.forEach(a -> this.accounts.put(a.accountId(), a));
        this.watchlist.addAll(watchlist);
    }

    public static LedgerService fromClasspath() {
        List<Account> accounts = Csv.readResource("accounts.csv").stream().map(r -> {
            BigDecimal limit = new BigDecimal(r.get("dailyLimit"));
            BigDecimal used = new BigDecimal(r.get("usedToday"));
            return new Account(r.get("accountId"), r.get("holder"), r.get("status"), r.get("currency"),
                    new BigDecimal(r.get("balance")), limit, used, limit.subtract(used).max(BigDecimal.ZERO), r.get("type"));
        }).toList();
        List<String[]> wl = Csv.readResource("watchlist.csv").stream()
                .map(r -> new String[] {r.get("listId"), r.get("name")}).toList();
        return new LedgerService(PaymentCatalog.load("payments.csv"), PaymentCatalog.load("settled.csv"), accounts, wl);
    }

    public Optional<Payment> payment(String paymentId) {
        Payment p = exceptions.get(paymentId);
        if (p != null) {
            return Optional.of(p);
        }
        return settled.stream().filter(s -> s.paymentId().equals(paymentId)).findFirst();
    }

    public Optional<Account> account(String accountId) {
        return Optional.ofNullable(accounts.get(accountId));
    }

    public AccountCheck validateAccountNumber(String number) {
        if (number == null || number.isBlank()) {
            return new AccountCheck("", false, "UNKNOWN", "UNKNOWN", "", "Empty account number");
        }
        if (Iban.looksLikeIban(number)) {
            boolean ok = Iban.isValid(number);
            return new AccountCheck(number, ok, "IBAN", ok ? "FORMAT_OK" : "CHECKSUM_FAILED", "",
                    ok ? "IBAN length and mod-97 checksum are valid" : "IBAN mod-97 checksum failed: likely a typo or transposed digits");
        }
        Optional<Account> acc = account(number);
        if (acc.isPresent()) {
            Account a = acc.get();
            boolean open = "OPEN".equalsIgnoreCase(a.status());
            return new AccountCheck(number, open, "ON_US_ACCOUNT", a.status(), a.currency(),
                    open ? "On-us account exists and is open" : "On-us account exists but is " + a.status());
        }
        return new AccountCheck(number, false, "UNKNOWN", "NOT_FOUND", "", "Account number is neither a valid IBAN nor a known on-us account");
    }

    public SanctionsResult screen(String partyName) {
        Set<String> tokens = tokens(partyName);
        List<WatchlistMatch> matches = new ArrayList<>();
        for (String[] w : watchlist) {
            Set<String> wt = tokens(w[1]);
            if (wt.isEmpty()) {
                continue;
            }
            Set<String> inter = new HashSet<>(tokens);
            inter.retainAll(wt);
            double score = (double) inter.size() / wt.size();
            if (score > 0) {
                matches.add(new WatchlistMatch(w[0], w[1], Math.round(score * 100.0) / 100.0));
            }
        }
        matches.sort(Comparator.comparingDouble(WatchlistMatch::score).reversed());
        double top = matches.isEmpty() ? 0 : matches.get(0).score();
        return new SanctionsResult(partyName, top >= SANCTIONS_THRESHOLD ? "POTENTIAL_MATCH" : "CLEAR", top, matches);
    }

    public DuplicateResult findDuplicates(String paymentId) {
        Payment self = payment(paymentId).orElseThrow(() -> new IllegalArgumentException("Unknown paymentId: " + paymentId));
        List<DuplicateCandidate> out = new ArrayList<>();
        List<Payment> pool = new ArrayList<>(settled);
        pool.addAll(exceptions.values());
        Instant t0 = Instant.parse(self.submittedAt());
        for (Payment p : pool) {
            if (p.paymentId().equals(self.paymentId())) {
                continue;
            }
            boolean same = p.originatorAccount().equals(self.originatorAccount())
                    && p.beneficiaryAccount().equals(self.beneficiaryAccount())
                    && p.currency().equals(self.currency())
                    && p.amount().compareTo(self.amount()) == 0;
            if (!same) {
                continue;
            }
            Duration gap = Duration.between(Instant.parse(p.submittedAt()), t0).abs();
            if (gap.compareTo(Duration.ofHours(24)) <= 0) {
                out.add(new DuplicateCandidate(p.paymentId(), p.submittedAt(), p.errorCode().isBlank() ? "SETTLED" : "FAILED"));
            }
        }
        return new DuplicateResult(paymentId, !out.isEmpty(), out);
    }

    static Set<String> tokens(String name) {
        Set<String> out = new HashSet<>();
        if (name == null) {
            return out;
        }
        for (String t : name.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (!t.isBlank() && !NOISE_TOKENS.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }
}
