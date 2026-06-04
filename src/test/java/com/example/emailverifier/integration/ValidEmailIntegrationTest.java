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
 * IT-1: Happy-path integration test.
 * The real address is accepted (250), the fake catch-all probe is rejected (550).
 * Expected result: VALID.
 */
class ValidEmailIntegrationTest {

    private FakeSmtpServer fakeServer;

    @BeforeEach
    void setUp() throws IOException {
        fakeServer = new FakeSmtpServer(Map.of(
                "RCPT TO:<user@test.com>", "250 OK",
                "RCPT TO:DEFAULT",         "550 No such user"   // fake address rejected → not catch-all
        ));
        fakeServer.start();
    }

    @AfterEach
    void tearDown() {
        fakeServer.stop();
    }

    @Test
    @DisplayName("Valid email → VALID status, and DATA is never sent")
    void validEmail_returnsValid() {
        VerifierConfig config = VerifierConfig.builder()
                .port(fakeServer.getPort())
                .connectTimeoutMs(2000)
                .readTimeoutMs(2000)
                .build();

        // Stub DNS to return localhost
        DnsResolver stubDns = new DnsResolver(2000) {
            @Override
            public List<String> resolveMailServers(String domain) {
                return List.of("localhost");
            }
        };

        EmailVerifier verifier = new EmailVerifier(config, stubDns);
        EmailResult result = verifier.verify("user@test.com");

        assertEquals(EmailStatus.VALID, result.status());
        assertTrue(result.reason().contains("250"));
        assertEquals("user@test.com", result.email());

        // Assert DATA is never sent
        List<String> commands = fakeServer.getReceivedCommands();
        assertTrue(commands.stream().noneMatch(cmd -> cmd.toUpperCase().startsWith("DATA")),
                "DATA must never be sent, but received commands were: " + commands);
    }
}
