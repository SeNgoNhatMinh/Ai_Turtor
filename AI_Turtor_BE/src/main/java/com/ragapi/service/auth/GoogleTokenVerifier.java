package com.ragapi.service.auth;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Service
public class GoogleTokenVerifier {
    private final GoogleIdTokenVerifier verifier;

    public GoogleTokenVerifier(@Value("${GOOGLE_CLIENT_ID:}") String clientId) {
        if (clientId == null || clientId.isBlank()) {
            verifier = null;
            return;
        }
        try {
            verifier = new GoogleIdTokenVerifier.Builder(
                    GoogleNetHttpTransport.newTrustedTransport(), GsonFactory.getDefaultInstance())
                    .setAudience(List.of(clientId.trim()))
                    .build();
        } catch (GeneralSecurityException | IOException exception) {
            throw new IllegalStateException("Cannot initialize Google sign-in verifier", exception);
        }
    }

    public GoogleIdentity verify(String credential) {
        if (verifier == null) throw new IllegalStateException("Google sign-in is not configured");
        if (credential == null || credential.isBlank() || credential.length() > 8192) {
            throw new IllegalArgumentException("Invalid Google credential");
        }
        try {
            // The Google library verifies signature, issuer, audience and expiry.
            GoogleIdToken token = verifier.verify(credential);
            if (token == null) throw new IllegalArgumentException("Invalid Google credential");
            GoogleIdToken.Payload payload = token.getPayload();
            if (!Boolean.TRUE.equals(payload.getEmailVerified()) || payload.getSubject() == null
                    || payload.getSubject().isBlank() || payload.getEmail() == null
                    || payload.getEmail().isBlank()) {
                throw new IllegalArgumentException("Google email is not verified");
            }
            return new GoogleIdentity(payload.getSubject(), payload.getEmail().trim(),
                    payload.getHostedDomain(), (String) payload.get("name"));
        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException("Google identity verification is unavailable", exception);
        }
    }

    public record GoogleIdentity(String subject, String email, String hostedDomain, String name) { }
}
