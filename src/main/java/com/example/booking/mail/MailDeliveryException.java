package com.example.booking.mail;

/** An email could not be delivered (SMTP down, bad address, ...). */
public class MailDeliveryException extends RuntimeException {

    public MailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
