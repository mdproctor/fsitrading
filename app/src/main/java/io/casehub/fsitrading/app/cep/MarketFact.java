package io.casehub.fsitrading.app.cep;

public sealed interface MarketFact permits CepPriceTick, SpreadSnapshot, VolumeReading {
    String instrument();

    long timestamp();
}
