package io.casehub.fsitrading.app.cep;

import java.time.Instant;

public sealed interface MarketFact permits CepPriceTick, SpreadSnapshot, VolumeReading {
    String instrument();
    Instant timestamp();
}
