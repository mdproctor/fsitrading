package io.casehub.fsitrading.app.situation;

import io.casehub.platform.api.expression.LambdaExpression;
import io.casehub.ras.api.GanglionDescriptor;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MetaSituationFilterTest {

    private final FsiTradingSituationDefinitionProvider provider =
            new FsiTradingSituationDefinitionProvider();

    @SuppressWarnings("unchecked")
    private boolean evalWatcher(String ganglionId, Map<String, Object> ctx) {
        var watcher = findGanglion(ganglionId);
        var lambda  = (LambdaExpression<Map, Boolean>) watcher.rules().getFirst().when();
        return lambda.eval(ctx);
    }

    @Test
    void flashCrashWatcherFiresOnlyForFlashCrashSituation() {
        assertThat(evalWatcher("fsi-flash-crash-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.FLASH_CRASH))))
                .isTrue();

        assertThat(evalWatcher("fsi-flash-crash-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.LIQUIDITY_GAP))))
                .isFalse();
    }

    @Test
    void riskBreachWatcherFiresOnlyForActiveBreachSituation() {
        assertThat(evalWatcher("fsi-risk-breach-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.ACTIVE_BREACH))))
                .isTrue();

        assertThat(evalWatcher("fsi-risk-breach-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.FLASH_CRASH))))
                .isFalse();
    }

    @Test
    void liquidityGapWatcherFiresOnlyForLiquidityGapSituation() {
        assertThat(evalWatcher("fsi-liquidity-gap-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.LIQUIDITY_GAP))))
                .isTrue();

        assertThat(evalWatcher("fsi-liquidity-gap-watcher",
                               Map.of("extensions", Map.of("situationid",
                                                           FsiTradingSituationDefinitionProvider.FLASH_CRASH))))
                .isFalse();
    }

    @Test
    void watcherReturnsFalseWhenNoExtensions() {
        assertThat(evalWatcher("fsi-flash-crash-watcher", Map.of())).isFalse();
        assertThat(evalWatcher("fsi-flash-crash-watcher",
                               Map.of("extensions", "not-a-map"))).isFalse();
    }

    private GanglionDescriptor.ExpressionRules findGanglion(String id) {
        return provider.ganglionDescriptors().stream()
                       .filter(g -> g.ganglionId().equals(id))
                       .map(g -> (GanglionDescriptor.ExpressionRules) g)
                       .findFirst()
                       .orElseThrow(() -> new AssertionError("Ganglion not found: " + id));
    }
}
