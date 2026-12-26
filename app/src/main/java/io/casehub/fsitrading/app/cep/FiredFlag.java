package io.casehub.fsitrading.app.cep;

public class FiredFlag {

    private final String ganglionId;
    private final String key;

    public FiredFlag(String ganglionId, String key) {
        this.ganglionId = ganglionId;
        this.key = key;
    }

    public String getGanglionId() { return ganglionId; }

    public String getKey() { return key; }
}
