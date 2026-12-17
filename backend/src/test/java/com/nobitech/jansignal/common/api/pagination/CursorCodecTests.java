package com.nobitech.jansignal.common.api.pagination;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CursorCodecTests {

    private final CursorProperties props = new CursorProperties();
    private final Instant fixedNow = Instant.parse("2026-12-17T15:00:00Z");
    private final CursorCodec codec = new CursorCodec(props, Clock.fixed(fixedNow, ZoneOffset.UTC));

    @Test
    void encodeAndDecodeRoundTripSucceeds() {
        CursorContext ctx = CursorContext.versionHistory("t1", "v1", "ann1");
        Map<String, AttributeValue> key = Map.of(
                "PK", AttributeValue.builder().s("TENANT#t1#VENUE#v1#ANN#ann1").build(),
                "SK", AttributeValue.builder().s("VERSION#000002").build());

        String token = codec.encode(key, ctx);
        assertThat(token).startsWith("v1.");

        Map<String, AttributeValue> decoded = codec.decode(token, ctx);
        assertThat(decoded.get("PK").s()).isEqualTo("TENANT#t1#VENUE#v1#ANN#ann1");
        assertThat(decoded.get("SK").s()).isEqualTo("VERSION#000002");
    }

    @Test
    void tamperedExpiredOversizedOrCrossScopeCursorsAreRejected() {
        CursorContext ctx = CursorContext.versionHistory("t1", "v1", "ann1");
        Map<String, AttributeValue> key = Map.of("PK", AttributeValue.builder().s("k").build());
        String token = codec.encode(key, ctx);

        // Tampered signature
        String tampered = token.substring(0, token.length() - 2) + "XX";
        assertThatThrownBy(() -> codec.decode(tampered, ctx))
                .isInstanceOf(IllegalArgumentException.class);

        // Malformed / unsigned
        assertThatThrownBy(() -> codec.decode("v1.abc", ctx))
                .isInstanceOf(IllegalArgumentException.class);

        // Oversized
        assertThatThrownBy(() -> codec.decode("v1." + "a".repeat(3000) + ".sig", ctx))
                .isInstanceOf(IllegalArgumentException.class);

        // Cross-tenant, cross-venue, cross-announcement, cross-query, public-vs-protected
        assertThatThrownBy(() -> codec.decode(token, CursorContext.versionHistory("t2", "v1", "ann1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode(token, CursorContext.versionHistory("t1", "v2", "ann1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode(token, CursorContext.versionHistory("t1", "v1", "ann2")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode(token, CursorContext.protectedQueue("VERIFICATION_QUEUE", "t1", "v1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.decode(token, CursorContext.publicFeed("t1", "v1")))
                .isInstanceOf(IllegalArgumentException.class);

        // Expired
        CursorCodec laterCodec = new CursorCodec(props,
                Clock.fixed(fixedNow.plusSeconds(props.getTtlSeconds() + 10), ZoneOffset.UTC));
        assertThatThrownBy(() -> laterCodec.decode(token, ctx))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
