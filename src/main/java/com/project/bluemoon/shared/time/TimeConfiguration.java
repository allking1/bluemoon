package com.project.bluemoon.shared.time;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfiguration {

    public static final String BUSINESS_ZONE_ID = TimeConstants.BUSINESS_ZONE_ID;
    public static final ZoneId BUSINESS_ZONE = TimeConstants.BUSINESS_ZONE;

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
