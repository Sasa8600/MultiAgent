package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.common.PaymentCatalog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.springframework.stereotype.Component;

/** Replays synthetic failed payments (payments.csv) so the desk has something to work on. Cycles through all 40 before repeating. */
@Component
public class ExceptionSimulator {

    private final List<Payment> feed = PaymentCatalog.load("payments.csv");
    private final Random random = new Random(7);
    private final ExceptionPublisher publisher;
    private List<Payment> order = new ArrayList<>();
    private int cursor;

    public ExceptionSimulator(ExceptionPublisher publisher) {
        this.publisher = publisher;
        reshuffle();
    }

    public synchronized List<String> simulate(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (cursor >= order.size()) {
                reshuffle();
            }
            Payment p = order.get(cursor++);
            publisher.publish(p);
            ids.add(p.paymentId());
        }
        return ids;
    }

    public List<Payment> feed() {
        return feed;
    }

    private void reshuffle() {
        order = new ArrayList<>(feed);
        Collections.shuffle(order, random);
        cursor = 0;
    }
}
