package io.casehub.fsitrading.app.situation;

public final class FsiTradingEventTypes {

    public static final String SIGNAL = "io.casehub.fsitrading.situation.signal";
    public static final String CONDITION = "io.casehub.fsitrading.situation.condition";
    public static final String SECURITY = "io.casehub.fsitrading.security.alert";
    public static final String PRICE_TICK = "fsitrading.market.price-tick";
    public static final String SPREAD = "fsitrading.market.spread";
    public static final String VOLUME = "fsitrading.market.volume";


    private FsiTradingEventTypes() {}
}
