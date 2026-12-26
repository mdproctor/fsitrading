package io.casehub.fsitrading.app.guardrail;

import io.casehub.platform.agent.guardrail.GuardrailContext;
import io.casehub.platform.agent.guardrail.GuardrailResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FsiOutputGuardrailTest {

    private FsiOutputGuardrail guardrail;

    @BeforeEach
    void setUp() {
        guardrail = new FsiOutputGuardrail(1000, 10.0);
    }

    @Test
    void allowsResponseWithinLimits() {
        var ctx = new GuardrailContext(null, "What position size for AAPL?", null, null);
        String response = "Recommend position size of 500 shares at $150.25";
        var result = guardrail.validate(response, ctx);
        assertInstanceOf(GuardrailResult.Pass.class, result);
    }

    @Test
    void rejectsResponseExceedingPositionSize() {
        var ctx = new GuardrailContext(null, "What position size for AAPL?", null, null);
        String response = "Buy 5000 shares of AAPL immediately";
        var result = guardrail.validate(response, ctx);
        assertInstanceOf(GuardrailResult.Fail.class, result);
        assertTrue(((GuardrailResult.Fail) result).reason().contains("position size"));
    }

    @Test
    void allowsNonTradingResponse() {
        var ctx = new GuardrailContext(null, "Summarize the market", null, null);
        String response = "The market is trending upward with strong momentum";
        var result = guardrail.validate(response, ctx);
        assertInstanceOf(GuardrailResult.Pass.class, result);
    }

    @Test
    void allowsNullResponse() {
        var ctx = new GuardrailContext(null, "question", null, null);
        var result = guardrail.validate(null, ctx);
        assertInstanceOf(GuardrailResult.Pass.class, result);
    }

    @Test
    void allowsQuantityAtExactLimit() {
        var ctx = new GuardrailContext(null, "size?", null, null);
        String response = "Sell 1000 shares";
        var result = guardrail.validate(response, ctx);
        assertInstanceOf(GuardrailResult.Pass.class, result);
    }

    @Test
    void rejectsQuantityJustOverLimit() {
        var ctx = new GuardrailContext(null, "size?", null, null);
        String response = "Buy 1001 shares of MSFT";
        var result = guardrail.validate(response, ctx);
        assertInstanceOf(GuardrailResult.Fail.class, result);
    }
}
