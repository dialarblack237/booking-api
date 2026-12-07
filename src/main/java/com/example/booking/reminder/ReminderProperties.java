package com.example.booking.reminder;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param enabled     whether the scheduled job runs (the service itself is always available)
 * @param windowHours remind customers whose CONFIRMED booking starts within this many hours
 * @param intervalMs  pause between two runs of the job (read by @Scheduled, kept here for documentation)
 */
@ConfigurationProperties(prefix = "app.reminders")
public record ReminderProperties(boolean enabled, int windowHours, long intervalMs) {

    public ReminderProperties {
        if (windowHours <= 0) {
            windowHours = 24;
        }
        if (intervalMs <= 0) {
            intervalMs = 60000;
        }
    }
}
