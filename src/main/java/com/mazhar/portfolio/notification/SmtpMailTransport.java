package com.mazhar.portfolio.notification;

import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/** Sends through an SMTP server (spring.mail.*). Some hosts block outbound SMTP; see {@link ResendMailTransport}. */
public class SmtpMailTransport implements MailTransport {

    private final JavaMailSender mailSender;

    public SmtpMailTransport(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    public void send(String from, String to, ContactEmail email) throws Exception {
        MimeMessage mime = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mime, false, "UTF-8");
        helper.setFrom(from);
        helper.setTo(to);
        helper.setSubject(email.subject());
        if (email.replyTo() != null) {
            helper.setReplyTo(email.replyTo());
        }
        helper.setText(email.text(), false);
        mailSender.send(mime);
    }
}
