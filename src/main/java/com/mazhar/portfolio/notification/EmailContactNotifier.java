package com.mazhar.portfolio.notification;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.web.client.RestClientResponseException;
import com.mazhar.portfolio.entity.ContactMessage;

/**
 * Emails the owner each new contact-form message, from a background thread so the visitor does not wait on
 * the mail provider. What the email says (and how the visitor's input is made safe) is {@link ContactEmail};
 * how it travels is a {@link MailTransport} (SMTP or Resend's HTTP API).
 *
 * <p>Failures are logged by message id, exception type and, for an HTTP API, status code only (never the
 * visitor's data) and never propagate: the message is already safely stored.
 */
public class EmailContactNotifier implements ContactNotifier, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(EmailContactNotifier.class);

    private static final long DRAIN_SECONDS_ON_CLOSE = 15;

    private final MailTransport transport;
    private final String to;
    private final String from;
    private final Executor executor;
    /** Set only when this notifier created its own thread (see withBackgroundThread); null when the caller supplied the executor. */
    private final ExecutorService ownedExecutor;

    public EmailContactNotifier(JavaMailSender mailSender, String to, String from, Executor executor) {
        this(new SmtpMailTransport(mailSender), to, from, executor, null);
    }

    public EmailContactNotifier(MailTransport transport, String to, String from, Executor executor) {
        this(transport, to, from, executor, null);
    }

    private EmailContactNotifier(MailTransport transport, String to, String from, Executor executor, ExecutorService ownedExecutor) {
        this.transport = transport;
        this.to = to;
        this.from = from;
        this.executor = executor;
        this.ownedExecutor = ownedExecutor;
    }

    public static EmailContactNotifier withBackgroundThread(JavaMailSender mailSender, String to, String from) {
        return withBackgroundThread(new SmtpMailTransport(mailSender), to, from);
    }

    /**
     * Sends from one background thread owned by the notifier. Contact mail is low volume (the endpoint is rate
     * limited) and order does not matter. The thread is deliberately not a Spring bean: any Executor bean would
     * make Spring Boot drop its own default task executor.
     */
    public static EmailContactNotifier withBackgroundThread(MailTransport transport, String to, String from) {
        ExecutorService thread = Executors.newSingleThreadExecutor(runnable -> {
            Thread t = new Thread(runnable, "contact-mail");
            t.setDaemon(true);
            return t;
        });
        return new EmailContactNotifier(transport, to, from, thread, thread);
    }

    MailTransport transport() {
        return transport;
    }

    String from() {
        return from;
    }

    @Override
    public void newMessage(ContactMessage message) {
        executor.execute(() -> send(message));
    }

    /**
     * Called by Spring when the application shuts down. Lets notifications that are still queued finish (up to a
     * limit), so a redeploy does not silently drop a visitor's message email.
     */
    @Override
    public void close() throws InterruptedException {
        if (ownedExecutor == null) {
            return;
        }
        ownedExecutor.shutdown();
        if (!ownedExecutor.awaitTermination(DRAIN_SECONDS_ON_CLOSE, TimeUnit.SECONDS)) {
            log.warn("Contact notifications were still being sent at shutdown and were abandoned");
            ownedExecutor.shutdownNow();
        }
    }

    private void send(ContactMessage message) {
        try {
            transport.send(from, to, ContactEmail.of(message));
            log.info("Contact notification sent for message id {}", message.getId());
        } catch (Exception e) {
            log.warn("Contact notification could not be sent for message id {}: {}", message.getId(), failureSummary(e));
        }
    }

    /**
     * Exception type, plus the status code for an HTTP API, and nothing else: a provider's message can echo
     * addresses or hints about credentials. The status alone tells a wrong key (401/403) from a bad request.
     */
    static String failureSummary(Exception e) {
        String type = e.getClass().getSimpleName();
        return e instanceof RestClientResponseException response ? type + " (HTTP " + response.getStatusCode().value() + ")" : type;
    }
}
