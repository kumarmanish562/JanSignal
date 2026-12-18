package com.nobitech.jansignal.auth.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CognitoJwtSecurityTests {

    private static final String ISSUER = "https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu";
    private static final String CLIENT_ID = "65fl4leuq5bi7rf1d9iuok40d8";

    private OAuth2TokenValidator<Jwt> validator() {
        CognitoSecurityProperties props = new CognitoSecurityProperties();
        props.setEnabled(true);
        props.setIssuerUri(ISSUER);
        props.setClientId(CLIENT_ID);
        return CognitoJwtConfig.buildValidator(props);
    }

    @Test
    void validCognitoAccessTokenPassesValidation() {
        Jwt jwt = buildJwt(ISSUER, "sub-123", "access", CLIENT_ID, Instant.now().plusSeconds(300));
        assertThat(validator().validate(jwt).hasErrors()).isFalse();
    }

    @Test
    void wrongIssuerExpiredIdTokenWrongClientOrMissingSubAreRejected() {
        OAuth2TokenValidator<Jwt> v = validator();
        Instant future = Instant.now().plusSeconds(300);

        assertThat(v.validate(buildJwt("https://evil.example.com", "sub-123", "access", CLIENT_ID, future)).hasErrors()).isTrue();
        assertThat(v.validate(buildJwt(ISSUER, "sub-123", "access", CLIENT_ID, Instant.now().minusSeconds(120))).hasErrors()).isTrue();
        assertThat(v.validate(buildJwt(ISSUER, "sub-123", "id", CLIENT_ID, future)).hasErrors()).isTrue();
        assertThat(v.validate(buildJwt(ISSUER, "sub-123", "access", "wrong-client", future)).hasErrors()).isTrue();
        assertThat(v.validate(buildJwt(ISSUER, " ", "access", CLIENT_ID, future)).hasErrors()).isTrue();
    }

    @Test
    void cryptographicRs256DecoderAcceptsValidTokenAndRejectsWrongKeyOrTamperedPayload() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair trustedKp = kpg.generateKeyPair();
        KeyPair untrustedKp = kpg.generateKeyPair();

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) trustedKp.getPublic()).build();
        decoder.setJwtValidator(validator());

        String validToken = signRs256((RSAPrivateKey) trustedKp.getPrivate(), ISSUER, "sub-rsa-1", "access", CLIENT_ID);
        Jwt decoded = decoder.decode(validToken);
        assertThat(decoded.getSubject()).isEqualTo("sub-rsa-1");

        String wrongKeyToken = signRs256((RSAPrivateKey) untrustedKp.getPrivate(), ISSUER, "sub-rsa-1", "access", CLIENT_ID);
        assertThatThrownBy(() -> decoder.decode(wrongKeyToken)).isInstanceOf(JwtException.class);

        String[] parts = validToken.split("\\.");
        String tampered = parts[0] + "." + parts[1] + "a." + parts[2];
        assertThatThrownBy(() -> decoder.decode(tampered)).isInstanceOf(JwtException.class);
    }

    private String signRs256(RSAPrivateKey privateKey, String iss, String sub, String tokenUse, String clientId) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(iss)
                .subject(sub)
                .claim("token_use", tokenUse)
                .claim("client_id", clientId)
                .issueTime(Date.from(Instant.now().minusSeconds(10)))
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();
        SignedJWT signed = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        signed.sign(new RSASSASigner(privateKey));
        return signed.serialize();
    }

    private Jwt buildJwt(String iss, String sub, String tokenUse, String clientId, Instant exp) {
        return new Jwt(
                "token-value",
                exp.minusSeconds(300),
                exp,
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", iss,
                        "sub", sub,
                        "token_use", tokenUse,
                        "client_id", clientId));
    }
}
