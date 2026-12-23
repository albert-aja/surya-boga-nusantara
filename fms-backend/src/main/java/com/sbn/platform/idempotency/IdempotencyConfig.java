package com.sbn.platform.idempotency;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Spring Boot's own mapper is Jackson 3; the idempotency store still serializes with Jackson 2, so it gets its own. */
@Configuration
class IdempotencyConfig {

    @Bean
    ObjectMapper idempotencyObjectMapper() {
        return new ObjectMapper().registerModule(new JavaTimeModule());
    }
}
