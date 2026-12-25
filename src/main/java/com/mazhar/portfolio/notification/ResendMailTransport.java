package com.mazhar.portfolio.notification;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Sends through Resend's HTTP API (POST /emails) instead of SMTP. Needed on hosts that block outbound SMTP,
 * such as Railway's Free, Trial and Hobby plans, where HTTPS still works.
 *
 * <p>Until a domain is verified in Resend, it only accepts {@link #TEST_SENDER} as the sender and only the
 * Resend account's own address as the recipient. That is enough here, since the email goes to the owner.
 */
public class ResendMailTransport implements MailTransport {

    public static final String DEFAULT_BASE_URL = "https://api.resend.com";
    /** The sender Resend allows before any domain is verified. */
    public static final String TEST_SENDER = "Portfolio <onboarding@resend.dev>";

    /** Same limit as the SMTP timeouts: a stuck provider must never hang the mail thread for long. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final RestClient client;

    public ResendMailTransport(String apiKey, String baseUrl) {
        // HTTP/1.1 keeps it simple against any server; one small request gains nothing from HTTP/2.
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(TIMEOUT).build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(http);
        requestFactory.setReadTimeout(TIMEOUT);
        this.client = RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
            .build();
    }

    /** Throws a RestClientResponseException when Resend answers with an error status. */
    @Override
    public void send(String from, String to, ContactEmail email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", from);
        body.put("to", List.of(to));
        body.put("subject", email.subject());
        body.put("text", email.text());
        if (email.replyTo() != null) {
            body.put("reply_to", email.replyTo());
        }
        client.post().uri("/emails").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
    }
}
