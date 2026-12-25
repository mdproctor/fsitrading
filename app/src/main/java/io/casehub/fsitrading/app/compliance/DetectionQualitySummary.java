package io.casehub.fsitrading.app.compliance;

import java.time.Instant;
import java.util.Map;

public record DetectionQualitySummary(
        String situationId,
        Instant since,
        OverallQuality overall,
        Map<String, GanglionQuality> ganglions) {

    public record OverallQuality(double precision, double noiseRate, long totalOutcomes) {}

    public record GanglionQuality(double precision, double recall,
                                   long confirmed, long noise, long missed) {}
}
