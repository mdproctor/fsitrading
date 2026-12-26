package io.casehub.fsitrading.app.cep;

import io.casehub.fsitrading.app.situation.FsiTradingEventTypes;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class MarketEventExtractorTest {

    private final MarketEventExtractor extractor = new MarketEventExtractor();

    private CloudEvent event(String type, String json) {
        return CloudEventBuilder.v1()
                .withId("test-1")
                .withSource(URI.create("/test"))
                .withType(type)
                .withTime(OffsetDateTime.ofInstant(
                        Instant.parse("2026-12-26T10:00:00Z"), ZoneOffset.UTC))
                .withDataContentType("application/json")
                .withData(json.getBytes())
                .build();
    }

    @Test
    void extractsPriceTickFromCloudEvent() {
        var ce = event(FsiTradingEventTypes.PRICE_TICK,
                """
                {"instrument":"AAPL","sector":"tech","price":150.0,
                 "volume":1000.0,"averageVolume":500.0,"marketPhase":"OPEN"}
                """);
        var facts = extractor.extract(ce);
        assertThat(facts).hasSize(1);
        var tick = (CepPriceTick) facts.getFirst();
        assertThat(tick.instrument()).isEqualTo("AAPL");
        assertThat(tick.sector()).isEqualTo("tech");
        assertThat(tick.price()).isEqualTo(150.0);
        assertThat(tick.volume()).isEqualTo(1000.0);
        assertThat(tick.averageVolume()).isEqualTo(500.0);
        assertThat(tick.marketPhase()).isEqualTo("OPEN");
        assertThat(tick.timestamp()).isGreaterThan(0);
    }

    @Test
    void extractsSpreadSnapshotFromCloudEvent() {
        var ce = event(FsiTradingEventTypes.SPREAD,
                """
                {"instrument":"AAPL","bid":149.0,"ask":151.0,"spread":2.0}
                """);
        var facts = extractor.extract(ce);
        assertThat(facts).hasSize(1);
        var snap = (SpreadSnapshot) facts.getFirst();
        assertThat(snap.instrument()).isEqualTo("AAPL");
        assertThat(snap.bid()).isEqualTo(149.0);
        assertThat(snap.ask()).isEqualTo(151.0);
        assertThat(snap.spread()).isEqualTo(2.0);
    }

    @Test
    void extractsVolumeReadingFromCloudEvent() {
        var ce = event(FsiTradingEventTypes.VOLUME,
                """
                {"instrument":"AAPL","volume":2000.0,"averageVolume":500.0}
                """);
        var facts = extractor.extract(ce);
        assertThat(facts).hasSize(1);
        var vol = (VolumeReading) facts.getFirst();
        assertThat(vol.instrument()).isEqualTo("AAPL");
        assertThat(vol.volume()).isEqualTo(2000.0);
        assertThat(vol.averageVolume()).isEqualTo(500.0);
        assertThat(vol.ratio()).isEqualTo(4.0);
    }

    @Test
    void unknownEventTypeReturnsEmptyList() {
        var ce = event("unknown.type", "{}");
        assertThat(extractor.extract(ce)).isEmpty();
    }

    @Test
    void handledEventTypesReturnsAllThreeTypes() {
        assertThat(extractor.handledEventTypes()).containsExactlyInAnyOrder(
                FsiTradingEventTypes.PRICE_TICK,
                FsiTradingEventTypes.SPREAD,
                FsiTradingEventTypes.VOLUME);
    }

    @Test
    void missingMarketPhaseDefaultsToNull() {
        var ce = event(FsiTradingEventTypes.PRICE_TICK,
                """
                {"instrument":"AAPL","sector":"tech","price":150.0,
                 "volume":1000.0,"averageVolume":500.0}
                """);
        var tick = (CepPriceTick) extractor.extract(ce).getFirst();
        assertThat(tick.marketPhase()).isNull();
    }
}
