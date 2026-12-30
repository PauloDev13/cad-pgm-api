package br.gov.rn.natal.cadpgmapi.service.email;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.entity.PasswordResetToken;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.repository.PasswordResetTokenRepository;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

@Service
//@RequiredArgsConstructor
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    // REFATORAÇÃO: Início - Instância compartilhada thread-safe de SecureRandom (256 bits para jti)
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int JTI_RANDOM_BYTES = 32;
    private static final String INVALID_OR_USED_TOKEN_MSG = "Este link de recuperação já foi utilizado ou é inválido.";

    private final UsuarioRepository usuarioRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final TransactionTemplate transactionTemplate;
    private final EmailService emailService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final List<String> allowedFrontendOrigins;
    private final String primaryFrontendUrl;

    // construtor
    public PasswordResetService(
            UsuarioRepository usuarioRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            TransactionTemplate transactionTemplate,
            EmailService emailService,
            TokenService tokenService,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.frontend.urls}") List<String> configuredFrontendUrls
    ) {
        this.usuarioRepository = usuarioRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.transactionTemplate = transactionTemplate;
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
        RecoveryEmailDispatch dispatch = transactionTemplate.execute(status -> {
            Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());

            if (userOpt.isEmpty()) {
                AuditContextHolder.setEntityName("Segurança");
                AuditContextHolder.setFriendlyId("N/A");
                AuditContextHolder.setLogDetalhes(
                        "Solicitação de recuperação de senha ignorada: e-mail não localizado na base.");
                return null;
            }

            Usuario user = userOpt.get();
            if (!user.isActivated()) {
                AuditContextHolder.setEntityName("Segurança");
                AuditContextHolder.setFriendlyId(user.getUsername());
                AuditContextHolder.setLogDetalhes(
                        "Solicitação de recuperação de senha ignorada: conta desativada.");
                return null;
            }

            Instant now = Instant.now();
            Instant expiresAt = now.plus(tokenService.getPasswordResetTtl());

            // Revoga links anteriores ainda abertos para o mesmo usuário
            passwordResetTokenRepository.revokeAllActiveByUsuarioId(user.getId(), now);

            String rawJti = generateRandomJti();
            PasswordResetToken resetTokenEntity = PasswordResetToken.builder()
                    .tokenHash(sha256Hex(rawJti))
                    .usuario(user)
                    .expiresAt(expiresAt)
                    .createdAt(now)
                    .build();
            passwordResetTokenRepository.save(resetTokenEntity);

            String jwtToken = tokenService.generatePasswordRecoveryToken(user, rawJti, expiresAt);

            AuditContextHolder.setEntityName("Usuário");
            AuditContextHolder.setFriendlyId(user.getUsername());
            AuditContextHolder.setLogDetalhes("Link para recuperação de senha enviado para o e-mail: " + user.getEmail());

            return new RecoveryEmailDispatch(user.getEmail(), buildRecoveryUrl(jwtToken, origin));
        });

        if (dispatch == null) {
            return;
        }

        // Envio SMTP executado FORA da transação JPA (zero retenção de conexão do HikariCP)
        emailService.sendEmailRecovery(dispatch.recipientEmail(), dispatch.recoveryUrl());

    }

    // constrói a URL de recuperação de senhas
    private String buildRecoveryUrl(String token, String origin) {
        String safeOrigin = resolveSafeOrigin(origin);
        return safeOrigin + "/auth/redefinir-senha?token=" + token;
    }

    @Transactional
    @Auditable(action = AuditAction.PASSWORD_RESET, entity = "Segurança")
    public void resetPassword(String token, String newPassword) {
        // Consumo atômico one-time-use sem dependência de hash BCrypt
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);
        String tokenHash = extractAndHashJti(jwt);
        Instant now = Instant.now();

        // UPDATE atômico previne reuso concorrente
        int consumed = passwordResetTokenRepository.markAsUsedIfValid(tokenHash, now);

        if (consumed == 0) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(INVALID_OR_USED_TOKEN_MSG));

        Usuario user = resetToken.getUsuario();

        if (user == null || !user.isActivated()
                || user.getEmail() == null
                || !user.getEmail().equalsIgnoreCase(jwt.getSubject())) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        AuditContextHolder.setEntityName("Usuário");
        AuditContextHolder.setFriendlyId(user.getUsername());
        AuditContextHolder.setLogDetalhes("Senha redefinida com sucesso através de link de recuperação.");

        // 2. Atualiza a senha corretamente
        user.setPassword(passwordEncoder.encode(newPassword.trim()));
        user.setForcePasswordChange(false);
        usuarioRepository.save(user);

        // Garante revogação de qualquer outro token pendente deste usuário
        passwordResetTokenRepository.revokeAllActiveByUsuarioId(user.getId(), now);

        // Invalida cache de Chamado após commit reset de senha
        eventPublisher.publishEvent(new EntityChangeEvent(user));
    }

    /**
     * Valida assinatura JWT (subchave dedicada + exp + nbf) e existência ativa (não usada/não expirada)
     * do hash SHA-256(jti) no banco de dados.
     */
    @Transactional(readOnly = true)
    public Usuario validateToken(String token) {
        // Validação contra password_reset_token sem claim 'hash' BCrypt
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);
        String tokenHash = extractAndHashJti(jwt);
        Instant now = Instant.now();

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(INVALID_OR_USED_TOKEN_MSG));

        if (!resetToken.isUsable(now)) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        Usuario user = resetToken.getUsuario();

        if (user == null || !user.isActivated()
                || user.getEmail() == null
                || !user.getEmail().equalsIgnoreCase(jwt.getSubject())) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        return user; // Retorna o usuário validado
    }

    /**
     * NÉTODOS PRIVADOS
     */

    // Utilitários internos de jti aleatório e SHA-256
    private record RecoveryEmailDispatch(String recipientEmail, String recoveryUrl) {}

    private static String generateRandomJti() {
        byte[] bytes = new byte[JTI_RANDOM_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String extractAndHashJti(DecodedJWT jwt) {
        String jti = jwt.getId();
        if (jti == null || jti.isBlank()) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }
        return sha256Hex(jti);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível na JVM.", e);
        }
    }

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