package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.common.Payment;

/** Where simulated payment exceptions go: straight into the pipeline (demo) or onto Kafka (event-driven mode). */
public interface ExceptionPublisher {

    void publish(Payment payment);
}
