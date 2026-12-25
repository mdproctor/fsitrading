package io.casehub.fsitrading.app.compliance;

import io.casehub.platform.api.confirmation.ConfirmationResult;
import io.casehub.platform.api.mcp.HandWrittenEndpoint;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@HandWrittenEndpoint("Confirmation callback — synchronous blocking requires custom lifecycle")
@Path("/api/compliance/confirmations")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ConfirmationResource {

    @Inject
    FsiOperationConfirmationProvider confirmationProvider;

    @GET
    @Path("/pending")
    public List<Map<String, String>> pending() {
        return confirmationProvider.pendingConfirmations().keySet().stream()
                .map(id -> Map.of("confirmationId", id.toString()))
                .toList();
    }

    @POST
    @Path("/{id}/approve")
    public Response approve(@PathParam("id") UUID confirmationId) {
        confirmationProvider.resolve(confirmationId, ConfirmationResult.CONFIRMED);
        return Response.ok().build();
    }

    @POST
    @Path("/{id}/deny")
    public Response deny(@PathParam("id") UUID confirmationId) {
        confirmationProvider.resolve(confirmationId, ConfirmationResult.DENIED);
        return Response.ok().build();
    }
}
