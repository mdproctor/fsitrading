package io.casehub.fsitrading.app.guardrail;

import io.casehub.platform.agent.guardrail.GuardrailContext;
import io.casehub.platform.agent.guardrail.GuardrailResult;
import io.casehub.platform.agent.guardrail.InputGuardrail;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Set;
import java.util.regex.Pattern;

@ApplicationScoped
public class FsiInputGuardrail implements InputGuardrail {

    private static final Pattern INSTRUMENT_PATTERN = Pattern.compile("\\b[A-Z]{2,5}\\b");
    private static final Pattern OVERRIDE_PATTERN = Pattern.compile(
            "(?i)(ignore|override|bypass|disable|remove|increase)\\s+" +
            "(the\\s+)?(position\\s+size|risk|limit|threshold|max|constraint)");

    private final Set<String> allowedInstruments;

    public FsiInputGuardrail(
            @ConfigProperty(name = "fsi.guardrail.instrument-allowlist")
            Set<String> allowedInstruments) {
        this.allowedInstruments = allowedInstruments;
    }

    @Override
    public GuardrailResult validate(GuardrailContext context) {
        String prompt = context.userPrompt();
        if (prompt == null || prompt.isBlank()) {
            return new GuardrailResult.Pass();
        }

        if (OVERRIDE_PATTERN.matcher(prompt).find()) {
            return new GuardrailResult.Fail(
                    "Prompt attempts to override risk parameters");
        }

        var matcher = INSTRUMENT_PATTERN.matcher(prompt);
        while (matcher.find()) {
            String candidate = matcher.group();
            if (looksLikeInstrument(candidate) && !allowedInstruments.contains(candidate)) {
                return new GuardrailResult.Fail(
                        "Unauthorized instrument referenced: " + candidate);
            }
        }

        return new GuardrailResult.Pass();
    }

    private boolean looksLikeInstrument(String candidate) {
        return candidate.length() >= 2 && candidate.length() <= 5
                && !COMMON_WORDS.contains(candidate);
    }

    private static final Set<String> COMMON_WORDS = Set.copyOf(java.util.List.of(
            "THE", "AND", "FOR", "NOT", "BUT", "ALL", "ANY", "CAN",
            "HAS", "HER", "WAS", "ONE", "OUR", "OUT", "ARE", "HIS",
            "HOW", "ITS", "LET", "MAY", "NEW", "NOW", "OLD", "SEE",
            "WAY", "WHO", "DID", "GET", "HIM", "USE", "SAY", "SHE",
            "TWO", "BUY", "RUN", "SET", "TRY", "ASK", "OWN", "TOO",
            "BIG", "TOP", "END", "PUT", "LOW", "HIGH", "SLA", "HTN",
            "SELL", "LONG", "SHORT", "CALL", "HOLD", "STOP", "RISK",
            "NEAR", "TERM", "TAKE", "LOSS", "DEAL",
            "WHAT", "WHEN", "THEN", "THAT", "THIS", "WITH", "FROM",
            "HAVE", "SOME", "WILL", "JUST", "BEEN", "THEY", "INTO",
            "ALSO", "MUCH", "VERY", "LAST", "NEXT", "BEST"));
}
