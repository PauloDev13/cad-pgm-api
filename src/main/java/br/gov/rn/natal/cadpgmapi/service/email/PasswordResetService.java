package br.gov.rn.natal.cadpgmapi.service.email;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.TokenService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
//@RequiredArgsConstructor
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final UsuarioRepository usuarioRepository;
    private final EmailService emailService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final List<String> allowedFrontendOrigins;
    private final String primaryFrontendUrl;

    // construtor
    public PasswordResetService(
            UsuarioRepository usuarioRepository,
            EmailService emailService,
            TokenService tokenService,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.frontend.urls}") List<String> configuredFrontendUrls
    ) {
        this.usuarioRepository = usuarioRepository;
        this.emailService = emailService;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.allowedFrontendOrigins = configuredFrontendUrls == null
                ? List.of()
                : configuredFrontendUrls.stream()
                .filter(Objects::nonNull)
                .map(PasswordResetService::normalizeOrigin)
                .filter(url -> !url.isBlank())
                .toList();

        if (this.allowedFrontendOrigins.isEmpty()) {
            throw new IllegalStateException(
                    "Propriedade 'app.frontend.urls' deve definir ao menos uma origem válida.");
        }
        this.primaryFrontendUrl = this.allowedFrontendOrigins.getFirst();
    }

    @Auditable(action = AuditAction.PASSWORD_RECOVERY, entity = "Segurança")
    public void requestEmailRecovery(String email, String origin) {
        Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());

        if (!userOpt.isEmpty()) {
            // Alimenta os detalhes da auditoria antes do envio
            AuditContextHolder.setEntityName("Segurança");
            AuditContextHolder.setFriendlyId("N/A");
            AuditContextHolder.setLogDetalhes("Solicitação de recuperação de senha ignorada: e-mail não localizado " +
                    "na base.");
            return;

        }

        Usuario user = userOpt.get();

        // Alimenta os detalhes da auditoria antes do envio
        AuditContextHolder.setEntityName("Usuário");
        AuditContextHolder.setFriendlyId(user.getUsername());
        AuditContextHolder.setLogDetalhes("Link para recuperação de senha enviado para o e-mail: " + user.getEmail());

        // Delega a geração para o TokenService (Stateless)
        String token = tokenService.generatePasswordRecoveryToken(user);

        // Monta a URL utilizando a origem recebida do Controller
        String frontendUrl = buildRecoveryUrl(token, origin);
        emailService.sendEmailRecovery(user.getEmail(), frontendUrl);
    }

    // constrói a URL de recuperação de senhas
    private String buildRecoveryUrl(String token, String origin) {
        String safeOrigin = resolveSafeOrigin(origin);
        return safeOrigin + "/auth/redefinir-senha?token=" + token;
    }

    @Transactional
    @Auditable(action = AuditAction.PASSWORD_RESET, entity = "Segurança")
    public void resetPassword(String token, String newPassword) {
        // 1. Reutiliza a lógica de validação
        Usuario user = validateToken(token);

        AuditContextHolder.setEntityName("Usuário");
        AuditContextHolder.setFriendlyId(user.getUsername());
        AuditContextHolder.setLogDetalhes("Senha redefinida com sucesso através de link de recuperação.");

        // 2. Atualiza a senha corretamente
        user.setPassword(passwordEncoder.encode(newPassword.trim()));
        usuarioRepository.save(user);

        // Invalida cache de Chamado após commit reset de senha
        eventPublisher.publishEvent(new EntityChangeEvent(user));
    }

    // Verifica se o token é válido - se não está expirado ou já foi usado para redefinir a senha
    public Usuario validateToken(String token) {
        // Valida a assinatura e a expiração do JWT
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);

        String email = jwt.getSubject();
        String oldHash = jwt.getClaim("hash").asString();

        // Busca o usuário pelo e-mail contido no token
        Usuario user = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

        // VALIDAÇÃO DE REUSO
        if (!user.getPassword().equals(oldHash)) {
            throw new BusinessException("Este link de recuperação já foi utilizado ou é inválido.");
        }

        return user; // Retorna o usuário validado
    }

    /**
     * Métodos privados
     * @param origin
     * @return
     */

    private String resolveSafeOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return primaryFrontendUrl;
        }

        String normalizedOrigin = normalizeOrigin(origin);

        return allowedFrontendOrigins.stream()
                .filter(allowed -> allowed.equalsIgnoreCase(normalizedOrigin))
                .findFirst()
                .orElseGet(() -> {
                    log.warn("Header Origin rejeitado na recuperação de senha por estar fora da allowlist " +
                            "'app.frontend.urls'. Aplicando fallback para a origem primária configurada.");
                    return primaryFrontendUrl;
                });
    }

    private static String normalizeOrigin(String rawOrigin) {
        String trimmed = rawOrigin.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}