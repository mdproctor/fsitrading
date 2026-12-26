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

class LiquidityGapDroolsTest {

    private DroolsGanglion ganglion;

    @BeforeEach
    void setUp() {
        var extractor = new MarketEventExtractor();
        var config = new DroolsGanglionConfig(
                "fsi-liquidity-gap",
                Set.of(FsiTradingEventTypes.SPREAD),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/liquidity-gap.drl"), List.of());
        ganglion = new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }

    private CloudEvent spreadEvent(String instrument, double spread, Instant time) {
        var json = String.format(
                "{\"instrument\":\"%s\",\"bid\":100.0,\"ask\":%f,\"spread\":%f}",
                instrument, 100.0 + spread, spread);
        return CloudEventBuilder.v1()
                .withId("evt-" + time.toEpochMilli())
                .withSource(URI.create("/test"))
                .withType(FsiTradingEventTypes.SPREAD)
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
    void detectsSustainedWideSpread() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(spreadEvent("AAPL", 2.5, t0), context);
        ganglion.detect(spreadEvent("AAPL", 3.0, t0.plusSeconds(60)), context);
        var result = ganglion.detect(spreadEvent("AAPL", 2.8,
                t0.plusSeconds(120)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.DETECTED);
    }

    @Test
    void noDetectionForNarrowSpreads() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(spreadEvent("AAPL", 0.3, t0), context);
        ganglion.detect(spreadEvent("AAPL", 0.4, t0.plusSeconds(60)), context);
        var result = ganglion.detect(spreadEvent("AAPL", 0.5,
                t0.plusSeconds(120)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
    }
}
