package com.example.booking.reminder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReminderJobTest {

    private static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z");

    private ReminderService reminders;
    private ReminderJob job;

    @BeforeEach
    void setUp() {
        reminders = mock(ReminderService.class);
        job = new ReminderJob(reminders, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void runDelegatesToTheServiceWithTheClockTime() {
        when(reminders.sendDueReminders(NOW)).thenReturn(3);

        job.run();

        verify(reminders).sendDueReminders(NOW);
    }

    @Test
    void aFailingRunIsSwallowedSoTheSchedulerKeepsGoing() {
        when(reminders.sendDueReminders(NOW)).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> job.run()).doesNotThrowAnyException();
        verify(reminders).sendDueReminders(NOW);
    }

    @Test
    void everyRunCallsTheServiceAgain() {
        job.run();
        job.run();

        verify(reminders, times(2)).sendDueReminders(NOW);
    }
}
