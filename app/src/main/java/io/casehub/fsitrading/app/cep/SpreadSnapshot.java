package io.casehub.fsitrading.app.cep;

public record SpreadSnapshot(String instrument, double bid, double ask, double spread,
                             long timestamp) implements MarketFact {
}
