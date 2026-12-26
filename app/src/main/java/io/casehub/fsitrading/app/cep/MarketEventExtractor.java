package io.casehub.fsitrading.app.cep;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.fsitrading.app.situation.FsiTradingEventTypes;
import io.casehub.ras.drools.DroolsObjectExtractor;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.List;
import java.util.Set;

@ApplicationScoped
public class MarketEventExtractor implements DroolsObjectExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> HANDLED = Set.of(
            FsiTradingEventTypes.PRICE_TICK,
            FsiTradingEventTypes.SPREAD,
            FsiTradingEventTypes.VOLUME);

    @Override
    public Set<String> handledEventTypes() { return HANDLED; }

    @Override
    public List<Object> extract(CloudEvent event) {
        if (!HANDLED.contains(event.getType()) || event.getData() == null) {
            return List.of();
        }
        try {
            JsonNode node = MAPPER.readTree(event.getData().toBytes());
            long ts = event.getTime() != null
                      ? event.getTime().toInstant().toEpochMilli() : System.currentTimeMillis();
            return switch (event.getType()) {
                case FsiTradingEventTypes.PRICE_TICK -> List.of(extractPriceTick(node, ts));
                case FsiTradingEventTypes.SPREAD -> List.of(extractSpread(node, ts));
                case FsiTradingEventTypes.VOLUME -> List.of(extractVolume(node, ts));
                default -> List.of();
            };
        } catch (Exception e) {
            return List.of();
        }
    }

    private CepPriceTick extractPriceTick(JsonNode node, long ts) {
        return new CepPriceTick(
                node.path("instrument").asText(),
                node.path("sector").asText(null),
                node.path("price").asDouble(),
                node.path("volume").asDouble(),
                node.path("averageVolume").asDouble(),
                node.has("marketPhase") ? node.path("marketPhase").asText() : null,
                ts);
    }

    private SpreadSnapshot extractSpread(JsonNode node, long ts) {
        return new SpreadSnapshot(
                node.path("instrument").asText(),
                node.path("bid").asDouble(),
                node.path("ask").asDouble(),
                node.path("spread").asDouble(),
                ts);
    }

    private VolumeReading extractVolume(JsonNode node, long ts) {
        double vol = node.path("volume").asDouble();
        double avg = node.path("averageVolume").asDouble();
        return new VolumeReading(
                node.path("instrument").asText(),
                vol, avg,
                avg > 0 ? vol / avg : 0.0,
                ts);
    }
}
