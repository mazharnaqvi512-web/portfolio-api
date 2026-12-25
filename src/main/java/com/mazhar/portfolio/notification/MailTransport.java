package com.mazhar.portfolio.notification;

/** One way of getting a {@link ContactEmail} to the owner: an SMTP server or an HTTP email API. */
public interface MailTransport {

    /** Sends the email or throws; the caller logs the failure and never passes it on to the visitor. */
    void send(String from, String to, ContactEmail email) throws Exception;
}
