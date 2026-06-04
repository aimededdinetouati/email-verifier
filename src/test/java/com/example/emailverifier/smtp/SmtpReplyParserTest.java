package com.example.emailverifier.smtp;

import com.example.emailverifier.model.VerifierConfig;

import com.example.emailverifier.model.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UT-2: Tests for SmtpProber.readReply(BufferedReader).
 * Feeds crafted input via StringReader to exercise the multi-line SMTP parser.
 */
class SmtpReplyParserTest {

    private final SmtpProber prober = new SmtpProber(VerifierConfig.builder().build());

    private SmtpReply readReply(String input) throws IOException {
        BufferedReader reader = new BufferedReader(new StringReader(input));
        return prober.readReply(reader);
    }

    @Test
    @DisplayName("Single-line 250 OK")
    void singleLine250() throws IOException {
        SmtpReply reply = readReply("250 OK\r\n");
        assertNotNull(reply);
        assertEquals(250, reply.code());
        assertEquals(1, reply.lines().size());
        assertTrue(reply.isPositive());
    }

    @Test
    @DisplayName("Multi-line EHLO response (3 lines)")
    void multiLineEhlo() throws IOException {
        String input = "250-smtp.example.com\r\n"
                + "250-SIZE 35882577\r\n"
                + "250 8BITMIME\r\n";
        SmtpReply reply = readReply(input);
        assertNotNull(reply);
        assertEquals(250, reply.code());
        assertEquals(3, reply.lines().size());
        assertTrue(reply.isPositive());
    }

    @Test
    @DisplayName("550 rejection is permanent")
    void rejection550() throws IOException {
        SmtpReply reply = readReply("550 No such user\r\n");
        assertNotNull(reply);
        assertEquals(550, reply.code());
        assertEquals(1, reply.lines().size());
        assertTrue(reply.isPermanent());
        assertFalse(reply.isPositive());
    }

    @Test
    @DisplayName("451 temporary failure")
    void temporary451() throws IOException {
        SmtpReply reply = readReply("451 Try again later\r\n");
        assertNotNull(reply);
        assertEquals(451, reply.code());
        assertTrue(reply.isTemporary());
        assertFalse(reply.isPositive());
        assertFalse(reply.isPermanent());
    }

    @Test
    @DisplayName("Empty stream → null")
    void emptyStream_returnsNull() throws IOException {
        SmtpReply reply = readReply("");
        assertNull(reply);
    }

    @Test
    @DisplayName("Malformed short line → code -1")
    void malformedShortLine() throws IOException {
        SmtpReply reply = readReply("OK\r\n");
        assertNotNull(reply);
        assertEquals(-1, reply.code());
    }

    @Test
    @DisplayName("Malformed non-numeric prefix → code -1")
    void malformedNonNumeric() throws IOException {
        SmtpReply reply = readReply("ABC Hello\r\n");
        assertNotNull(reply);
        assertEquals(-1, reply.code());
    }

    @Test
    @DisplayName("220 greeting is parsed correctly")
    void greeting220() throws IOException {
        SmtpReply reply = readReply("220 mail.example.com ESMTP Postfix\r\n");
        assertNotNull(reply);
        assertEquals(220, reply.code());
        assertTrue(reply.isPositive());
        assertEquals(1, reply.lines().size());
    }

    @Test
    @DisplayName("Multi-line 220 greeting")
    void multiLineGreeting() throws IOException {
        String input = "220-mail.example.com ESMTP\r\n"
                + "220 Ready\r\n";
        SmtpReply reply = readReply(input);
        assertNotNull(reply);
        assertEquals(220, reply.code());
        assertEquals(2, reply.lines().size());
    }
}
