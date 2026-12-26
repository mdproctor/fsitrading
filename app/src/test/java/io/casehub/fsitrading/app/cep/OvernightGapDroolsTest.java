package io.casehub.fsitrading.app.cep;

import io.casehub.fsitrading.app.situation.FsiTradingEventTypes;
import io.casehub.ras.api.DetectionSignal;
import io.casehub.ras.api.SituationContext;
import io.casehub.ras.drools.*;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OvernightGapDroolsTest {

    private DroolsGanglion ganglion;

    @BeforeEach
    void setUp() {
        var extractor = new MarketEventExtractor();
        var config = new DroolsGanglionConfig(
                "fsi-overnight-gap",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/overnight-gap.drl"), List.of());
        ganglion = new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }

    private CloudEvent priceTick(String instrument, double price, String phase,
                                  Instant time) {
        var json = String.format(
                "{\"instrument\":\"%s\",\"sector\":\"tech\",\"price\":%f,"
                + "\"volume\":500.0,\"averageVolume\":500.0,\"marketPhase\":\"%s\"}",
                instrument, price, phase);
        return CloudEventBuilder.v1()
                .withId("evt-" + time.toEpochMilli())
                .withSource(URI.create("/test"))
                .withType(FsiTradingEventTypes.PRICE_TICK)
                .withTime(OffsetDateTime.ofInstant(time, ZoneOffset.UTC))
                .withDataContentType("application/json")
                .withData(json.getBytes())
                .build();
    }

    private SituationContext ctx() {
        return SituationContext.initial("sit-1", "AAPL", "tenant-1",
                Instant.parse("2026-12-26T09:00:00Z"));
    }

    @Test
    void detectsOvernightGap() {
        var context = ctx();
        var close = Instant.parse("2026-12-26T16:00:00Z");
        var open = Instant.parse("2026-12-27T09:30:00Z");
        ganglion.detect(priceTick("AAPL", 100.0, "CLOSE", close), context);
        var result = ganglion.detect(priceTick("AAPL", 95.0, "OPEN", open), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.DETECTED);
        assertThat(result.confidence()).isGreaterThanOrEqualTo(0.9);
    }

    @Test
    void noDetectionWithSmallGap() {
        var context = ctx();
        var close = Instant.parse("2026-12-26T16:00:00Z");
        var open = Instant.parse("2026-12-27T09:30:00Z");
        ganglion.detect(priceTick("AAPL", 100.0, "CLOSE", close), context);
        var result = ganglion.detect(priceTick("AAPL", 99.0, "OPEN", open), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
    }
}
