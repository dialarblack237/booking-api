package com.example.booking.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled support. The reminder job itself is switched by app.reminders.enabled. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
