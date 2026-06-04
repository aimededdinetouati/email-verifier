package com.example.emailverifier;

import com.example.emailverifier.model.*;
import com.example.emailverifier.dns.*;
import com.example.emailverifier.smtp.*;

import java.util.List;
import org.apache.commons.validator.routines.EmailValidator;

public class EmailVerifier {
    private final VerifierConfig config;
    private final DnsResolver dnsResolver;
    private final SmtpProber smtpProber;

    public EmailVerifier() {
        this(VerifierConfig.builder().build());
    }

    public EmailVerifier(VerifierConfig config) {
        this(config, new DnsResolver(config.getConnectTimeoutMs()));
    }

    public EmailVerifier(VerifierConfig config, DnsResolver dnsResolver) {
        this.config = config;
        this.dnsResolver = dnsResolver;
        this.smtpProber = new SmtpProber(config);
    }

    public EmailResult verify(String email) {
        if (email == null || !EmailValidator.getInstance().isValid(email)) {
            return new EmailResult(email, EmailStatus.INVALID, "invalid syntax");
        }

        String domain = extractDomain(email);

        List<String> mailServers;
        try {
            mailServers = dnsResolver.resolveMailServers(domain);
        } catch (DnsException e) {
            if (e.getErrorType() == DnsException.ErrorType.NO_MAIL_CAPABILITY) {
                return new EmailResult(email, EmailStatus.INVALID, e.getMessage());
            }
            return new EmailResult(email, EmailStatus.UNKNOWN, e.getMessage());
        }

        ProbeResult probeResult = smtpProber.probe(mailServers, email, domain, true);
        if (probeResult == null) {
            return classify(email, null, false);
        }

        return classify(email, probeResult.rcptReply(), probeResult.catchAll());
    }

    EmailResult classify(String email, SmtpReply reply, boolean catchAll) {
        if (reply == null) {
            return new EmailResult(email, EmailStatus.UNKNOWN, "No SMTP server responded");
        }

        if (isAntiSpamRejection(reply)) {
            String rawMessage = reply.lines().isEmpty() ? "" : " - " + reply.lines().get(0);
            return new EmailResult(email, EmailStatus.UNKNOWN, "Blocked by anti-spam (IP/hostname)" + rawMessage);
        }

        int code = reply.code();
        EmailStatus status = classify(code, catchAll);
        String reason = getReason(code, catchAll);

        return new EmailResult(email, status, reason);
    }

    private boolean isAntiSpamRejection(SmtpReply reply) {
        if (reply.code() / 100 == 2) {
            return false;
        }
        for (String line : reply.lines()) {
            String lower = line.toLowerCase();
            if (lower.contains("spam") || 
                lower.contains("blocked") || 
                lower.contains("banned") ||
                lower.contains("blacklisted") ||
                lower.contains("hostname") ||
                lower.contains("reverse dns") ||
                lower.contains("ptr")) {
                return true;
            }
        }
        return false;
    }

    EmailStatus classify(int code, boolean catchAll) {
        return switch (code) {
            case 250, 251 -> catchAll ? EmailStatus.RISKY : EmailStatus.VALID;
            case 550, 551, 553, 554 -> EmailStatus.INVALID;
            case 450, 451, 452, 421 -> EmailStatus.UNKNOWN;
            default -> switch (code / 100) {
                case 2 -> catchAll ? EmailStatus.RISKY : EmailStatus.VALID;
                case 5 -> EmailStatus.INVALID;
                case 4 -> EmailStatus.UNKNOWN;
                default -> EmailStatus.UNKNOWN;
            };
        };
    }

    String getReason(int code, boolean catchAll) {
        if (catchAll && code / 100 == 2) {
            return "catch-all domain";
        }
        return switch (code) {
            case 250 -> "mailbox accepted (250)";
            case 251 -> "user not local (251)";
            case 550 -> "mailbox not found (550)";
            case 551 -> "user not local (551)";
            case 553 -> "mailbox name not allowed (553)";
            case 554 -> "transaction failed (554)";
            case 450 -> "mailbox unavailable (450)";
            case 451 -> "greylisted (451)";
            case 452 -> "insufficient storage (452)";
            case 421 -> "service unavailable (421)";
            default -> switch (code / 100) {
                case 2 -> "mailbox accepted (" + code + ")";
                case 5 -> "permanent error (" + code + ")";
                case 4 -> "temporary error (" + code + ")";
                default -> "unexpected SMTP reply (" + code + ")";
            };
        };
    }

    String extractDomain(String email) {
        int atIndex = email.lastIndexOf('@');
        if (atIndex == -1 || atIndex == email.length() - 1) {
            return null;
        }
        String domain = email.substring(atIndex + 1).trim().toLowerCase();
        try {
            return java.net.IDN.toASCII(domain);
        } catch (IllegalArgumentException e) {
            return domain;
        }
    }
}
