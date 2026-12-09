package com.eveningcodes.payops.common;

import java.util.List;

/** Loads payments from a classpath CSV (see scripts/generate_data.py). */
public final class PaymentCatalog {

    private PaymentCatalog() {}

    public static List<Payment> load(String resource) {
        return Csv.readResource(resource).stream().map(Payment::fromRow).toList();
    }
}
