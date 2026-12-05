package com.workmitra.auth.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.workmitra.auth.dto.TokenResponse;
import com.workmitra.auth.repository.AccountRepository.Identity;
import com.workmitra.auth.repository.AccountRepository.Role;
import java.text.ParseException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.OptionalLong;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class JwtTokens {
    private static final int LIFETIME_SECONDS = 3600;

    private final MACSigner signer;
    private final MACVerifier verifier;

    public JwtTokens(Environment environment) throws JOSEException {
        byte[] key = decodeKey(environment.getProperty("JWT_SECRET"));
        this.signer = new MACSigner(key);
        this.verifier = new MACVerifier(key);
    }

    public TokenResponse issue(Identity identity) {
        Instant issued = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        var claims = new JWTClaimsSet.Builder()
                .subject(Long.toString(identity.id()))
                .claim("role", identity.role().name())
                .issueTime(Date.from(issued))
                .expirationTime(Date.from(issued.plusSeconds(LIFETIME_SECONDS)))
                .build();
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        try {
            jwt.sign(signer);
            return new TokenResponse(jwt.serialize(), "Bearer", LIFETIME_SECONDS);
        } catch (JOSEException failure) {
            throw new IllegalStateException("Could not sign the JWT", failure);
        }
    }

    OptionalLong verify(String value) {
        try {
            SignedJWT jwt = SignedJWT.parse(value);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(verifier)) {
                return OptionalLong.empty();
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            String subject = claims.getSubject();
            Date issued = claims.getIssueTime();
            Date expires = claims.getExpirationTime();
            Instant now = Instant.now();
            if (subject == null || !subject.matches("[1-9][0-9]{0,18}")
                    || issued == null || expires == null || issued.toInstant().isAfter(now)
                    || !expires.toInstant().equals(issued.toInstant().plusSeconds(LIFETIME_SECONDS))
                    || !expires.toInstant().isAfter(now)) {
                return OptionalLong.empty();
            }
            String role = claims.getStringClaim("role");
            if (role == null) {
                return OptionalLong.empty();
            }
            Role.valueOf(role); // Validate the claim shape. Authorization uses the database role.
            return OptionalLong.of(Long.parseLong(subject));
        } catch (ParseException | JOSEException | IllegalArgumentException failure) {
            return OptionalLong.empty();
        }
    }

    private static byte[] decodeKey(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("JWT_SECRET is required");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException("JWT_SECRET must be valid Base64");
        }
        if (key.length < 32) {
            throw new IllegalStateException("JWT_SECRET must decode to at least 32 bytes");
        }
        return key;
    }
}
