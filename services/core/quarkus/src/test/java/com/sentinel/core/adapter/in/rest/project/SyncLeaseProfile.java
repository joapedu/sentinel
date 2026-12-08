package com.sentinel.core.adapter.in.rest.project;

import io.quarkus.test.junit.QuarkusTestProfile;
import java.util.Map;

/** Intervalo mínimo de 1 hora entre sincronizações do mesmo repositório (o padrão de teste é 0s). */
public class SyncLeaseProfile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("sentinel.sync.min-interval", "1h");
    }
}
