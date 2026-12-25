package com.mazhar.portfolio.notification;

import com.mazhar.portfolio.entity.ContactMessage;
import jakarta.mail.internet.InternetAddress;

/**
 * The email the owner gets for one contact message, already made safe to send whichever way it goes out
 * (SMTP or an HTTP email API).
 *
 * <p>Everything the visitor typed is untrusted and ends up in an email header (subject) or in the body.
 * Headers are the dangerous part: a name containing a line break could otherwise inject extra headers such
 * as {@code Bcc:}. So control characters are stripped from anything used in the subject, the visitor's
 * address is only used as Reply-To if it parses strictly, and the body is plain text.
 *
 * @param replyTo the visitor's address, or null when it is not a strictly valid address
 */
public record ContactEmail(String subject, String text, String replyTo) {

    private static final int MAX_SUBJECT_PART = 80;

    public static ContactEmail of(ContactMessage message) {
        String subject = "[Portfolio] " + headerSafe(message.getName()) + ": " + headerSafe(message.getSubject());
        String replyTo = isStrictlyValidAddress(message.getEmail()) ? message.getEmail() : null;
        return new ContactEmail(subject, body(message), replyTo);
    }

    /** Control characters (line breaks above all) become spaces, then the text is shortened. */
    static String headerSafe(String value) {
        String cleaned = value == null ? "" : value.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]+", " ").strip();
        return cleaned.length() <= MAX_SUBJECT_PART ? cleaned : cleaned.substring(0, MAX_SUBJECT_PART - 1) + "…";
    }

    private static boolean isStrictlyValidAddress(String address) {
        if (address == null || address.chars().anyMatch(Character::isISOControl)) {
            return false;
        }
        try {
            new InternetAddress(address, true).validate();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static String body(ContactMessage message) {
        StringBuilder text = new StringBuilder("New message from your portfolio contact form\n\n");
        text.append("Name: ").append(message.getName()).append('\n');
        text.append("Email: ").append(message.getEmail()).append('\n');
        appendIfPresent(text, "Company", message.getCompany());
        appendIfPresent(text, "Project type", message.getProjectType());
        appendIfPresent(text, "Budget", message.getBudget());
        appendIfPresent(text, "Timeline", message.getTimeline());
        text.append("Subject: ").append(message.getSubject()).append("\n\n");
        text.append("Message:\n").append(message.getMessage()).append("\n\n");
        text.append("---\nStored as message ").append(message.getId()).append(" at ").append(message.getCreatedAt())
            .append(". Reply to this email to answer the visitor directly.\n");
        return text.toString();
    }

    private static void appendIfPresent(StringBuilder text, String label, String value) {
        if (value != null && !value.isBlank()) {
            text.append(label).append(": ").append(value).append('\n');
        }
    }
}
