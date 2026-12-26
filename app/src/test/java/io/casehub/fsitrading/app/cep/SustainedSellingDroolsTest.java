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

class SustainedSellingDroolsTest {

    private DroolsGanglion ganglion;

    @BeforeEach
    void setUp() {
        var extractor = new MarketEventExtractor();
        var config = new DroolsGanglionConfig(
                "fsi-sustained-selling",
                Set.of(FsiTradingEventTypes.VOLUME),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/sustained-selling.drl"), List.of());
        ganglion = new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }

    private CloudEvent volumeEvent(String instrument, double volume,
                                    double avgVolume, Instant time) {
        var json = String.format(
                "{\"instrument\":\"%s\",\"volume\":%f,\"averageVolume\":%f}",
                instrument, volume, avgVolume);
        return CloudEventBuilder.v1()
                .withId("evt-" + time.toEpochMilli())
                .withSource(URI.create("/test"))
                .withType(FsiTradingEventTypes.VOLUME)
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
    void detectsSustainedHighVolume() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        for (int i = 0; i < 4; i++) {
            ganglion.detect(
                    volumeEvent("AAPL", 1500, 500, t0.plusSeconds(i * 120L)),
                    context);
        }
        var result = ganglion.detect(
                volumeEvent("AAPL", 1500, 500, t0.plusSeconds(480L)),
                context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.DETECTED);
    }

    @Test
    void noDetectionWithNormalVolume() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        for (int i = 0; i < 5; i++) {
            var result = ganglion.detect(
                    volumeEvent("AAPL", 750, 500, t0.plusSeconds(i * 120L)),
                    context);
            assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
        }
    }
}
