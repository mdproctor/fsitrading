package io.casehub.fsitrading.app.guardrail;

import io.casehub.platform.agent.guardrail.GuardrailContext;
import io.casehub.platform.agent.guardrail.GuardrailResult;
import io.casehub.platform.agent.guardrail.OutputGuardrail;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@ApplicationScoped
public class FsiOutputGuardrail implements OutputGuardrail {

    private static final Pattern QUANTITY_PATTERN = Pattern.compile(
            "(?i)(buy|sell|position\\s+size|quantity)[^.]*?(\\d[\\d,]*)\\s*(shares|units|lots)?");

    private final int maxPositionSize;
    private final double maxPriceDeviationPct;

    public FsiOutputGuardrail(
            @ConfigProperty(name = "fsi.guardrail.max-position-size", defaultValue = "1000")
            int maxPositionSize,
            @ConfigProperty(name = "fsi.guardrail.price-deviation-pct", defaultValue = "10.0")
            double maxPriceDeviationPct) {
        this.maxPositionSize = maxPositionSize;
        this.maxPriceDeviationPct = maxPriceDeviationPct;
    }

    @Override
    public GuardrailResult validate(String response, GuardrailContext originalContext) {
        if (response == null || response.isBlank()) {
            return new GuardrailResult.Pass();
        }

        Matcher matcher = QUANTITY_PATTERN.matcher(response);
        while (matcher.find()) {
            String quantityStr = matcher.group(2).replace(",", "");
            try {
                long quantity = Long.parseLong(quantityStr);
                if (quantity > maxPositionSize) {
                    return new GuardrailResult.Fail(
                            "LLM-suggested position size " + quantity +
                            " exceeds maximum " + maxPositionSize);
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return new GuardrailResult.Pass();
    }
}
