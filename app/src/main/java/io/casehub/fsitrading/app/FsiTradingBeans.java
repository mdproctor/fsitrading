package io.casehub.fsitrading.app;

import io.casehub.api.spi.routing.RoutingSignalAssembler;
import io.casehub.api.spi.routing.RoutingSignalProvider;
import io.casehub.agency.summarisation.EventStreamBus;
import io.casehub.agency.perception.narrative.DecisionNarrativePipeline;
import io.casehub.agency.perception.narrative.DecisionSignal;
import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.List;
import java.util.stream.StreamSupport;

@ApplicationScoped
public class FsiTradingBeans {

    @Inject
    Instance<RoutingSignalProvider> signalProviders;

    @Inject
    Instance<ChatModel> chatModelInstance;

    @Produces
    @Singleton
    public RoutingSignalAssembler routingSignalAssembler() {
        var providers = StreamSupport.stream(signalProviders.spliterator(), false).toList();
        return new RoutingSignalAssembler(providers);
    }

    @Produces
    @ApplicationScoped
    public EventStreamBus<DecisionSignal> decisionSignalBus() {
        return new EventStreamBus<>();
    }

    @Produces
    @ApplicationScoped
    public DecisionNarrativePipeline decisionNarrativePipeline() {
        if (chatModelInstance.isResolvable()) {
            return new DecisionNarrativePipeline(chatModelInstance.get());
        }
        return new DecisionNarrativePipeline(null);
    }

}
