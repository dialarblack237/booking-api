package com.example.booking.mail;

/** Minimal outgoing-mail port. Implementations must throw MailDeliveryException when sending fails. */
public interface MailSender {

    void send(String to, String subject, String body);
}
