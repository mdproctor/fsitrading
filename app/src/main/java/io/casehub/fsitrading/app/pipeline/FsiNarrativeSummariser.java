package io.casehub.fsitrading.app.pipeline;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import io.casehub.agency.summarisation.LevelEvent;
import io.casehub.agency.summarisation.Summariser;
import io.casehub.fsitrading.model.RegimeAssessment;
import io.casehub.fsitrading.model.SessionNarrative;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;

public class FsiNarrativeSummariser implements Summariser<RegimeAssessment, SessionNarrative> {

    private static final Logger log = Logger.getLogger(FsiNarrativeSummariser.class);

    private final ChatModel chatModel;

    public FsiNarrativeSummariser(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    @Override
    public CompletionStage<List<SessionNarrative>> summarise(List<LevelEvent<RegimeAssessment>> batch) {
        if (batch.isEmpty()) {
            return CompletableFuture.completedFuture(List.of());
        }
        if (chatModel == null) {
            return CompletableFuture.completedFuture(List.of());
        }

        var assessments = batch.stream().map(LevelEvent::payload).toList();
        var instruments = assessments.stream()
                .map(RegimeAssessment::instrument)
                .distinct()
                .toList();

        String input = renderAssessmentsAsText(assessments);

        try {
            var request = ChatRequest.builder()
                    .messages(UserMessage.from(input))
                    .build();
            var narrative = chatModel.chat(request).aiMessage().text();
            return CompletableFuture.completedFuture(List.of(
                    new SessionNarrative(instruments, narrative, Instant.now())));
        } catch (Exception ex) {
            log.warnf(ex, "LLM narrative summarisation failed for %d instruments",
                    instruments.size());
            return CompletableFuture.completedFuture(List.of());
        }
    }

    private String renderAssessmentsAsText(List<RegimeAssessment> assessments) {
        return assessments.stream()
                .map(a -> String.format("%s: %s (confidence: %.2f) - %s",
                        a.instrument(), a.regime(), a.confidence(), a.rationale()))
                .collect(Collectors.joining("\n"));
    }
}
