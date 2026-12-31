package br.gov.rn.natal.cadpgmapi.config.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import java.util.Objects;

/**
 * [FASE 2 - F-22] Origens permitidas do frontend Angular (CORS + allowlist de recuperação de senha).
 */
@Validated
@ConfigurationProperties(prefix = "app.frontend")
public record AppFrontendProperties(
        @NotEmpty(message = "A propriedade 'app.frontend.urls' (FRONTEND_URLS) deve definir ao menos uma origem válida.")
        List<@NotBlank String> urls
) {
    private static final Logger log = LoggerFactory.getLogger(AppFrontendProperties.class);

    public AppFrontendProperties {
        List<String> normalized = (urls == null)
                ? List.of()
                : urls.stream()
                .filter(Objects::nonNull)
                .map(AppFrontendProperties::normalizeOrigin)
                .filter(u -> !u.isBlank())
                .distinct()
                .toList();

        if (normalized.isEmpty()) {
            throw new IllegalStateException(
                    "Propriedade 'app.frontend.urls' deve definir ao menos uma origem válida.");
        }
        urls = normalized;
    }

    public String primaryUrl() {
        return urls.getFirst();
    }

    /**
     * Valida o header HTTP Origin contra a allowlist configurada, aplicando fallback seguro.
     */
    public String resolveSafeOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return primaryUrl();
        }
        String normalizedOrigin = normalizeOrigin(origin);
        return urls.stream()
                .filter(allowed -> allowed.equalsIgnoreCase(normalizedOrigin))
                .findFirst()
                .orElseGet(() -> {
                    log.warn("Header Origin rejeitado por estar fora da allowlist 'app.frontend.urls'. " +
                            "Aplicando fallback para a origem primária configurada.");
                    return primaryUrl();
                });
    }

    public static String normalizeOrigin(String rawOrigin) {
        String trimmed = rawOrigin.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
