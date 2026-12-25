package io.casehub.fsitrading.app.compliance;

import io.casehub.platform.api.confirmation.ConfirmationResult;
import io.casehub.platform.api.confirmation.OperationDescriptor;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class FsiOperationConfirmationProviderTest {

    @Test
    void confirmedResolutionReturnsConfirmed() {
        var provider = new FsiOperationConfirmationProvider(Duration.ofSeconds(5));
        var descriptor = new OperationDescriptor("Trade execution: BUY 100 AAPL (MARKET)", Map.of());

        CompletableFuture.runAsync(() -> {
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            var pending = provider.pendingConfirmations().values().iterator().next();
            pending.complete(ConfirmationResult.CONFIRMED);
        });

        var result = provider.confirm("trader-1", "tenant-1", descriptor);
        assertEquals(ConfirmationResult.CONFIRMED, result);
    }

    @Test
    void deniedResolutionReturnsDenied() {
        var provider = new FsiOperationConfirmationProvider(Duration.ofSeconds(5));
        var descriptor = new OperationDescriptor("Trade execution: SELL 500 MSFT (LIMIT)", Map.of());

        CompletableFuture.runAsync(() -> {
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            var pending = provider.pendingConfirmations().values().iterator().next();
            pending.complete(ConfirmationResult.DENIED);
        });

        var result = provider.confirm("trader-1", "tenant-1", descriptor);
        assertEquals(ConfirmationResult.DENIED, result);
    }

    @Test
    void timeoutReturnsExpired() {
        var provider = new FsiOperationConfirmationProvider(Duration.ofMillis(100));
        var descriptor = new OperationDescriptor("Trade execution: BUY 50 TSLA (MARKET)", Map.of());

        var result = provider.confirm("trader-1", "tenant-1", descriptor);
        assertEquals(ConfirmationResult.EXPIRED, result);
    }

    @Test
    void resolveByIdCompletesCorrectPending() {
        var provider = new FsiOperationConfirmationProvider(Duration.ofSeconds(5));
        var descriptor = new OperationDescriptor("Trade execution: BUY 100 AAPL (MARKET)", Map.of());

        CompletableFuture.runAsync(() -> {
            try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            var entry = provider.pendingConfirmations().entrySet().iterator().next();
            provider.resolve(entry.getKey(), ConfirmationResult.CONFIRMED);
        });

        var result = provider.confirm("trader-1", "tenant-1", descriptor);
        assertEquals(ConfirmationResult.CONFIRMED, result);
    }
}
