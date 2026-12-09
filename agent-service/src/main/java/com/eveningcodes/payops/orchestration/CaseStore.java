package com.eveningcodes.payops.orchestration;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.domain.CaseStatus;
import com.eveningcodes.payops.domain.CaseView;
import com.eveningcodes.payops.domain.PaymentCase;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/** In-memory case repository (demo). Swap for JPA/PostgreSQL by implementing the same four methods. */
@Component
public class CaseStore {

    private final Map<String, PaymentCase> cases = new ConcurrentHashMap<>();
    private final AtomicInteger seq = new AtomicInteger();

    public PaymentCase create(Payment payment) {
        String id = String.format("C-%04d", seq.incrementAndGet());
        PaymentCase c = new PaymentCase(id, payment, false);
        cases.put(id, c);
        return c;
    }

    public Optional<PaymentCase> find(String id) {
        return Optional.ofNullable(cases.get(id));
    }

    public List<CaseView> list() {
        return cases.values().stream().map(PaymentCase::view)
                .sorted(Comparator.comparing(CaseView::createdAt).reversed()).toList();
    }

    public Map<String, Long> countsByStatus() {
        Map<String, Long> out = new TreeMap<>();
        for (CaseStatus s : CaseStatus.values()) {
            out.put(s.name(), 0L);
        }
        cases.values().forEach(c -> out.merge(c.status().name(), 1L, Long::sum));
        return out;
    }

    public int size() {
        return cases.size();
    }
}
