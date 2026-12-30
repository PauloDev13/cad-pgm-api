package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.exception.StandardError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Handler padronizado para respostas 403 Forbidden em JSON (StandardError).
 * Atende negações do SecurityFilter (ex.: troca de senha obrigatória) e de @PreAuthorize.
 */
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private static final String DEFAULT_MESSAGE = "Você não tem permissão para acessar este recurso.";

    private final ObjectMapper objectMapper;

    @Override
    public void handle(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull AccessDeniedException accessDeniedException
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }

        String rawMessage = accessDeniedException.getMessage();
        String message = (rawMessage != null && !rawMessage.isBlank() &&
                !"Access Denied".equalsIgnoreCase(rawMessage.trim()))
                ? rawMessage
                : DEFAULT_MESSAGE;

        StandardError body = new StandardError(
                Instant.now(),
                HttpStatus.FORBIDDEN.value(),
                "Acesso Negado",
                message,
                request.getRequestURI()
        );

        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
