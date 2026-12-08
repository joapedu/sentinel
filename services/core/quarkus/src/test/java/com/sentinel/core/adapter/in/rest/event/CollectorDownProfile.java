package com.sentinel.core.adapter.in.rest.event;

import io.quarkus.test.junit.QuarkusTestProfile;
import java.util.Map;

/** Aponta o cliente gRPC para uma porta sem servidor: simula o serviço Go fora do ar. */
public class CollectorDownProfile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
        return Map.of("quarkus.grpc.clients.collector.port", "9999");
    }
}
