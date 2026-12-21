package com.ragapi.administration.common;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class AdministrationConfig {

    /** The school's time zone: "today" for term and announcement status. */
    public static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    /** School time (the app sets the JVM zone to UTC+7 too, see TimeZoneConfig). Tests pass a fixed clock. */
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock administrationClock() {
        return Clock.system(SCHOOL_ZONE);
    }
}
