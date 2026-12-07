package com.example.booking.reminder;

import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.mail.MailSender;
import com.example.booking.repository.BookingRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy 'at' HH:mm", Locale.ENGLISH);

    private final BookingRepository bookings;
    private final MailSender mail;
    private final BookingProperties bookingProps;
    private final ReminderProperties props;

    public ReminderService(BookingRepository bookings,
                           MailSender mail,
                           BookingProperties bookingProps,
                           ReminderProperties props) {
        this.bookings = bookings;
        this.mail = mail;
        this.bookingProps = bookingProps;
        this.props = props;
    }

    /**
     * Sends a reminder for every CONFIRMED booking that starts within the reminder window and has
     * not been reminded yet. A failure for one booking is logged and does not stop the others, and
     * that booking stays unmarked so the next run retries it. Bookings that were sent are marked
     * in the same transaction (dirty checking flushes reminderSentAt at commit).
     *
     * @return the number of reminders sent
     */
    @Transactional
    public int sendDueReminders(Instant now) {
        Instant until = now.plus(Duration.ofHours(props.windowHours()));
        List<Booking> due = bookings.findDueForReminder(BookingStatus.CONFIRMED, now, until);
        int sent = 0;
        for (Booking b : due) {
            try {
                mail.send(b.getCustomer().getEmail(), subject(b), body(b));
                b.markReminderSent(now);
                sent++;
            } catch (RuntimeException ex) {
                log.warn("Reminder for booking {} failed, will retry: {}", b.getId(), ex.getMessage());
            }
        }
        if (!due.isEmpty()) {
            log.info("Reminders: {} due, {} sent", due.size(), sent);
        }
        return sent;
    }

    private String subject(Booking b) {
        return "Reminder: your appointment for " + b.getService().getName();
    }

    private String body(Booking b) {
        String when = WHEN.format(b.getStartTime().atZone(bookingProps.zoneId()));
        return "Hello " + b.getCustomer().getDisplayName() + ",\n\n"
                + "This is a reminder of your appointment:\n"
                + "  Service:  " + b.getService().getName() + "\n"
                + "  With:     " + b.getProvider().getDisplayName() + "\n"
                + "  When:     " + when + " (" + bookingProps.zone() + ")\n\n"
                + "If you cannot come, please cancel at least " + bookingProps.cancellationWindowHours()
                + " hours before the start.\n";
    }
}
