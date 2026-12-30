-- [FASE 1 - F-15] Tabela endurecida para rastreamento one-time-use de tokens de recuperação de senha.
-- Armazena exclusivamente o hash SHA-256 (64 hex chars) do jti do token (nunca o token em claro nem o hash BCrypt).
CREATE TABLE `password_reset_token` (
    `id` INT(11) NOT NULL AUTO_INCREMENT,
    `token_hash` VARCHAR(64) NOT NULL,
    `usuario_id` INT(11) NOT NULL,
    `expires_at` TIMESTAMP NOT NULL,
    `used_at` TIMESTAMP NULL DEFAULT NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP(),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_password_reset_token_hash` (`token_hash`),
    INDEX `idx_password_reset_usuario_active` (`usuario_id`, `used_at`, `expires_at`),
    CONSTRAINT `fk_password_reset_token_usuario`
        FOREIGN KEY (`usuario_id`) REFERENCES `usuario` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;