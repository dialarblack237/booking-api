package com.example.booking.reminder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Runs ReminderService on a fixed delay. Active only when app.reminders.enabled=true. */
@Component
@ConditionalOnProperty(name = "app.reminders.enabled", havingValue = "true")
public class ReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final ReminderService reminders;
    private final Clock clock;

    public ReminderJob(ReminderService reminders, Clock clock) {
        this.reminders = reminders;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.reminders.interval-ms:60000}")
    public void run() {
        try {
            reminders.sendDueReminders(clock.instant());
        } catch (RuntimeException ex) {
            log.error("Reminder run failed: {}", ex.getMessage(), ex);
        }
    }
}
