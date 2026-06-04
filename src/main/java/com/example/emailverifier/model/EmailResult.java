package com.example.emailverifier.model;

public record EmailResult(String email, EmailStatus status, String reason) {}
