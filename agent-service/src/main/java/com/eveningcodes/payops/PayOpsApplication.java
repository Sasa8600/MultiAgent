package com.eveningcodes.payops;

import com.eveningcodes.payops.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class PayOpsApplication {

    public static void main(String[] args) {
        SpringApplication.run(PayOpsApplication.class, args);
    }
}
