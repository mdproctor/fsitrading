package io.casehub.fsitrading.app.compliance;

import io.casehub.platform.api.mcp.HandWrittenEndpoint;
import io.casehub.ras.api.OutcomeLedger;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;

import java.time.Instant;
import java.util.stream.Collectors;

@HandWrittenEndpoint("Detection quality metrics — aggregation over OutcomeLedger, no domain model")
@Path("/api/compliance/detection-quality")
@Produces(MediaType.APPLICATION_JSON)
public class DetectionQualityResource {

    private final OutcomeLedger outcomeLedger;

    @Inject
    public DetectionQualityResource(OutcomeLedger outcomeLedger) {
        this.outcomeLedger = outcomeLedger;
    }

    @GET
    public DetectionQualitySummary quality(
            @QueryParam("situationId") String situationId,
            @QueryParam("since") String sinceStr,
            @QueryParam("tenancyId") String tenancyId) {
        var since = sinceStr != null ? Instant.parse(sinceStr) : Instant.EPOCH;
        var stats = outcomeLedger.statistics(situationId, tenancyId, since);
        var ganglionStats = outcomeLedger.ganglionStatistics(situationId, tenancyId, since);

        var overall = new DetectionQualitySummary.OverallQuality(
                stats.precision(), stats.noiseRate(), stats.totalOutcomes());

        var ganglions = ganglionStats.entrySet().stream()
                .collect(Collectors.toMap(
                        java.util.Map.Entry::getKey,
                        e -> new DetectionQualitySummary.GanglionQuality(
                                e.getValue().precision(),
                                e.getValue().recall(),
                                e.getValue().confirmedCount(),
                                e.getValue().noiseCount(),
                                e.getValue().missedCount())));

        return new DetectionQualitySummary(situationId, since, overall, ganglions);
    }
}
