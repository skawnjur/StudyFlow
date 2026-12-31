package com.cituccs.studyflow.Service;

import com.cituccs.studyflow.DTO.GoogleLoginRequest;
import com.cituccs.studyflow.Entity.User;
import com.cituccs.studyflow.Repository.UserRepository;
import org.jose4j.jwa.AlgorithmConstraints;
import org.jose4j.jwk.HttpsJwks;
import org.jose4j.jws.AlgorithmIdentifiers;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.jwt.consumer.InvalidJwtException;
import org.jose4j.jwt.consumer.JwtConsumer;
import org.jose4j.jwt.consumer.JwtConsumerBuilder;
import org.jose4j.keys.resolvers.HttpsJwksVerificationKeyResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

/**
 * Verifies Google Sign-In tokens (either GIS ID tokens via Google JWKS or OAuth2 access tokens
 * via Google's tokeninfo + userinfo endpoints), auto-links matching verified emails, and returns
 * the StudyFlow User record so UserController can issue a standard StudyFlow JWT.
 */
@Service
public class GoogleAuthService {

    public record GoogleProfile(String sub, String email, boolean emailVerified, String fullName) {}

    @FunctionalInterface
    public interface TokenVerifier {
        GoogleProfile verify(GoogleLoginRequest request);
    }

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);
    private static final String GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";

    private final UserRepository userRepository;
    private final String googleClientId;
    private final TokenVerifier tokenVerifier;

    @Autowired
    public GoogleAuthService(
            UserRepository userRepository,
            ObjectMapper objectMapper,
            @Value("${studyflow.security.google.client-id:}") String googleClientId) {
        this.userRepository = userRepository;
        this.googleClientId = googleClientId != null ? googleClientId.trim() : "";

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(15));

        RestClient googleRestClient = RestClient.builder()
                .baseUrl("https://www.googleapis.com")
                .requestFactory(requestFactory)
                .build();

        HttpsJwks httpsJwks = new HttpsJwks(GOOGLE_JWKS_URL);
        HttpsJwksVerificationKeyResolver keyResolver = new HttpsJwksVerificationKeyResolver(httpsJwks);

        this.tokenVerifier = request -> verifyWithGoogle(request, keyResolver, googleRestClient, objectMapper);
    }

    // Package-private constructor for offline unit testing with a stubbed TokenVerifier
    GoogleAuthService(UserRepository userRepository, String googleClientId, TokenVerifier tokenVerifier) {
        this.userRepository = userRepository;
        this.googleClientId = googleClientId != null ? googleClientId.trim() : "";
        this.tokenVerifier = tokenVerifier;
    }

    public boolean isConfigured() {
        return !googleClientId.isBlank();
    }

    @Transactional
    public User authenticate(GoogleLoginRequest request) {
        if (!isConfigured()) {
            throw new IllegalStateException("Google Sign-In is not configured on the server.");
        }
        if (request == null
                || ((request.getCredential() == null || request.getCredential().isBlank())
                && (request.getAccessToken() == null || request.getAccessToken().isBlank()))) {
            throw new IllegalArgumentException("Google sign-in credential is required.");
        }

        GoogleProfile profile = tokenVerifier.verify(request);
        if (profile == null || profile.sub() == null || profile.sub().isBlank()
                || profile.email() == null || profile.email().isBlank()) {
            throw new IllegalArgumentException("Invalid Google account token.");
        }
        if (!profile.emailVerified()) {
            throw new IllegalArgumentException("Your Google email address must be verified before signing in.");
        }

        String googleSub = profile.sub().trim();
        String normalizedEmail = profile.email().trim().toLowerCase(Locale.ENGLISH);
        String displayName = (profile.fullName() != null && !profile.fullName().isBlank())
                ? profile.fullName().trim()
                : normalizedEmail.substring(0, normalizedEmail.indexOf('@'));

        // 1. Returning Google user (matched by immutable Google subject ID)
        Optional<User> bySub = userRepository.findByGoogleSub(googleSub);
        if (bySub.isPresent()) {
            User existing = bySub.get();
            boolean changed = false;
            if (!existing.isEmailVerified()) {
                existing.setEmailVerified(true);
                changed = true;
            }
            if ((existing.getFullName() == null || existing.getFullName().isBlank()) && !displayName.isBlank()) {
                existing.setFullName(displayName);
                changed = true;
            }
            return changed ? userRepository.save(existing) : existing;
        }

        // 2. Existing local account with the same verified email:
        //    - If the local account already verified its email, safely link as BOTH.
        //    - If unverified (prevents OAuth pre-account takeover), wipe the unverified local password!
        Optional<User> byEmail = userRepository.findByEmailIgnoreCase(normalizedEmail);
        if (byEmail.isPresent()) {
            User existing = byEmail.get();
            if (existing.getGoogleSub() != null && !existing.getGoogleSub().isBlank()
                    && !existing.getGoogleSub().equals(googleSub)) {
                throw new IllegalArgumentException("This email is already linked to a different Google account.");
            }
            existing.setGoogleSub(googleSub);
            if (existing.isEmailVerified() && existing.hasUsablePassword()) {
                existing.setAuthProvider("BOTH");
            } else {
                existing.setPasswordHash(User.UNUSABLE_PASSWORD_SENTINEL);
                existing.setAuthProvider("GOOGLE");
            }
            existing.setEmailVerified(true);
            if ((existing.getFullName() == null || existing.getFullName().isBlank()) && !displayName.isBlank()) {
                existing.setFullName(displayName);
            }
            return userRepository.save(existing);
        }

        // 3. Brand-new Google student account
        User created = new User();
        created.setEmail(normalizedEmail);
        created.setFullName(displayName);
        created.setGoogleSub(googleSub);
        created.setAuthProvider("GOOGLE");
        created.setEmailVerified(true);
        created.setPasswordHash(User.UNUSABLE_PASSWORD_SENTINEL);
        return userRepository.save(created);
    }

    private GoogleProfile verifyWithGoogle(GoogleLoginRequest request,
                                           HttpsJwksVerificationKeyResolver keyResolver,
                                           RestClient googleRestClient,
                                           ObjectMapper objectMapper) {
        if (request.getCredential() != null && !request.getCredential().isBlank()) {
            return verifyIdToken(request.getCredential().trim(), keyResolver);
        }
        return verifyAccessToken(request.getAccessToken().trim(), googleRestClient, objectMapper);
    }

    private GoogleProfile verifyIdToken(String idToken, HttpsJwksVerificationKeyResolver keyResolver) {
        try {
            JwtConsumer consumer = new JwtConsumerBuilder()
                    .setRequireExpirationTime()
                    .setAllowedClockSkewInSeconds(30)
                    .setRequireSubject()
                    .setExpectedIssuers(true, "https://accounts.google.com", "accounts.google.com")
                    .setExpectedAudience(googleClientId)
                    .setVerificationKeyResolver(keyResolver)
                    .setJwsAlgorithmConstraints(
                            AlgorithmConstraints.ConstraintType.PERMIT,
                            AlgorithmIdentifiers.RSA_USING_SHA256)
                    .build();

            JwtClaims claims = consumer.processToClaims(idToken);
            String sub = claims.getSubject();
            String email = claims.getStringClaimValue("email");
            Boolean emailVerified = claims.getClaimValue("email_verified", Boolean.class);
            String name = claims.getStringClaimValue("name");
            return new GoogleProfile(sub, email, Boolean.TRUE.equals(emailVerified), name);
        } catch (InvalidJwtException ex) {
            log.warn("Rejected invalid Google ID token: {}", ex.getMessage());
            throw new IllegalArgumentException("Google sign-in token is invalid or expired. Please try again.");
        } catch (Exception ex) {
            log.warn("Error verifying Google ID token: {}", ex.getMessage());
            throw new IllegalArgumentException("Could not verify Google sign-in right now. Please try again.");
        }
    }

    private GoogleProfile verifyAccessToken(String accessToken,
                                            RestClient googleRestClient,
                                            ObjectMapper objectMapper) {
        try {
            // Step 1: Verify the access token was minted for THIS app's GOOGLE_CLIENT_ID (prevents token confusion).
            String tokenInfoBody = googleRestClient.get()
                    .uri("/oauth2/v3/tokeninfo?access_token={token}", accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);

            JsonNode tokenInfo = objectMapper.readTree(tokenInfoBody);
            String aud = tokenInfo.path("aud").asString("");
            String azp = tokenInfo.path("azp").asString("");
            if (!googleClientId.equals(aud) && !googleClientId.equals(azp)) {
                throw new IllegalArgumentException("Google sign-in token was not issued for StudyFlow.");
            }

            // Step 2: Fetch verified user profile claims from Google's OIDC userinfo endpoint.
            String userInfoBody = googleRestClient.get()
                    .uri("/oauth2/v3/userinfo")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);

            JsonNode userInfo = objectMapper.readTree(userInfoBody);
            String sub = userInfo.path("sub").asString("");
            String email = userInfo.path("email").asString("");
            boolean emailVerified = userInfo.path("email_verified").asBoolean(false);
            String name = userInfo.path("name").asString("");
            return new GoogleProfile(sub, email, emailVerified, name);
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Error verifying Google access token ({})", ex.getClass().getSimpleName());
            throw new IllegalArgumentException("Google sign-in token is invalid or expired. Please try again.");
        }
    }
}
