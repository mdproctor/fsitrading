package io.casehub.fsitrading.app.pipeline;

import io.casehub.agency.core.AgentRef;
import io.casehub.agency.core.AgentResult;
import io.casehub.agency.orchestration.execution.ExecutionModel;
import io.casehub.agency.orchestration.pattern.Patterns;
import io.casehub.agency.summarisation.EventStreamBus;
import io.casehub.agency.summarisation.KeyedSummarisationRunner;
import io.casehub.agency.summarisation.SummarisationRunner;
import io.casehub.agency.summarisation.Summariser;
import io.casehub.agency.summarisation.WindowPolicy;
import io.casehub.fsitrading.model.OHLCV;
import io.casehub.fsitrading.model.PriceTick;
import io.casehub.fsitrading.model.RegimeAssessment;
import io.casehub.fsitrading.model.SessionNarrative;
import io.casehub.fsitrading.model.TrendSummary;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

@ApplicationScoped
public class MarketPulseConfiguration {

    private static final Logger log = Logger.getLogger(MarketPulseConfiguration.class);

    @Produces @Singleton @Named("l0Bus")
    public EventStreamBus<PriceTick> l0Bus() {
        return new EventStreamBus<>();
    }

    @Produces @Singleton @Named("l1Bus")
    public EventStreamBus<OHLCV> l1Bus() {
        return new EventStreamBus<>();
    }

    @Produces @Singleton @Named("l2Bus")
    public EventStreamBus<TrendSummary> l2Bus() {
        return new EventStreamBus<>();
    }

    @Produces @Singleton @Named("l1Runner")
    public KeyedSummarisationRunner<String, PriceTick, OHLCV> l1Runner(
            @Named("l1Bus") EventStreamBus<OHLCV> l1Bus) {
        return new KeyedSummarisationRunner<>(
                event -> event.payload().instrument(),
                batch -> {
                    if (batch.isEmpty()) return false;
                    long first = batch.get(0).timestamp();
                    long last = batch.get(batch.size() - 1).timestamp();
                    return (last - first) >= 60_000;
                },
                90_000L,
                new FsiTickCompactor(),
                Summariser.ofSync(new FsiOhlcvSummariser()),
                l1Bus,
                FsiEventLevels.BAR_1M,
                failed -> log.warnf("L1 summarisation failed for %d events", failed.size()));
    }

    @Produces @Singleton @Named("l2Runner")
    public SummarisationRunner<OHLCV, TrendSummary> l2Runner(
            @Named("l2Bus") EventStreamBus<TrendSummary> l2Bus) {
        return new SummarisationRunner<>(
                WindowPolicy.ofAge(300_000),
                Summariser.ofSync(new FsiTrendSummariser()),
                l2Bus,
                FsiEventLevels.TREND_5M,
                failed -> log.warnf("L2 summarisation failed for %d events", failed.size()));
    }

    @Produces @Singleton @Named("l3Bus")
    public EventStreamBus<RegimeAssessment> l3Bus() {
        return new EventStreamBus<>();
    }

    @Produces @Singleton @Named("l4Bus")
    public EventStreamBus<SessionNarrative> l4Bus() {
        return new EventStreamBus<>();
    }

    @Produces @Singleton
    public io.casehub.pages.push.JsonWriter pushJsonWriter(com.fasterxml.jackson.databind.ObjectMapper mapper) {
        return mapper::writeValueAsString;
    }

    @Produces @Singleton
    public FsiMarketPushService pushService(io.casehub.pages.push.EventBroadcaster broadcaster) {
        return new FsiMarketPushService((topic, event) -> broadcaster.broadcast(topic, event));
    }

    @Produces
    @Singleton
    public FsiMarketEventDetector marketEventDetector(
            jakarta.enterprise.event.Event<io.casehub.fsitrading.model.TrendReversalDetected> trendReversalEvent,
            jakarta.enterprise.event.Event<io.casehub.fsitrading.model.RegimeChanged> regimeChangedEvent) {
        return new FsiMarketEventDetector(trendReversalEvent::fire, regimeChangedEvent::fire);
    }


    @Produces @Singleton @Named("regimeSummariser")
    public FsiRegimeSummariser regimeSummariser(jakarta.enterprise.inject.Instance<dev.langchain4j.model.chat.ChatModel> chatModel) {
        return new FsiRegimeSummariser(chatModel.isResolvable() ? chatModel.get() : null);
    }

    @Produces @Singleton @Named("narrativeSummariser")
    public FsiNarrativeSummariser narrativeSummariser(jakarta.enterprise.inject.Instance<dev.langchain4j.model.chat.ChatModel> chatModel) {
        return new FsiNarrativeSummariser(chatModel.isResolvable() ? chatModel.get() : null);
    }

    @Produces @Singleton @Named("l3Runner")
    public SummarisationRunner<TrendSummary, RegimeAssessment> l3Runner(
            @Named("l3Bus") EventStreamBus<RegimeAssessment> l3Bus,
            @Named("regimeSummariser") FsiRegimeSummariser regimeSummariser) {
        return new SummarisationRunner<>(
                WindowPolicy.ofAge(3_600_000),
                regimeSummariser,
                l3Bus,
                FsiEventLevels.REGIME_1H,
                failed -> log.warnf("L3 summarisation failed for %d events", failed.size()));
    }

    @Produces @Singleton @Named("l4Runner")
    public SummarisationRunner<RegimeAssessment, SessionNarrative> l4Runner(
            @Named("l4Bus") EventStreamBus<SessionNarrative> l4Bus,
            @Named("narrativeSummariser") FsiNarrativeSummariser narrativeSummariser) {
        return new SummarisationRunner<>(
                WindowPolicy.ofAge(28_800_000),
                narrativeSummariser,
                l4Bus,
                FsiEventLevels.NARRATIVE,
                failed -> log.warnf("L4 summarisation failed for %d events", failed.size()));
    }

    public void wirePipeline(
            EventStreamBus<PriceTick> l0Bus,
            KeyedSummarisationRunner<String, PriceTick, OHLCV> l1Runner,
            EventStreamBus<OHLCV> l1Bus,
            SummarisationRunner<OHLCV, TrendSummary> l2Runner,
            EventStreamBus<TrendSummary> l2Bus,
            SummarisationRunner<TrendSummary, RegimeAssessment> l3Runner,
            EventStreamBus<RegimeAssessment> l3Bus,
            SummarisationRunner<RegimeAssessment, SessionNarrative> l4Runner) {

        l0Bus.subscribe(e -> true, l1Runner::collect);
        l1Bus.subscribe(e -> true, l2Runner::collect);
        l2Bus.subscribe(e -> true, l3Runner::collect);
        l3Bus.subscribe(e -> true, l4Runner::collect);

        log.info("Market Pulse pipeline wired: L0 -> L1 -> L2 -> L3 -> L4");
    }

    @Produces @Singleton @Named("marketPulseModel")
    public ExecutionModel<MarketPulseState> marketPulseModel() {
        AgentRef setupStep = AgentRef.external("pipeline-setup", (Object state) ->
                CompletableFuture.completedFuture(AgentResult.success(null, "pipeline wired")));

        AgentRef monitorStep = AgentRef.external("market-monitor", (Object state) -> {
            MarketPulseState pulseState = (MarketPulseState) state;
            if (pulseState.getSessionEnd() != null
                    && Instant.now().isAfter(pulseState.getSessionEnd())) {
                pulseState.setMarketClosed(true);
            }
            return CompletableFuture.completedFuture(AgentResult.success(null, "monitored"));
        });

        return Patterns.<MarketPulseState>sequence()
                .agents(
                        setupStep,
                        AgentRef.external("monitor-loop", (Object state) -> {
                            var loopModel = Patterns.<MarketPulseState>loop()
                                    .exitCondition(MarketPulseState::shouldExit)
                                    .agents(monitorStep)
                                    .task("market-pulse-monitor")
                                    .build();
                            return CompletableFuture.completedFuture(
                                    AgentResult.success(null, "monitoring lifecycle ready"));
                        }))
                .task("market-pulse-lifecycle")
                .build();
    }
}
