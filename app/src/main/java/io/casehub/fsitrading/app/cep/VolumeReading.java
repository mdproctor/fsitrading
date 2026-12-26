package io.casehub.fsitrading.app.cep;

import java.time.Instant;

public record VolumeReading(String instrument, double volume, double averageVolume,
                             double ratio, Instant timestamp) implements MarketFact {
}
