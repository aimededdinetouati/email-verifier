package com.example.emailverifier.smtp;

import java.util.List;

public record ProbeResult(SmtpReply rcptReply, boolean catchAll) {}
