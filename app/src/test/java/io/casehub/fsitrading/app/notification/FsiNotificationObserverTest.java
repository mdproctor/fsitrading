package io.casehub.fsitrading.app.notification;

import io.casehub.fsitrading.model.GateOpenedEvent;
import io.casehub.fsitrading.model.IncidentCreatedEvent;
import io.casehub.fsitrading.model.IncidentResolvedEvent;
import io.casehub.fsitrading.model.IncidentSeverity;
import io.casehub.fsitrading.model.MarketEventType;
import io.casehub.fsitrading.model.SlaBreachEvent;
import io.casehub.platform.api.notification.NotificationInput;
import io.casehub.platform.api.notification.NotificationSeverity;
import io.casehub.platform.api.notification.NotificationStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FsiNotificationObserverTest {

    private NotificationStore store;
    private FsiNotificationObserver observer;

    @BeforeEach
    void setUp() {
        store = mock(NotificationStore.class);
        observer = new FsiNotificationObserver(store);
    }

    @Test
    void incidentCreated_storesUrgentNotification() {
        var caseId = UUID.randomUUID();
        var now = Instant.now();
        var event = new IncidentCreatedEvent(
                caseId, IncidentSeverity.CRITICAL, MarketEventType.FLASH_CRASH,
                List.of("AAPL"), "Flash crash detected", now,
                now.plusSeconds(120), now.plusSeconds(300));

        observer.onIncidentCreated(event);

        var captor = ArgumentCaptor.forClass(NotificationInput.class);
        verify(store).store(captor.capture());
        NotificationInput input = captor.getValue();
        assertEquals("incident-created", input.category());
        assertEquals(NotificationSeverity.URGENT, input.severity());
        assertTrue(input.title().contains("FLASH_CRASH"));
        assertTrue(input.body().contains("Flash crash detected"));
    }

    @Test
    void incidentCreated_mediumSeverity_storesWarningNotification() {
        var caseId = UUID.randomUUID();
        var now = Instant.now();
        var event = new IncidentCreatedEvent(
                caseId, IncidentSeverity.MEDIUM, MarketEventType.LIQUIDITY_DROP,
                List.of("MSFT"), "Liquidity gap detected", now,
                now.plusSeconds(120), now.plusSeconds(300));

        observer.onIncidentCreated(event);

        var captor = ArgumentCaptor.forClass(NotificationInput.class);
        verify(store).store(captor.capture());
        assertEquals(NotificationSeverity.WARNING, captor.getValue().severity());
    }

    @Test
    void slaBreach_storesUrgentNotification() {
        var caseId = UUID.randomUUID();
        var taskId = UUID.randomUUID();
        var event = new SlaBreachEvent(caseId, taskId, "CLAIM_EXPIRED", 1, IncidentSeverity.CRITICAL);

        observer.onSlaBreach(event);

        var captor = ArgumentCaptor.forClass(NotificationInput.class);
        verify(store).store(captor.capture());
        NotificationInput input = captor.getValue();
        assertEquals("sla-breach", input.category());
        assertEquals(NotificationSeverity.URGENT, input.severity());
        assertTrue(input.title().contains("CLAIM_EXPIRED"));
    }

    @Test
    void gateOpened_storesInfoNotification() {
        var event = new GateOpenedEvent(
                UUID.randomUUID(), "Close 30% portfolio", "HIGH", "fsi-oncall");

        observer.onGateOpened(event);

        var captor = ArgumentCaptor.forClass(NotificationInput.class);
        verify(store).store(captor.capture());
        NotificationInput input = captor.getValue();
        assertEquals("gate-opened", input.category());
        assertEquals(NotificationSeverity.INFO, input.severity());
    }

    @Test
    void incidentResolved_storesInfoNotification() {
        var caseId = UUID.randomUUID();
        var now = Instant.now();
        var event = new IncidentResolvedEvent(caseId, IncidentSeverity.HIGH, "Resolved", now);

        observer.onIncidentResolved(event);

        var captor = ArgumentCaptor.forClass(NotificationInput.class);
        verify(store).store(captor.capture());
        NotificationInput input = captor.getValue();
        assertEquals("incident-resolved", input.category());
        assertEquals(NotificationSeverity.INFO, input.severity());
    }
}
