package com.budsbaz.platform;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class PlatformConfig {

    /** Inject this instead of calling Instant.now() so time-based logic is testable. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
