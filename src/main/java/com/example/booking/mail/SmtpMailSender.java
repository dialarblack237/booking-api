package com.example.booking.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Real sender (app.mail.enabled=true). Needs spring.mail.host and friends (see application-prod.yaml). */
@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class SmtpMailSender implements MailSender {

    private final JavaMailSender delegate;
    private final String from;

    public SmtpMailSender(JavaMailSender delegate,
                          @Value("${app.mail.from:no-reply@example.com}") String from) {
        this.delegate = delegate;
        this.from = from;
    }

    @Override
    public void send(String to, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            delegate.send(message);
        } catch (RuntimeException ex) {
            throw new MailDeliveryException("could not send email to " + to, ex);
        }
    }
}
