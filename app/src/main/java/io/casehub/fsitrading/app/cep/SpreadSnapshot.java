package io.casehub.fsitrading.app.cep;

import java.time.Instant;

public record SpreadSnapshot(String instrument, double bid, double ask, double spread,
                             long timestamp) implements MarketFact {
}
