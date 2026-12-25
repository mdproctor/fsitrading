package io.casehub.fsitrading.app.compliance;

import io.casehub.platform.api.confirmation.ConfirmationResult;
import io.casehub.platform.api.confirmation.OperationConfirmationProvider;
import io.casehub.platform.api.confirmation.OperationDescriptor;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@ApplicationScoped
public class FsiOperationConfirmationProvider implements OperationConfirmationProvider {

    private static final Logger LOG = Logger.getLogger(FsiOperationConfirmationProvider.class);

    private final Duration timeout;
    private final ConcurrentHashMap<UUID, CompletableFuture<ConfirmationResult>> pending =
            new ConcurrentHashMap<>();

    public FsiOperationConfirmationProvider() {
        this(Duration.ofMinutes(5));
    }

    FsiOperationConfirmationProvider(Duration timeout) {
        this.timeout = timeout;
    }

    @Override
    public ConfirmationResult confirm(String actorId, String tenancyId, OperationDescriptor operation) {
        UUID confirmationId = UUID.randomUUID();
        var future = new CompletableFuture<ConfirmationResult>();
        pending.put(confirmationId, future);

        LOG.infof("Confirmation required [%s]: %s (actor=%s, tenant=%s)",
                confirmationId, operation.summary(), actorId, tenancyId);

        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            LOG.warnf("Confirmation expired [%s]: %s", confirmationId, operation.summary());
            return ConfirmationResult.EXPIRED;
        } catch (Exception e) {
            LOG.errorf(e, "Confirmation failed [%s]: %s", confirmationId, operation.summary());
            return ConfirmationResult.DENIED;
        } finally {
            pending.remove(confirmationId);
        }
    }

    public void resolve(UUID confirmationId, ConfirmationResult result) {
        var future = pending.get(confirmationId);
        if (future != null) {
            future.complete(result);
        } else {
            LOG.warnf("No pending confirmation for id %s", confirmationId);
        }
    }

    Map<UUID, CompletableFuture<ConfirmationResult>> pendingConfirmations() {
        return pending;
    }
}
