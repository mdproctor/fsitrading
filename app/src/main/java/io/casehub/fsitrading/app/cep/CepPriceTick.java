package io.casehub.fsitrading.app.cep;

import java.time.Instant;

public record CepPriceTick(String instrument, String sector, double price, double volume,
                            double averageVolume, String marketPhase,
                            Instant timestamp) implements MarketFact {
}
