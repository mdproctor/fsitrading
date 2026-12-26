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

class CorrelatedMovesDroolsTest {

    private DroolsGanglion ganglion;

    @BeforeEach
    void setUp() {
        var extractor = new MarketEventExtractor();
        var config = new DroolsGanglionConfig(
                "fsi-correlated-moves",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/correlated-moves.drl"), List.of());
        ganglion = new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }

    private CloudEvent priceTick(String instrument, String sector, double price,
                                  Instant time) {
        var json = String.format(
                "{\"instrument\":\"%s\",\"sector\":\"%s\",\"price\":%f,"
                + "\"volume\":500.0,\"averageVolume\":500.0}",
                instrument, sector, price);
        return CloudEventBuilder.v1()
                .withId("evt-" + instrument + "-" + time.toEpochMilli())
                .withSource(URI.create("/test"))
                .withType(FsiTradingEventTypes.PRICE_TICK)
                .withTime(OffsetDateTime.ofInstant(time, ZoneOffset.UTC))
                .withDataContentType("application/json")
                .withData(json.getBytes())
                .build();
    }

    private SituationContext ctx() {
        return SituationContext.initial("sit-1", "sector-tech", "tenant-1",
                Instant.parse("2026-12-26T09:00:00Z"));
    }

    @Test
    void detectsThreeInstrumentsDropping() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(priceTick("AAPL", "tech", 100.0, t0), context);
        ganglion.detect(priceTick("MSFT", "tech", 200.0, t0.plusSeconds(1)), context);
        ganglion.detect(priceTick("GOOG", "tech", 300.0, t0.plusSeconds(2)), context);
        ganglion.detect(priceTick("AAPL", "tech", 96.0, t0.plusSeconds(300)), context);
        ganglion.detect(priceTick("MSFT", "tech", 193.0, t0.plusSeconds(360)), context);
        var result = ganglion.detect(
                priceTick("GOOG", "tech", 289.0, t0.plusSeconds(420)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.DETECTED);
    }

    @Test
    void noDetectionWithOnlyTwoInstruments() {
        var context = ctx();
        var t0 = Instant.parse("2026-12-26T10:00:00Z");
        ganglion.detect(priceTick("AAPL", "tech", 100.0, t0), context);
        ganglion.detect(priceTick("MSFT", "tech", 200.0, t0.plusSeconds(1)), context);
        ganglion.detect(priceTick("AAPL", "tech", 96.0, t0.plusSeconds(300)), context);
        var result = ganglion.detect(
                priceTick("MSFT", "tech", 193.0, t0.plusSeconds(360)), context);
        assertThat(result.signal()).isEqualTo(DetectionSignal.NOISE);
    }
}
