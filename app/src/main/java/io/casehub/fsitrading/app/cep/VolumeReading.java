package io.casehub.fsitrading.app.cep;

public record VolumeReading(String instrument, double volume, double averageVolume,
                            double ratio, long timestamp) implements MarketFact {
}
