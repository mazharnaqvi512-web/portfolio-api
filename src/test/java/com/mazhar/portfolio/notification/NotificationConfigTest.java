package com.mazhar.portfolio.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import com.mazhar.portfolio.entity.ContactMessage;

class NotificationConfigTest {

    @RegisterExtension
    GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort());

    private final NotificationConfig config = new NotificationConfig();
    private final List<AutoCloseable> toClose = new ArrayList<>();

    @AfterEach
    void shutDown() throws Exception {
        for (AutoCloseable closeable : toClose) {
            closeable.close();
        }
    }

    @SuppressWarnings("unchecked")
    private ObjectProvider<JavaMailSender> provider(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        return provider;
    }

    private JavaMailSenderImpl senderOnGreenMail() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("localhost");
        sender.setPort(greenMail.getSmtp().getPort());
        return sender;
    }

    private ContactNotifier notifier(JavaMailSender sender, String to, String from, String host) {
        ContactNotifier notifier = config.contactNotifier(provider(sender), to, from, host, "", ResendMailTransport.DEFAULT_BASE_URL);
        if (notifier instanceof AutoCloseable closeable) {
            toClose.add(closeable);
        }
        return notifier;
    }

    @Test
    void isOffWithoutARecipient() {
        assertThat(notifier(senderOnGreenMail(), "", "", "localhost")).isInstanceOf(NoopContactNotifier.class);
        assertThat(notifier(senderOnGreenMail(), "   ", "", "localhost")).isInstanceOf(NoopContactNotifier.class);
    }

    @Test
    void isOffWithoutAMailServer() {
        assertThat(notifier(senderOnGreenMail(), "owner@portfolio.test", "", "")).isInstanceOf(NoopContactNotifier.class);
    }

    @Test
    void isOffWhenNoMailSenderIsAvailable() {
        assertThat(notifier(null, "owner@portfolio.test", "", "localhost")).isInstanceOf(NoopContactNotifier.class);
    }

    @Test
    void isOnWithARecipientAndAMailServer() {
        assertThat(notifier(senderOnGreenMail(), "owner@portfolio.test", "site@portfolio.test", "localhost"))
            .isInstanceOf(EmailContactNotifier.class);
    }

    @Test
    void sendsFromTheRecipientsOwnAddressWhenNoSenderIsConfigured() throws Exception {
        ContactNotifier notifier = notifier(senderOnGreenMail(), "owner@portfolio.test", "", "localhost");

        notifier.newMessage(new ContactMessage(
            "Jane Doe", "jane@example.com", null, "Hello",
            "A message that is definitely long enough to pass validation.", null, null, null));

        assertThat(greenMail.waitForIncomingEmail(5000, 1)).isTrue();
        assertThat(greenMail.getReceivedMessages()[0].getFrom()[0].toString()).isEqualTo("owner@portfolio.test");
    }

    private ContactNotifier resendNotifier(JavaMailSender sender, String to, String from, String host, String apiKey, String baseUrl) {
        ContactNotifier notifier = config.contactNotifier(provider(sender), to, from, host, apiKey, baseUrl);
        if (notifier instanceof AutoCloseable closeable) {
            toClose.add(closeable);
        }
        return notifier;
    }

    @Test
    void aResendKeyAloneTurnsItOnWithoutAnyMailServer() {
        ContactNotifier notifier = resendNotifier(null, "owner@portfolio.test", "", "", "re_test_key", ResendMailTransport.DEFAULT_BASE_URL);

        assertThat(notifier).isInstanceOf(EmailContactNotifier.class);
        assertThat(((EmailContactNotifier) notifier).transport()).isInstanceOf(ResendMailTransport.class);
    }

    @Test
    void aResendKeyStillNeedsARecipient() {
        assertThat(resendNotifier(null, "", "", "", "re_test_key", ResendMailTransport.DEFAULT_BASE_URL))
            .isInstanceOf(NoopContactNotifier.class);
    }

    @Test
    void resendIsUsedInsteadOfSmtpWhenBothAreConfigured() throws Exception {
        try (FakeResendServer resend = new FakeResendServer()) {
            ContactNotifier notifier = resendNotifier(
                senderOnGreenMail(), "owner@portfolio.test", "", "localhost", "re_test_key", resend.baseUrl());

            notifier.newMessage(new ContactMessage(
                "Jane Doe", "jane@example.com", null, "Hello",
                "A message that is definitely long enough to pass validation.", null, null, null));

            FakeResendServer.Request request = resend.awaitOnlyRequest();
            assertThat(request.body().get("to").get(0).asText()).isEqualTo("owner@portfolio.test");
            assertThat(greenMail.getReceivedMessages()).as("nothing went over SMTP").isEmpty();
        }
    }

    @Test
    void withResendAndNoSenderConfiguredItUsesResendsTestSenderNotTheOwnersAddress() {
        ContactNotifier notifier = resendNotifier(null, "owner@portfolio.test", "", "", "re_test_key", ResendMailTransport.DEFAULT_BASE_URL);

        assertThat(((EmailContactNotifier) notifier).from()).isEqualTo("Portfolio <onboarding@resend.dev>");
    }

    @Test
    void withResendAConfiguredSenderIsKept() {
        ContactNotifier notifier = resendNotifier(
            null, "owner@portfolio.test", "Portfolio <contact@portfolio.test>", "", "re_test_key", ResendMailTransport.DEFAULT_BASE_URL);

        assertThat(((EmailContactNotifier) notifier).from()).isEqualTo("Portfolio <contact@portfolio.test>");
    }
}
