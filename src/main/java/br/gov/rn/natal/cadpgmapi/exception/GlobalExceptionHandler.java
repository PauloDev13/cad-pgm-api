package br.gov.rn.natal.cadpgmapi.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.net.URI;
import java.time.Instant;
import java.util.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String PROBLEM_BASE_URI = "https://api.pgm.natal.rn.gov.br/errors/";
    private static final Set<String> REQUIRED_CONSTRAINT_CODES = Set.of("NotBlank", "NotNull", "NotEmpty");

    private final String maxFileSizeConfigured;

    public GlobalExceptionHandler(
            @Value("${spring.servlet.multipart.max-file-size:1536KB}") String maxFileSizeConfigured
    ) {
        this.maxFileSizeConfigured = maxFileSizeConfigured;
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ProblemDetail> handleResourceNotFound(
            ResourceNotFoundException ex, HttpServletRequest request
    ) {
        return buildProblem(HttpStatus.NOT_FOUND, "not-found", "Recurso não encontrado", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusinessException(
            BusinessException ex, HttpServletRequest request
    ) {
        HttpStatus status = ex.getStatus();
        return buildProblem(status, "business-rule-violation", "Violação de regra de negócio", ex.getMessage(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request
    ) {
        return buildProblem(
                HttpStatus.CONFLICT,
                "data-integrity-violation",
                "Violação de integridade referencial",
                "Não foi possível concluir a operação pois o registro possui vínculos ativos ou viola uma restrição de unicidade.",
                request
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidationExceptions(
            MethodArgumentNotValidException ex, HttpServletRequest request
    ) {
        // Prioriza violações de obrigatoriedade (@NotBlank/@NotNull/@NotEmpty) quando um campo falha múltiplas regras
        Map<String, FieldError> prioritizedFieldErrors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            prioritizedFieldErrors.merge(fieldError.getField(), fieldError, (existing, candidate) -> {
                boolean existingIsRequired = isRequiredConstraint(existing.getCode());
                boolean candidateIsRequired = isRequiredConstraint(candidate.getCode());
                return (!existingIsRequired && candidateIsRequired) ? candidate : existing;
            });
        }

        Map<String, String> fieldErrors = new LinkedHashMap<>();
        prioritizedFieldErrors.forEach((field, fe) -> {
            String msg = fe.getDefaultMessage();
            if (msg != null && !msg.isBlank()) {
                fieldErrors.put(field, msg.trim());
            }
        });

        List<String> summaryMessages = new ArrayList<>(fieldErrors.values().stream().distinct().toList());
        ex.getBindingResult().getGlobalErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(msg -> !msg.isEmpty())
                .filter(msg -> !summaryMessages.contains(msg))
                .forEach(summaryMessages::add);

        String detail = summaryMessages.isEmpty()
                ? "Dados de entrada inválidos."
                : String.join("; ", summaryMessages);

        ProblemDetail pd = createBaseProblem(
                HttpStatus.BAD_REQUEST, "validation-error", "Erro de validação", detail, request);
        if (!fieldErrors.isEmpty()) {
            pd.setProperty("errors", fieldErrors);
        }
        return toResponse(HttpStatus.BAD_REQUEST, pd);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex, HttpServletRequest request
    ) {
        Map<String, String> violations = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            String path = violation.getPropertyPath() != null ? violation.getPropertyPath().toString() : "parametro";
            String msg = violation.getMessage() != null ? violation.getMessage().trim() : "Valor inválido.";
            if (!msg.isEmpty()) {
                violations.putIfAbsent(path, msg);
            }
        }

        String detail = violations.isEmpty()
                ? "Erro de validação nos parâmetros informados."
                : String.join("; ", violations.values().stream().distinct().toList());

        ProblemDetail pd = createBaseProblem(
                HttpStatus.BAD_REQUEST, "constraint-violation", "Erro de validação", detail, request);
        if (!violations.isEmpty()) {
            pd.setProperty("errors", violations);
        }
        return toResponse(HttpStatus.BAD_REQUEST, pd);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> handleNotReadable(
            HttpMessageNotReadableException ex, HttpServletRequest request
    ) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "malformed-request",
                "Requisição malformada",
                "O corpo da requisição contém JSON inválido ou valores incompatíveis com os campos esperados.",
                request
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex, HttpServletRequest request
    ) {
        String paramName = ex.getName();
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "invalid-parameter",
                "Parâmetro inválido",
                "O parâmetro '" + paramName + "' recebeu um valor inválido.",
                request
        );
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ProblemDetail> handleUnauthorized(
            UnauthorizedException ex, HttpServletRequest request
    ) {
        return buildProblem(HttpStatus.UNAUTHORIZED, "unauthorized", "Falha de autenticação", ex.getMessage(), request);
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ProblemDetail> handleForbidden(
            ForbiddenException ex, HttpServletRequest request
    ) {
        return buildProblem(HttpStatus.FORBIDDEN, "forbidden", "Acesso negado", ex.getMessage(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(
            AccessDeniedException ex, HttpServletRequest request
    ) {
        String rawMsg = ex.getMessage();
        String detail = (rawMsg != null && !rawMsg.isBlank() && !"Access Denied".equalsIgnoreCase(rawMsg.trim()))
                ? rawMsg
                : "Você não tem permissão para realizar esta operação.";
        return buildProblem(HttpStatus.FORBIDDEN, "access-denied", "Acesso negado", detail, request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ProblemDetail> handleMaxSizeException(
            MaxUploadSizeExceededException ex, HttpServletRequest request
    ) {
        return buildProblem(
                HttpStatus.CONTENT_TOO_LARGE,
                "payload-too-large",
                "Tamanho de arquivo excedido",
                "O arquivo enviado excede o limite máximo permitido (" + maxFileSizeConfigured + ").",
                request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpectedException(
            Exception ex, HttpServletRequest request
    ) {
        String traceId = UUID.randomUUID().toString().substring(0, 8);
        log.error("Erro interno não tratado [traceId={}] em {} {}",
                traceId, request.getMethod(), request.getRequestURI(), ex);

        ProblemDetail pd = createBaseProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error",
                "Erro interno do servidor",
                "Ocorreu um erro inesperado ao processar a solicitação. Contate o administrador informando o código: " + traceId,
                request
        );
        pd.setProperty("traceId", traceId);
        return toResponse(HttpStatus.INTERNAL_SERVER_ERROR, pd);
    }

    private ResponseEntity<ProblemDetail> buildProblem(
            HttpStatus status, String typeSlug, String title, String detail, HttpServletRequest request
    ) {
        return toResponse(status, createBaseProblem(status, typeSlug, title, detail, request));
    }

    private ProblemDetail createBaseProblem(
            HttpStatus status, String typeSlug, String title, String detail, HttpServletRequest request
    ) {
        String safeDetail = (detail != null && !detail.isBlank()) ? detail : title;
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(status, safeDetail);
        pd.setType(URI.create(PROBLEM_BASE_URI + typeSlug));
        pd.setTitle(title);
        pd.setInstance(URI.create(request.getRequestURI()));
        pd.setProperty("timestamp", Instant.now());
        // Alias transitório de retrocompatibilidade para clientes que ainda leiam .message durante o rollout
        pd.setProperty("message", safeDetail);
        return pd;
    }

    private ResponseEntity<ProblemDetail> toResponse(HttpStatus status, ProblemDetail body) {
        return ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(body);
    }

    private boolean isRequiredConstraint(String code) {
        return code != null && REQUIRED_CONSTRAINT_CODES.contains(code);
    }
}
