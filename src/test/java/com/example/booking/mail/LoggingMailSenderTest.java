package com.example.booking.mail;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class LoggingMailSenderTest {

    private final LoggingMailSender sender = new LoggingMailSender();
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void attachAppender() {
        logger = (Logger) LoggerFactory.getLogger(LoggingMailSender.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void sendNeverThrows() {
        assertThatCode(() -> sender.send("a@example.com", "Subject", "Body")).doesNotThrowAnyException();
    }

    @Test
    void sendLogsRecipientSubjectAndBody() {
        sender.send("a@example.com", "Hello there", "The body text");

        assertThat(appender.list).hasSize(1);
        String message = appender.list.get(0).getFormattedMessage();
        assertThat(message).contains("a@example.com").contains("Hello there").contains("The body text");
    }

    @Test
    void isAMailSender() {
        MailSender asPort = sender;
        assertThat(asPort).isInstanceOf(LoggingMailSender.class);
    }
}
