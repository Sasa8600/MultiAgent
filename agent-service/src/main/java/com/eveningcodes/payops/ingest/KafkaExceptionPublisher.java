package com.eveningcodes.payops.ingest;

import com.eveningcodes.payops.common.Payment;
import com.eveningcodes.payops.config.AppProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publishes exceptions to the Kafka topic; {@link KafkaExceptionListener} consumes them. Key = paymentId (per-payment ordering). */
@Component
@ConditionalOnProperty(prefix = "payops.kafka", name = "enabled", havingValue = "true")
public class KafkaExceptionPublisher implements ExceptionPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final String topic;

    public KafkaExceptionPublisher(KafkaTemplate<String, String> kafka, AppProperties props) {
        this.kafka = kafka;
        this.topic = props.kafka().topic();
    }

    @Override
    public void publish(Payment payment) {
        kafka.send(topic, payment.paymentId(), PaymentJson.toJson(payment));
    }
}
