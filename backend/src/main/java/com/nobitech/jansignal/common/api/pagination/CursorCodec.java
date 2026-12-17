package com.nobitech.jansignal.common.api.pagination;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
public class CursorCodec {

    private static final String VERSION = "v1";
    private static final String HMAC_ALG = "HmacSHA256";

    private final CursorProperties properties;
    private final Clock clock;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public CursorCodec(CursorProperties properties) {
        this(properties, Clock.systemUTC());
    }

    public CursorCodec(CursorProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public String encode(Map<String, AttributeValue> lastEvaluatedKey, CursorContext context) {
        if (lastEvaluatedKey == null || lastEvaluatedKey.isEmpty()) {
            return null;
        }
        Map<String, String> keyMap = new LinkedHashMap<>();
        for (Map.Entry<String, AttributeValue> entry : lastEvaluatedKey.entrySet()) {
            if (entry.getValue() != null && entry.getValue().s() != null) {
                keyMap.put(entry.getKey(), entry.getValue().s());
            }
        }
        long expiresAtEpoch = clock.instant().plusSeconds(properties.getTtlSeconds()).getEpochSecond();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("qt", context.queryType());
        payload.put("t", context.tenantId());
        payload.put("v", context.venueId());
        payload.put("a", context.announcementId());
        payload.put("pub", context.publicScope());
        payload.put("exp", expiresAtEpoch);
        payload.put("k", keyMap);

        try {
            byte[] jsonBytes = objectMapper.writeValueAsBytes(payload);
            String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(jsonBytes);
            String signingInput = VERSION + "." + encodedPayload;
            String sig = sign(signingInput);
            return signingInput + "." + sig;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encode pagination cursor", e);
        }
    }

    public Map<String, AttributeValue> decode(String cursor, CursorContext expectedContext) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        if (cursor.length() > properties.getMaxLength()) {
            throw new IllegalArgumentException("Invalid pagination cursor");
        }
        String[] parts = cursor.split("\\.", -1);
        if (parts.length != 3 || !VERSION.equals(parts[0])) {
            throw new IllegalArgumentException("Invalid pagination cursor");
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        if (!MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Invalid pagination cursor");
        }

        try {
            byte[] jsonBytes = Base64.getUrlDecoder().decode(parts[1]);
            JsonNode node = objectMapper.readTree(jsonBytes);
            long exp = node.get("exp").asLong();
            if (Instant.ofEpochSecond(exp).isBefore(clock.instant())) {
                throw new IllegalArgumentException("Pagination cursor expired");
            }

            String qt = textOrNull(node.get("qt"));
            String t = textOrNull(node.get("t"));
            String v = textOrNull(node.get("v"));
            String a = textOrNull(node.get("a"));
            boolean pub = node.get("pub").asBoolean();

            if (!Objects.equals(qt, expectedContext.queryType())
                    || !Objects.equals(t, expectedContext.tenantId())
                    || !Objects.equals(v, expectedContext.venueId())
                    || !Objects.equals(a, expectedContext.announcementId())
                    || pub != expectedContext.publicScope()) {
                throw new IllegalArgumentException("Pagination cursor scope mismatch");
            }

            Map<String, AttributeValue> keyMap = new LinkedHashMap<>();
            JsonNode kNode = node.get("k");
            if (kNode != null && kNode.isObject()) {
                kNode.properties().forEach(entry ->
                        keyMap.put(entry.getKey(), AttributeValue.builder().s(entry.getValue().asText()).build()));
            }
            return keyMap;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid pagination cursor");
        }
    }

    private String textOrNull(JsonNode node) {
        return (node == null || node.isNull()) ? null : node.asText();
    }

    private String sign(String input) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(properties.getSecret().getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            byte[] raw = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign pagination cursor", e);
        }
    }
}
