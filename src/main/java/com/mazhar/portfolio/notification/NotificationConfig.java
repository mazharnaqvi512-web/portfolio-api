package com.mazhar.portfolio.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Turns on emailing only when a recipient (contact.notify.to) and a way to send are configured: a Resend API
 * key (resend.api-key), or else an SMTP server (spring.mail.host). Resend wins when both are set, because a
 * host that blocks SMTP (Railway below its Pro plan) would otherwise fail every time. Without either, messages
 * are just stored. Credentials come from configuration (normally environment variables) and are never logged.
 */
@Configuration
public class NotificationConfig {

    private static final Logger log = LoggerFactory.getLogger(NotificationConfig.class);

    @Bean
    ContactNotifier contactNotifier(
        ObjectProvider<JavaMailSender> mailSender,
        @Value("${contact.notify.to:}") String to,
        @Value("${contact.notify.from:}") String from,
        @Value("${spring.mail.host:}") String host,
        @Value("${resend.api-key:}") String resendApiKey,
        @Value("${resend.base-url:" + ResendMailTransport.DEFAULT_BASE_URL + "}") String resendBaseUrl
    ) {
        if (isBlank(to)) {
            log.info("Contact email notifications disabled: set contact.notify.to, plus resend.api-key or spring.mail.host, to enable them");
            return new NoopContactNotifier();
        }
        // The notifier is AutoCloseable, so Spring closes it at shutdown and it finishes any queued mail first.
        if (!isBlank(resendApiKey)) {
            // Resend refuses unverified senders, so the owner's own address cannot stand in as the sender here.
            String effectiveFrom = isBlank(from) ? ResendMailTransport.TEST_SENDER : from;
            log.info("Contact email notifications enabled (Resend)");
            return EmailContactNotifier.withBackgroundThread(new ResendMailTransport(resendApiKey, resendBaseUrl), to, effectiveFrom);
        }
        if (isBlank(host)) {
            log.info("Contact email notifications disabled: set resend.api-key or spring.mail.host to enable them");
            return new NoopContactNotifier();
        }
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Contact email notifications disabled: no mail sender is available");
            return new NoopContactNotifier();
        }
        // Mail providers such as Gmail only accept the authenticated account as the sender; with no
        // explicit sender, fall back to the recipient (the owner's own address), which also works there.
        String effectiveFrom = isBlank(from) ? to : from;
        log.info("Contact email notifications enabled (mail host {})", host);
        return EmailContactNotifier.withBackgroundThread(sender, to, effectiveFrom);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
