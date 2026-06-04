package com.example.emailverifier.smtp;

import java.util.List;

public record SmtpReply(int code, List<String> lines) {

    public boolean isPositive() {
        return code >= 200 && code < 300;
    }

    public boolean isTemporary() {
        return code >= 400 && code < 500;
    }

    public boolean isPermanent() {
        return code >= 500 && code < 600;
    }

    public String fullText() {
        return String.join("\n", lines);
    }
}
