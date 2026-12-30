package br.gov.rn.natal.cadpgmapi.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "api.security.token")
public record JwtProperties(
        @NotBlank(message = "A propriedade 'api.security.token.secret' (JWT_SECRET) é obrigatória.")
        String secret,

        String issuer,
        String audience,
        Duration accessTokenTtl,
        Duration passwordResetTtl
) {
    public static final int MIN_SECRET_BYTES = 32; // Mínimo RFC 7518 para HS256 (256 bits)
    public static final String DEFAULT_ISSUER = "API Cad PGM";
    public static final String DEFAULT_AUDIENCE = "cad-pgm-front";
    public static final Duration DEFAULT_ACCESS_TOKEN_TTL = Duration.ofHours(4);
    public static final Duration DEFAULT_PASSWORD_RESET_TTL = Duration.ofMinutes(30);

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "A propriedade 'api.security.token.secret' (JWT_SECRET) não pode ser vazia.");
        }

        int secretBytesLength = secret.getBytes(StandardCharsets.UTF_8).length;
        if (secretBytesLength < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET deve possuir no mínimo " + MIN_SECRET_BYTES +
                            " bytes (256 bits) para assinatura HMAC-SHA256 segura. Tamanho atual: " +
                            secretBytesLength + " bytes. Gere uma chave forte (ex.: openssl rand -base64 48)."
            );
        }

        issuer = (issuer == null || issuer.isBlank()) ? DEFAULT_ISSUER : issuer.trim();
        audience = (audience == null || audience.isBlank()) ? DEFAULT_AUDIENCE : audience.trim();
        accessTokenTtl = (accessTokenTtl == null) ? DEFAULT_ACCESS_TOKEN_TTL : accessTokenTtl;
        passwordResetTtl = (passwordResetTtl == null) ? DEFAULT_PASSWORD_RESET_TTL : passwordResetTtl;

        if (accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalStateException("'api.security.token.access-token-ttl' deve ser maior que zero.");
        }
        if (passwordResetTtl.isZero() || passwordResetTtl.isNegative()) {
            throw new IllegalStateException("'api.security.token.password-reset-ttl' deve ser maior que zero.");
        }
    }

    public byte[] secretBytes() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }
}
