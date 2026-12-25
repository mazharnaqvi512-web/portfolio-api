package com.mazhar.portfolio.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientResponseException;
import com.mazhar.portfolio.entity.ContactMessage;

/** Sends to a local fake of Resend's API and checks the exact HTTP request it receives. */
@ExtendWith(OutputCaptureExtension.class)
class ResendMailTransportTest {

    private FakeResendServer resend;
    private ResendMailTransport transport;

    @BeforeEach
    void setUp() throws Exception {
        resend = new FakeResendServer();
        transport = new ResendMailTransport("re_test_key", resend.baseUrl());
    }

    @AfterEach
    void tearDown() {
        resend.close();
    }

    private static ContactMessage message(String email) {
        ContactMessage message = new ContactMessage(
            "Jane Doe", email, "Acme Inc", "Project inquiry",
            "I would like to talk about an Angular project for next quarter.", null, null, null);
        ReflectionTestUtils.setField(message, "id", 42L);
        return message;
    }

    @Test
    void postsOneJsonEmailToTheEmailsEndpointWithTheKeyAsABearerToken() throws Exception {
        transport.send("Portfolio <onboarding@resend.dev>", "owner@portfolio.test", ContactEmail.of(message("jane@example.com")));

        FakeResendServer.Request request = resend.awaitOnlyRequest();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/emails");
        assertThat(request.authorization()).isEqualTo("Bearer re_test_key");
        assertThat(request.contentType()).startsWith("application/json");

        JsonNode body = request.body();
        assertThat(body.get("from").asText()).isEqualTo("Portfolio <onboarding@resend.dev>");
        assertThat(body.get("to")).hasSize(1);
        assertThat(body.get("to").get(0).asText()).isEqualTo("owner@portfolio.test");
        assertThat(body.get("subject").asText()).isEqualTo("[Portfolio] Jane Doe: Project inquiry");
        assertThat(body.get("reply_to").asText()).isEqualTo("jane@example.com");
        assertThat(body.get("text").asText()).contains("Name: Jane Doe", "Company: Acme Inc", "message 42");
        assertThat(body.has("html")).as("plain text only, never HTML").isFalse();
    }

    @Test
    void leavesOutReplyToWhenTheVisitorsAddressDoesNotParse() throws Exception {
        transport.send("site@portfolio.test", "owner@portfolio.test",
            ContactEmail.of(message("jane@example.com\r\nBcc: attacker@evil.test")));

        assertThat(resend.awaitOnlyRequest().body().has("reply_to")).isFalse();
    }

    @Test
    void anErrorStatusFromResendIsThrownWithItsStatusCode() {
        resend.answerWith(403);

        assertThatThrownBy(() -> transport.send("site@portfolio.test", "owner@portfolio.test", ContactEmail.of(message("jane@example.com"))))
            .isInstanceOfSatisfying(RestClientResponseException.class, e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
    }

    @Test
    void theNotifierLogsARejectionByStatusCodeWithoutTheVisitorsDataAndNeverThrows(CapturedOutput output) {
        resend.answerWith(403);
        EmailContactNotifier notifier = new EmailContactNotifier(transport, "owner@portfolio.test", "site@portfolio.test", Runnable::run);

        notifier.newMessage(message("jane@example.com"));

        assertThat(output).contains("Contact notification could not be sent for message id 42", "(HTTP 403)");
        assertThat(output).doesNotContain("jane@example.com", "Jane Doe", "re_test_key");
    }
}
