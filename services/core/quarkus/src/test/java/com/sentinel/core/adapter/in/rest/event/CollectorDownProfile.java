package com.sentinel.core.adapter.in.rest.event;

import io.quarkus.test.junit.QuarkusTestProfile;
import java.util.Map;

/** Aponta o cliente gRPC para uma porta sem servidor: simula o serviço Go fora do ar. */
public class CollectorDownProfile implements QuarkusTestProfile {
    @Override
    public Map<String, String> getConfigOverrides() {
        // Em modo de teste o Quarkus ignora "port" do cliente e usa "test-port"
        // (ou, sem ele, a porta de teste do servidor gRPC, 9001, onde roda o coletor falso).
        return Map.of("quarkus.grpc.clients.collector.test-port", "9999");
    }
}
