package com.rms.ats;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.kafka.annotation.EnableKafka;

@EnableKafka
@EnableCaching
@SpringBootApplication
@EnableScheduling
public class AtsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AtsServiceApplication.class, args);
    }
}
