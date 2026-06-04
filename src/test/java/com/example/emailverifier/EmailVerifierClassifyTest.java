package com.example.emailverifier;

import com.example.emailverifier.model.*;
import com.example.emailverifier.smtp.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UT-1: Tests for the classification logic in EmailVerifier.
 * Covers classify(int, boolean) and getReason(int, boolean).
 */
class EmailVerifierClassifyTest {

    private EmailVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new EmailVerifier();
    }

    // ── classify(int, boolean) ──────────────────────────────────────────

    @Nested
    @DisplayName("classify(code, catchAll) → EmailStatus")
    class ClassifyStatus {

        @Test
        @DisplayName("250 accepted, no catch-all → VALID")
        void accepted250_noCatchAll_isValid() {
            assertEquals(EmailStatus.VALID, verifier.classify(250, false));
        }

        @Test
        @DisplayName("251 accepted, no catch-all → VALID")
        void accepted251_noCatchAll_isValid() {
            assertEquals(EmailStatus.VALID, verifier.classify(251, false));
        }

        @Test
        @DisplayName("250 accepted, catch-all → RISKY")
        void accepted250_catchAll_isRisky() {
            assertEquals(EmailStatus.RISKY, verifier.classify(250, true));
        }

        @ParameterizedTest(name = "code {0} → INVALID")
        @CsvSource({"550", "551", "553", "554"})
        @DisplayName("Known permanent rejection codes → INVALID")
        void permanentRejection_isInvalid(int code) {
            assertEquals(EmailStatus.INVALID, verifier.classify(code, false));
        }

        @ParameterizedTest(name = "code {0} → UNKNOWN")
        @CsvSource({"450", "451", "452", "421"})
        @DisplayName("Known temporary failure codes → UNKNOWN")
        void temporaryFailure_isUnknown(int code) {
            assertEquals(EmailStatus.UNKNOWN, verifier.classify(code, false));
        }

        @Test
        @DisplayName("Unknown 2xx code, no catch-all → VALID (fallback)")
        void unknown2xx_noCatchAll_isValid() {
            assertEquals(EmailStatus.VALID, verifier.classify(252, false));
        }

        @Test
        @DisplayName("Unknown 2xx code, catch-all → RISKY (fallback)")
        void unknown2xx_catchAll_isRisky() {
            assertEquals(EmailStatus.RISKY, verifier.classify(252, true));
        }

        @Test
        @DisplayName("Unknown 5xx code → INVALID (fallback)")
        void unknown5xx_isInvalid() {
            assertEquals(EmailStatus.INVALID, verifier.classify(599, false));
        }

        @Test
        @DisplayName("Unknown 4xx code → UNKNOWN (fallback)")
        void unknown4xx_isUnknown() {
            assertEquals(EmailStatus.UNKNOWN, verifier.classify(499, false));
        }

        @Test
        @DisplayName("Completely unexpected code (e.g. 399) → UNKNOWN")
        void unexpectedCode_isUnknown() {
            assertEquals(EmailStatus.UNKNOWN, verifier.classify(399, false));
        }
    }

    // ── getReason(int, boolean) ─────────────────────────────────────────

    @Nested
    @DisplayName("getReason(code, catchAll) → reason string")
    class GetReason {

        @Test
        @DisplayName("catch-all overrides reason for any 2xx code")
        void catchAll_overridesReason() {
            assertEquals("catch-all domain", verifier.getReason(250, true));
            assertEquals("catch-all domain", verifier.getReason(252, true));
        }

        @Test
        @DisplayName("250 → 'mailbox accepted (250)'")
        void code250_reason() {
            assertTrue(verifier.getReason(250, false).contains("250"));
            assertTrue(verifier.getReason(250, false).contains("mailbox accepted"));
        }

        @Test
        @DisplayName("550 → 'mailbox not found (550)'")
        void code550_reason() {
            assertTrue(verifier.getReason(550, false).contains("550"));
            assertTrue(verifier.getReason(550, false).contains("mailbox not found"));
        }

        @Test
        @DisplayName("451 → 'greylisted (451)'")
        void code451_reason() {
            assertTrue(verifier.getReason(451, false).contains("451"));
            assertTrue(verifier.getReason(451, false).contains("greylisted"));
        }

        @Test
        @DisplayName("421 → 'service unavailable (421)'")
        void code421_reason() {
            assertTrue(verifier.getReason(421, false).contains("421"));
            assertTrue(verifier.getReason(421, false).contains("service unavailable"));
        }

        @Test
        @DisplayName("Unknown 5xx → 'permanent error (code)'")
        void unknown5xx_reason() {
            String reason = verifier.getReason(599, false);
            assertTrue(reason.contains("permanent error"));
            assertTrue(reason.contains("599"));
        }
    }

    // ── classify(String, SmtpReply, boolean) → EmailResult ──────────────

    @Nested
    @DisplayName("classify(email, reply, catchAll) → EmailResult")
    class ClassifyResult {

        @Test
        @DisplayName("null reply → UNKNOWN with 'No SMTP server responded'")
        void nullReply_isUnknown() {
            EmailResult result = verifier.classify("test@example.com", null, false);
            assertEquals(EmailStatus.UNKNOWN, result.status());
            assertEquals("No SMTP server responded", result.reason());
            assertEquals("test@example.com", result.email());
        }

        @Test
        @DisplayName("250 reply, no catch-all → VALID")
        void positiveReply_noCatchAll_isValid() {
            SmtpReply reply = new SmtpReply(250, List.of("250 OK"));
            EmailResult result = verifier.classify("user@example.com", reply, false);
            assertEquals(EmailStatus.VALID, result.status());
        }

        @Test
        @DisplayName("250 reply, catch-all → RISKY")
        void positiveReply_catchAll_isRisky() {
            SmtpReply reply = new SmtpReply(250, List.of("250 OK"));
            EmailResult result = verifier.classify("user@example.com", reply, true);
            assertEquals(EmailStatus.RISKY, result.status());
            assertTrue(result.reason().contains("catch-all"));
        }

        @Test
        @DisplayName("550 with anti-spam keywords → UNKNOWN with 'Blocked by anti-spam'")
        void antiSpamRejection_isUnknown() {
            SmtpReply reply = new SmtpReply(550, List.of("550 5.7.1 Recipient address rejected: Cannot find your hostname"));
            EmailResult result = verifier.classify("user@example.com", reply, false);
            assertEquals(EmailStatus.UNKNOWN, result.status());
            assertTrue(result.reason().contains("Blocked by anti-spam"));
            assertTrue(result.reason().contains("Cannot find your hostname"));
        }
    }
}
