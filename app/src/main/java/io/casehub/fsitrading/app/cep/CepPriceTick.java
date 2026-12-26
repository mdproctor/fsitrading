package io.casehub.fsitrading.app.cep;

public record CepPriceTick(String instrument, String sector, double price, double volume,
                           double averageVolume, String marketPhase,
                           long timestamp) implements MarketFact {
}
