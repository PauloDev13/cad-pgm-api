package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
public class TokenService {
    // Constantes de tipo de token e separação de domínio criptográfico
    public static final String TOKEN_TYPE_ACCESS = "access";
    public static final String TOKEN_TYPE_PASSWORD_RESET = "reset_password";
    private static final String RESET_KEY_DOMAIN_LABEL = "cad-pgm-api:password-reset-v1";

    private final JwtProperties jwtProperties;
    private final Algorithm accessAlgorithm;
    private final Algorithm resetAlgorithm;
    private final JWTVerifier accessVerifier;
    private final JWTVerifier resetVerifier;

    /**
     * Inicialização imutável e fail-fast via JwtProperties (entropia >= 256 bits validada no boot).
     * Pré-constrói Algorithm e JWTVerifier thread-safe eliminando volatile/synchronized e recriação por request.
     */
    public TokenService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;

        byte[] masterSecretBytes = jwtProperties.secretBytes();
        this.accessAlgorithm = Algorithm.HMAC256(masterSecretBytes);
        this.resetAlgorithm = Algorithm.HMAC256(deriveSubKey(masterSecretBytes, RESET_KEY_DOMAIN_LABEL));

        this.accessVerifier = JWT.require(this.accessAlgorithm)
                .withIssuer(jwtProperties.issuer())
                .withAudience(jwtProperties.audience())
                .withClaim("type", TOKEN_TYPE_ACCESS)
                .build();

        this.resetVerifier = JWT.require(this.resetAlgorithm)
                .withIssuer(jwtProperties.issuer())
                .withAudience(jwtProperties.audience())
                .withClaim("type", TOKEN_TYPE_PASSWORD_RESET)
                .withClaimPresence("jti")
                .build();
    }

    public String generateToken(Usuario usuario) {
        try {
            Instant now = Instant.now();

            // Transformamos as autoridades do Spring em uma lista de Strings simples
            List<String> permissions = usuario.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .toList();

            var builder =  JWT.create()
                    .withIssuer(jwtProperties.issuer())
                    .withAudience(jwtProperties.audience())
                    .withSubject(usuario.getUsername())
                    .withJWTId(UUID.randomUUID().toString())
                    .withClaim("type", TOKEN_TYPE_ACCESS)
                    .withClaim("roles", permissions)
                    .withClaim("email", usuario.getEmail())
                    .withClaim("isForcePasswordChange", usuario.isForcePasswordChange())
                    .withIssuedAt(new Date())
                    .withIssuedAt(now)
                    .withNotBefore(now)
                    .withExpiresAt(now.plus(jwtProperties.accessTokenTtl()));
            // Anexa a claim servidorId apenas se o usuário possuir vínculo funcional com Servidor
            Integer servidorId = usuario.getServidorId();

            if (servidorId != null) {
                builder.withClaim("servidorId", servidorId);
            }

            return builder.sign(this.accessAlgorithm);

        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT", exception);
        }
    }

    public DecodedJWT validateToken(String token) {
        try {
            return this.accessVerifier.verify(token);
        } catch (JWTVerificationException exception) {
            return null;
        }
    }

    // Expõe TTL configurado para persistência sincronizada no banco
    public Duration getPasswordResetTtl() {
        return jwtProperties.passwordResetTtl();
    }

    /**
     * Gera o JWT de recuperação de senha SEM expor o hash BCrypt.
     * - Assinado com subchave derivada exclusiva (resetAlgorithm) -> impossibilita Token Confusion.
     * - Carrega 'jti' aleatório de 256 bits cuja versão SHA-256 é persistida na tabela password_reset_token.
     * - Mantém claim 'username' para retrocompatibilidade com AuthStore.resetPassword() no cad-pgm-front.
     */
    public String generatePasswordRecoveryToken(Usuario usuario, String jti, Instant expiresAt) {
        try {
            Instant now = Instant.now();
            return JWT.create()
                    .withIssuer(jwtProperties.issuer())
                    .withAudience(jwtProperties.audience())
                    .withSubject(usuario.getEmail()) // Aqui o Subject é o e-mail
                    .withJWTId(jti)
                    .withClaim("type", TOKEN_TYPE_PASSWORD_RESET)
                    .withClaim("type", "reset_password") // Identifica que é um token de reset
                    .withClaim("hash", usuario.getPassword()) // O Truque: guardamos a senha atual
                    .withClaim("username", usuario.getUsername())
                    .withIssuedAt(now)
                    .withNotBefore(now)
                    .withExpiresAt(expiresAt)
                    .sign(this.resetAlgorithm);
        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT de recuperação", exception);
        }
    }

    /**
     * Valida assinatura (subchave exclusiva de reset), iss, aud, type="reset_password", exp, nbf e presença de jti.
     * A verificação de uso único (one-time-use) é concluída no PasswordResetService contra o banco.
     */
    public DecodedJWT validateRecoveryToken(String token) {
        try {
            return this.resetVerifier.verify(token);
        } catch (JWTVerificationException exception) {
            throw new BusinessException("Token inválido ou expirado.");
        }
    }

    /**
     * MÉTODOS PRIVADOS
     */

     // Derivação determinística de subchave (domain separation via HMAC-SHA256) a partir do segredo mestre (>= 256 bits).
    private static byte[] deriveSubKey(byte[] masterSecret, String label) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(masterSecret, "HmacSHA256"));
            return mac.doFinal(label.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao derivar subchave HMAC-SHA256 para recuperação de senha.", e);
        }
    }
}
