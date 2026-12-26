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

class FlashCrashDroolsTest {

    private DroolsGanglion ganglion;

    @BeforeEach
    void setUp() {
        var extractor = new MarketEventExtractor();
        var config = new DroolsGanglionConfig(
                "fsi-flash-crash",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/flash-crash.drl"), List.of());
        ganglion = new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }

    private CloudEvent priceTick(String instrument, double price, double volume,
                                  double avgVolume, Instant time) {
        var json = String.format(
                "{\"instrument\":\"%s\",\"sector\":\"tech\",\"price\":%f,"
                + "\"volume\":%f,\"averageVolume\":%f}",
                instrument, price, volume, avgVolume);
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
    void detectsFlashCrash_priceDropAndVolumeSpikeWithinWindow() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(priceTick("AAPL", 100.0, 500, 500, t0), context);
        ganglion.detect(priceTick("AAPL", 100.0, 500, 500, t0.plusSeconds(60)), context);
        var result = ganglion.detect(priceTick("AAPL", 93.0, 2000, 500,
                t0.plusSeconds(120)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.DETECTED);
        assertThat(result.confidence()).isGreaterThanOrEqualTo(0.9);
    }

    @Test
    void noDetectionWithinNormalPriceRange() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(priceTick("AAPL", 100.0, 500, 500, t0), context);
        var result = ganglion.detect(priceTick("AAPL", 98.0, 500, 500,
                t0.plusSeconds(60)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
    }

    @Test
    void noDetectionWithDropButNoVolumeSurge() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(priceTick("AAPL", 100.0, 500, 500, t0), context);
        var result = ganglion.detect(priceTick("AAPL", 93.0, 500, 500,
                t0.plusSeconds(60)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
    }
}
