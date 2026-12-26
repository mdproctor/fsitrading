package io.casehub.fsitrading.app.cep;

import io.casehub.fsitrading.app.situation.FsiTradingEventTypes;
import io.casehub.ras.api.Ganglion;
import io.casehub.ras.drools.*;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Named;

import java.util.List;
import java.util.Set;

@ApplicationScoped
public class FsiDroolsGanglionProducer {

    @Inject
    MarketEventExtractor extractor;

    @Produces
    @ApplicationScoped
    @Named("fsi-flash-crash")
    Ganglion flashCrashGanglion() {
        return createGanglion("fsi-flash-crash",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                "rules/flash-crash.drl");
    }

    @Produces
    @ApplicationScoped
    @Named("fsi-liquidity-gap")
    Ganglion liquidityGapGanglion() {
        return createGanglion("fsi-liquidity-gap",
                Set.of(FsiTradingEventTypes.SPREAD),
                "rules/liquidity-gap.drl");
    }

    @Produces
    @ApplicationScoped
    @Named("fsi-sustained-selling")
    Ganglion sustainedSellingGanglion() {
        return createGanglion("fsi-sustained-selling",
                Set.of(FsiTradingEventTypes.VOLUME),
                "rules/sustained-selling.drl");
    }

    @Produces
    @ApplicationScoped
    @Named("fsi-correlated-moves")
    Ganglion correlatedMovesGanglion() {
        return createGanglion("fsi-correlated-moves",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                "rules/correlated-moves.drl");
    }

    @Produces
    @ApplicationScoped
    @Named("fsi-overnight-gap")
    Ganglion overnightGapGanglion() {
        return createGanglion("fsi-overnight-gap",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                "rules/overnight-gap.drl");
    }

    private DroolsGanglion createGanglion(String id, Set<String> eventTypes, String drl) {
        var config = new DroolsGanglionConfig(id, eventTypes,
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of(drl), List.of());
        return new DroolsGanglion(config, new InMemoryDroolsSessionStore(),
                List.of(extractor));
    }
}
