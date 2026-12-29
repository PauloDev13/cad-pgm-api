package br.gov.rn.natal.cadpgmapi.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Instant;
import java.util.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Set<String> REQUIRED_CONSTRAINT_CODES = Set.of("NotBlank", "NotNull", "NotEmpty");

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<StandardError> handleResourceNotFound(
            ResourceNotFoundException ex, HttpServletRequest request
    ) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.NOT_FOUND.value(),
                "Não encontrado",
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<StandardError> handleBusinessException(
            BusinessException ex, HttpServletRequest request
    ) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                "Violação da regras de negócio",
                ex.getMessage(),
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<StandardError> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request
    ) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.CONFLICT.value(),
                "Violação de integridade referencial",
                "Não foi possível concluir a operação pois o registro possui vínculos ativos ou viola " +
                        "uma restrição de unicidade.",
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<StandardError> handleValidationExceptions(
            MethodArgumentNotValidException ex, HttpServletRequest request
    ) {
        // Agrupa por campo preservando ordem; se um mesmo campo violar obrigatoriedade (@NotBlank/@NotNull/@NotEmpty)
        // e formato/tamanho (@Size/@Pattern/@Email) ao mesmo tempo, prioriza a mensagem de obrigatoriedade.
        Map<String, FieldError> prioritizedFieldErrors = new LinkedHashMap<>();

        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            prioritizedFieldErrors.merge(fieldError.getField(), fieldError, (existing, candidate) -> {
                boolean existingIsRequired = isRequiredConstraint(existing.getCode());
                boolean candidateIsRequired = isRequiredConstraint(candidate.getCode());
                return (!existingIsRequired && candidateIsRequired) ? candidate : existing;
            });
        }

        List<String> messages = new ArrayList<>();
        prioritizedFieldErrors.values().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(msg -> !msg.isEmpty())
                .distinct()
                .forEach(messages::add);

        ex.getBindingResult().getGlobalErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(msg -> !msg.isEmpty())
                .filter(msg -> !messages.contains(msg))
                .forEach(messages::add);

        if (messages.isEmpty()) {
            messages.add("Erro de validação nos dados informados.");
        }

        String summaryMessage = String.join("; ", messages);
        List<String> multipleErrors = messages.size() > 1 ? List.copyOf(messages) : null;

        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Erro de validação",
                summaryMessage,
                request.getRequestURI(),
                multipleErrors
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<StandardError> handleUnauthorized(
            UnauthorizedException ex, HttpServletRequest request
    ) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.UNAUTHORIZED.value(),
                "Falha de Autenticação", // Título padronizado para o erro 401
                ex.getMessage(), // Aqui entra a sua mensagem
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<StandardError> handleForbidden(
            ForbiddenException ex, HttpServletRequest request
    ) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.FORBIDDEN.value(),
                "Acesso Negado", // Título padronizado para o erro 403
                ex.getMessage(), // Aqui entra a mensagem: "Usuário inativo..."
                request.getRequestURI()
        );
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Object> handleMaxSizeException(
            MaxUploadSizeExceededException ex, HttpServletRequest request) {
        StandardError error = new StandardError(
                Instant.now(),
                HttpStatus.CONTENT_TOO_LARGE.value(), // 413
                "Tamanho de Arquivo Excedido", // Título coerente com o erro
                "O arquivo enviado excede o limite máximo permitido de 1.5 MB.", // Mensagem amigável para o usuário
                request.getRequestURI()
        );
        // Aqui você retorna o JSON no padrão de erro da sua API
        return ResponseEntity
                .status(HttpStatus.CONTENT_TOO_LARGE) // Código HTTP 413
                .body(error);
    }

    @ExceptionHandler(jakarta.validation.ConstraintViolationException.class)
    public ResponseEntity<StandardError> handleConstraintViolation(
            jakarta.validation.ConstraintViolationException e,
            HttpServletRequest request) {

        List<String> messages = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(msg -> !msg.isEmpty())
                .distinct()
                .toList();

        String summaryMessage = messages.isEmpty()
                ? "Erro de validação nos parâmetros informados."
                : String.join("; ", messages);
        List<String> multipleErrors = messages.size() > 1 ? messages : null;

        StandardError err = new StandardError(
                Instant.now(),
                HttpStatus.BAD_REQUEST.value(),
                "Erro de Validação",
                summaryMessage,
                request.getRequestURI(),
                multipleErrors
        );

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(err);
    }

    private boolean isRequiredConstraint(String code) {
        return code != null && REQUIRED_CONSTRAINT_CODES.contains(code);
    }
}
