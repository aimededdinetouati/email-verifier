package com.example.emailverifier.integration;

import com.example.emailverifier.*;
import com.example.emailverifier.model.*;
import com.example.emailverifier.dns.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * IT-3: Catch-all domain integration test.
 * Both the real address AND the fake catch-all probe address are accepted (250).
 * Expected result: RISKY (catch-all domain).
 */
class CatchAllIntegrationTest {

    private FakeSmtpServer fakeServer;

    @BeforeEach
    void setUp() throws IOException {
        // Accept ALL addresses → catch-all domain
        fakeServer = new FakeSmtpServer(Map.of(
                "RCPT TO:DEFAULT", "250 OK"   // everything accepted
        ));
        fakeServer.start();
    }

    @AfterEach
    void tearDown() {
        fakeServer.stop();
    }

    @Test
    @DisplayName("Catch-all domain (both accepted) → RISKY status")
    void catchAllDomain_returnsRisky() {
        VerifierConfig config = VerifierConfig.builder()
                .port(fakeServer.getPort())
                .connectTimeoutMs(2000)
                .readTimeoutMs(2000)
                .build();

        DnsResolver stubDns = new DnsResolver(2000) {
            @Override
            public List<String> resolveMailServers(String domain) {
                return List.of("localhost");
            }
        };

        EmailVerifier verifier = new EmailVerifier(config, stubDns);
        EmailResult result = verifier.verify("anyone@catchall.com");

        assertEquals(EmailStatus.RISKY, result.status());
        assertTrue(result.reason().contains("catch-all"));
        assertEquals("anyone@catchall.com", result.email());
    }
}
