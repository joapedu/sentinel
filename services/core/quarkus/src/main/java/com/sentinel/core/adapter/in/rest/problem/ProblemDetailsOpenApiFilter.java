package com.sentinel.core.adapter.in.rest.problem;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.media.Content;

/**
 * Documenta no OpenAPI que toda resposta de erro (4xx/5xx) usa {@code application/problem+json}
 * (RFC 9457) com o schema {@link ProblemDetails}, sem repetir a anotação em cada rota.
 *
 * <p>Registrado por {@code mp.openapi.filter} em application.properties. O schema {@code ProblemDetails}
 * entra nos componentes porque é referenciado por {@code ProjectSyncResource}.
 */
public class ProblemDetailsOpenApiFilter implements OASFilter {

    private static final String SCHEMA_REF = "#/components/schemas/ProblemDetails";

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) {
            return;
        }
        openAPI.getPaths().getPathItems().values().forEach(pathItem ->
                pathItem.getOperations().values().forEach(this::documentErrors));
    }

    private void documentErrors(Operation operation) {
        if (operation.getResponses() == null || operation.getResponses().getAPIResponses() == null) {
            return;
        }
        operation.getResponses().getAPIResponses().forEach((code, response) -> {
            if (code.startsWith("4") || code.startsWith("5")) {
                response.setContent(problemContent());
            }
        });
    }

    private static Content problemContent() {
        return OASFactory.createContent().addMediaType(
                ProblemDetails.MEDIA_TYPE,
                OASFactory.createMediaType().schema(OASFactory.createSchema().ref(SCHEMA_REF)));
    }
}
