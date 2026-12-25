package io.casehub.fsitrading.app.compliance;

import io.casehub.platform.api.mcp.HandWrittenEndpoint;
import io.casehub.ras.api.MissedDetectionRecord;
import io.casehub.ras.api.OutcomeLedger;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@HandWrittenEndpoint("Missed detection reporting — no domain model, wraps OutcomeLedger directly")
@Path("/api/compliance/missed-detections")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class MissedDetectionResource {

    private final OutcomeLedger outcomeLedger;

    @Inject
    public MissedDetectionResource(OutcomeLedger outcomeLedger) {
        this.outcomeLedger = outcomeLedger;
    }

    @POST
    public Response report(MissedDetectionRequest request,
                           @HeaderParam("X-Actor-Id") String actorId,
                           @HeaderParam("X-Tenancy-Id") String tenancyId) {
        var reportId = UUID.randomUUID();
        var record = new MissedDetectionRecord(
                request.situationId(),
                UUID.randomUUID().toString(),
                tenancyId != null ? tenancyId : "default",
                request.eventTime(),
                actorId != null ? actorId : "unknown",
                reportId,
                Instant.now(),
                request.ganglionIds() != null ? request.ganglionIds() : List.of());
        outcomeLedger.recordMissed(record);
        return Response.status(Response.Status.CREATED)
                .entity(Map.of("reportId", reportId.toString()))
                .build();
    }

    public record MissedDetectionRequest(
            String situationId,
            Instant eventTime,
            String description,
            List<String> ganglionIds) {}
}
