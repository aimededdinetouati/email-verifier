package com.example.emailverifier;

import com.example.emailverifier.model.EmailResult;
import com.example.emailverifier.model.VerifierConfig;

import java.util.List;

public class Main {
    public static void main(String[] args) {
        VerifierConfig config = VerifierConfig.builder()
                .heloHost("localhost")
                .mailFrom("kounouyaru@gmail.com")
                .build();
        EmailVerifier verifier = new EmailVerifier(config);


        List<String> emailsToTest = List.of(
            "aimadeddinetouati@gmail.com", // valid email - personal
            "xyzaimedxyz9999whyisthatinvalid@gmail.com", //invalid email
            "aimededdinetouati@proton.me",      // valid email - personal
            "aimededdine.touati@a-tdd.net", // valid email - work
            "koussaila.benabdelouahab@a-tdd.net", // valid email - work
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
