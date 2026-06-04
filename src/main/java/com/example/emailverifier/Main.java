package com.example.emailverifier;

import com.example.emailverifier.model.EmailResult;
import java.util.List;

public class Main {
    public static void main(String[] args) {
        EmailVerifier verifier = new EmailVerifier();
        
        List<String> emailsToTest = List.of(
            "kounouyaru@gmail.com",             // valid email - personal
            "aimededdinetouati@proton.me",      // valid email - personal
            "test@gmail.com",                  // Valid domain, but user probably won't exist (550)
            "nonexistent@thisdomaindoesnotexist.xyz", // Invalid domain (DNS fail)
            "admin@microsoft.com"              // Valid domain
        );

        System.out.println("Starting Email Verification...");
        System.out.println("===============================\n");
        
        for (String email : emailsToTest) {
            System.out.println("Verifying: " + email);
            EmailResult result = verifier.verify(email);
            System.out.println("  Status: " + result.status());
            System.out.println("  Reason: " + result.reason());
            System.out.println("-------------------------------");
        }
        
        System.out.println("\nVerification Complete.");
    }
}
