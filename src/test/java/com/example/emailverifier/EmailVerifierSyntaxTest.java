package com.example.emailverifier;

import com.example.emailverifier.model.*;
import com.example.emailverifier.smtp.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * UT-3: Tests for syntax validation (early-return path in verify())
 * and the extractDomain() helper.
 */
class EmailVerifierSyntaxTest {

    private EmailVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new EmailVerifier();
    }

    // ── Syntax validation via verify() ──────────────────────────────────

    @Nested
    @DisplayName("Syntax validation: invalid inputs → INVALID without network")
    class SyntaxValidation {

        @Test
        @DisplayName("null → INVALID with 'invalid syntax'")
        void nullInput_isInvalid() {
            EmailResult result = verifier.verify(null);
            assertEquals(EmailStatus.INVALID, result.status());
            assertEquals("invalid syntax", result.reason());
            assertNull(result.email());
        }

        @Test
        @DisplayName("empty string → INVALID")
        void emptyString_isInvalid() {
            EmailResult result = verifier.verify("");
            assertEquals(EmailStatus.INVALID, result.status());
            assertEquals("invalid syntax", result.reason());
        }

        @Test
        @DisplayName("no @ sign → INVALID")
        void noAtSign_isInvalid() {
            EmailResult result = verifier.verify("foobar");
            assertEquals(EmailStatus.INVALID, result.status());
        }

        @Test
        @DisplayName("double @ → INVALID")
        void doubleAt_isInvalid() {
            EmailResult result = verifier.verify("a@@b.com");
            assertEquals(EmailStatus.INVALID, result.status());
        }

        @Test
        @DisplayName("missing local part → INVALID")
        void missingLocalPart_isInvalid() {
            EmailResult result = verifier.verify("@example.com");
            assertEquals(EmailStatus.INVALID, result.status());
        }

        @Test
        @DisplayName("missing domain → INVALID")
        void missingDomain_isInvalid() {
            EmailResult result = verifier.verify("user@");
            assertEquals(EmailStatus.INVALID, result.status());
        }

        @Test
        @DisplayName("spaces in address → INVALID")
        void spacesInAddress_isInvalid() {
            EmailResult result = verifier.verify("user @example.com");
            assertEquals(EmailStatus.INVALID, result.status());
        }
    }

    // ── extractDomain() ─────────────────────────────────────────────────

    @Nested
    @DisplayName("extractDomain(email) → normalized domain")
    class ExtractDomain {

        @Test
        @DisplayName("normal address → domain part")
        void normalAddress() {
            assertEquals("example.com", verifier.extractDomain("user@example.com"));
        }

        @Test
        @DisplayName("mixed-case domain → lowercased")
        void mixedCase_isLowercased() {
            assertEquals("example.com", verifier.extractDomain("user@EXAMPLE.COM"));
        }

        @Test
        @DisplayName("multiple @ signs → uses last one")
        void multipleAts_usesLast() {
            assertEquals("example.com", verifier.extractDomain("user@sub@example.com"));
        }

        @Test
        @DisplayName("trailing whitespace → trimmed")
        void trailingWhitespace_isTrimmed() {
            assertEquals("example.com", verifier.extractDomain("user@example.com "));
        }

        @Test
        @DisplayName("no @ sign → null")
        void noAtSign_returnsNull() {
            assertNull(verifier.extractDomain("noemail"));
        }

        @Test
        @DisplayName("@ at end → null")
        void atAtEnd_returnsNull() {
            assertNull(verifier.extractDomain("user@"));
        }

        @Test
        @DisplayName("IDN domain → converted to ASCII")
        void idnDomain_convertedToAscii() {
            String domain = verifier.extractDomain("user@münchen.de");
            assertEquals("xn--mnchen-3ya.de", domain);
        }
    }
}
