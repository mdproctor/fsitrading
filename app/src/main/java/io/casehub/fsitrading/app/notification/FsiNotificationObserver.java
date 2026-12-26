package io.casehub.fsitrading.app.notification;

import io.casehub.fsitrading.model.GateOpenedEvent;
import io.casehub.fsitrading.model.IncidentCreatedEvent;
import io.casehub.fsitrading.model.IncidentResolvedEvent;
import io.casehub.fsitrading.model.IncidentSeverity;
import io.casehub.fsitrading.model.SlaBreachEvent;
import io.casehub.platform.api.notification.NotificationInput;
import io.casehub.platform.api.notification.NotificationSeverity;
import io.casehub.platform.api.notification.NotificationSource;
import io.casehub.platform.api.notification.NotificationStore;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.UUID;

@ApplicationScoped
public class FsiNotificationObserver {

    private static final Logger log = Logger.getLogger(FsiNotificationObserver.class);

    private final NotificationStore store;

    @Inject
    public FsiNotificationObserver(NotificationStore store) {
        this.store = store;
    }

    void onIncidentCreated(@Observes IncidentCreatedEvent event) {
        var input = new NotificationInput(
                "system", event.caseId().toString(),
                event.severity() + " " + event.eventType() + " incident detected",
                event.description(),
                "incident-created",
                mapSeverity(event.severity()),
                "/ops-centre/incidents/" + event.caseId(),
                source(event.caseId(), "incident"), null);
        store.store(input);
        log.infof("Notification stored: incident-created caseId=%s severity=%s",
                event.caseId(), input.severity());
    }

    void onSlaBreach(@Observes SlaBreachEvent event) {
        var input = new NotificationInput(
                "system", event.caseId().toString(),
                "SLA breach: " + event.breachType() + " (tier " + event.tier() + ")",
                "Case " + event.caseId() + " task " + event.taskId() + " breached " + event.breachType(),
                "sla-breach",
                NotificationSeverity.URGENT,
                "/ops-centre/incidents/" + event.caseId(),
                source(event.caseId(), "sla"), null);
        store.store(input);
        log.infof("Notification stored: sla-breach caseId=%s type=%s tier=%d",
                event.caseId(), event.breachType(), event.tier());
    }

    void onGateOpened(@Observes GateOpenedEvent event) {
        var input = new NotificationInput(
                "system", event.caseId().toString(),
                "Approval gate opened",
                event.actionDescription(),
                "gate-opened",
                NotificationSeverity.INFO,
                "/ops-centre/incidents/" + event.caseId(),
                source(event.caseId(), "gate"), null);
        store.store(input);
        log.infof("Notification stored: gate-opened caseId=%s", event.caseId());
    }

    void onIncidentResolved(@Observes IncidentResolvedEvent event) {
        var input = new NotificationInput(
                "system", event.caseId().toString(),
                "Incident resolved",
                "Case " + event.caseId() + " resolved at " + event.resolvedAt(),
                "incident-resolved",
                NotificationSeverity.INFO,
                "/ops-centre/incidents/" + event.caseId(),
                source(event.caseId(), "incident"), null);
        store.store(input);
        log.infof("Notification stored: incident-resolved caseId=%s", event.caseId());
    }

    private static NotificationSeverity mapSeverity(IncidentSeverity severity) {
        return switch (severity) {
            case CRITICAL, HIGH -> NotificationSeverity.URGENT;
            case MEDIUM -> NotificationSeverity.WARNING;
        };
    }

    private static NotificationSource source(UUID caseId, String entityType) {
        return new NotificationSource(
                UUID.randomUUID().toString(), entityType, caseId.toString(), "fsitrading");
    }
}
