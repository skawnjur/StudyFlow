package com.cituccs.studyflow.Security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Issues and validates stateless HMAC-SHA256 (HS256) JWTs using standard JDK cryptography.
 * Always verifies header algorithm ("HS256"), constant-time HMAC signature, and expiration time.
 */
@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int MIN_SECRET_BYTES = 32;
    private static final Base64.Encoder BASE64_URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final byte[] signingKey;
    private final Duration expiration;
    private final Clock clock;

    @Autowired
    public JwtService(ObjectMapper objectMapper,
                      @Value("${studyflow.security.jwt.secret:}") String configuredSecret,
                      @Value("${studyflow.security.jwt.expiration-hours:24}") long expirationHours,
                      @Value("${spring.profiles.active:}") String activeProfiles) {
        this(objectMapper, configuredSecret, expirationHours, Clock.systemUTC(), isProdProfile(activeProfiles));
    }

    JwtService(ObjectMapper objectMapper, String configuredSecret, long expirationHours, Clock clock) {
        this(objectMapper, configuredSecret, expirationHours, clock, false);
    }

    JwtService(ObjectMapper objectMapper, String configuredSecret, long expirationHours, Clock clock, boolean prodMode) {
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.systemUTC();
        long safeHours = expirationHours > 0 ? expirationHours : 24;
        this.expiration = Duration.ofHours(safeHours);
        this.signingKey = resolveSigningKey(configuredSecret, prodMode);
    }

    private static boolean isProdProfile(String activeProfiles) {
        if (activeProfiles == null || activeProfiles.isBlank()) {
            return false;
        }
        for (String profile : activeProfiles.split(",")) {
            if ("prod".equalsIgnoreCase(profile.trim()) || "production".equalsIgnoreCase(profile.trim())) {
                return true;
            }
        }
        return false;
    }

    private byte[] resolveSigningKey(String configuredSecret, boolean prodMode) {
        String trimmed = configuredSecret != null ? configuredSecret.trim() : "";
        if (trimmed.isEmpty()) {
            if (prodMode) {
                throw new IllegalStateException(
                        "JWT_SECRET must be set (at least 32 characters) when running with the 'prod' profile.");
            }
            byte[] ephemeral = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(ephemeral);
            log.warn("JWT_SECRET is not set; generated an ephemeral in-memory signing key. "
                    + "Tokens will become invalid after server restarts. Set JWT_SECRET (32+ chars) in .env for persistence.");
            return ephemeral;
        }
        byte[] keyBytes = trimmed.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes (32 ASCII characters) long.");
        }
        return keyBytes;
    }

    public String generateToken(int userId, String email) {
        Instant now = clock.instant();
        Instant exp = now.plus(expiration);

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", String.valueOf(userId));
        payload.put("email", email != null ? email : "");
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", exp.getEpochSecond());

        try {
            String encodedHeader = BASE64_URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(header));
            String encodedPayload = BASE64_URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(payload));
            String signingInput = encodedHeader + "." + encodedPayload;
            String encodedSignature = BASE64_URL_ENCODER.encodeToString(sign(signingInput));
            return signingInput + "." + encodedSignature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate authentication token", ex);
        }
    }

    public Optional<AuthPrincipal> verifyToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }

        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }

        try {
            byte[] headerBytes = BASE64_URL_DECODER.decode(parts[0]);
            JsonNode header = objectMapper.readTree(headerBytes);
            if (!"HS256".equals(header.path("alg").asString(""))) {
                return Optional.empty();
            }

            String signingInput = parts[0] + "." + parts[1];
            byte[] expectedSig = sign(signingInput);
            byte[] providedSig = BASE64_URL_DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(expectedSig, providedSig)) {
                return Optional.empty();
            }

            byte[] payloadBytes = BASE64_URL_DECODER.decode(parts[1]);
            JsonNode payload = objectMapper.readTree(payloadBytes);

            long expEpoch = payload.path("exp").asLong(0L);
            if (expEpoch <= clock.instant().getEpochSecond()) {
                return Optional.empty();
            }

            String sub = payload.path("sub").asString("");
            int userId = Integer.parseInt(sub);
            if (userId <= 0) {
                return Optional.empty();
            }

            String email = payload.path("email").asString("");
            return Optional.of(new AuthPrincipal(userId, email));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private byte[] sign(String signingInput) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(signingKey, HMAC_ALGORITHM));
        return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
    }
}
