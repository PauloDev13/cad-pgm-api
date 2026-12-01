-- 1. Tabela de Tipo de Bem / Categoria (Armário, Cadeira, Notebook, etc.)
CREATE TABLE `tipo_movel` (
    `id` INT(11) NOT NULL AUTO_INCREMENT,
    `nome` VARCHAR(100) NOT NULL,
    `descricao` VARCHAR(255) NULL,
    `ativo` TINYINT(1) NOT NULL DEFAULT 1,
    `data_criacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP(),
    `data_atualizacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP(),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tipo_movel_nome` (`nome`),
    INDEX `idx_tipo_movel_ativo` (`ativo`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;

-- 2. Tabela de Descrição / Características (Armário de Madeira, Metal, etc.)
CREATE TABLE `descricao_caracteristica` (
    `id` INT(11) NOT NULL AUTO_INCREMENT,
    `tipo_movel_id` INT(11) NOT NULL,
    `descricao` VARCHAR(150) NOT NULL,
    `ativo` TINYINT(1) NOT NULL DEFAULT 1,
    `data_criacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP(),
    `data_atualizacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP(),
    PRIMARY KEY (`id`),
    CONSTRAINT `fk_desc_caracteristica_tipo` FOREIGN KEY (`tipo_movel_id`)
        REFERENCES `tipo_movel` (`id`) ON DELETE RESTRICT,
    UNIQUE KEY `uk_desc_caracteristica_tipo_descricao` (`tipo_movel_id`, `descricao`),
INDEX `idx_desc_caracteristica_tipo_ativo` (`tipo_movel_id`, `ativo`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;

-- 3. Tabela Principal de Inventário / Registro de Tombamento
CREATE TABLE `inventario` (
    `id` INT(11) NOT NULL AUTO_INCREMENT,
    `numero_tombo` VARCHAR(50) NOT NULL,
    `tipo_movel_id` INT(11) NOT NULL,
    `descricao_caracteristica_id` INT(11) NOT NULL,
    `andar` VARCHAR(30) NOT NULL,
    `sala_id` INT(11) NOT NULL,
    `estado_conservacao` VARCHAR(30) NOT NULL,
    `observacao` TEXT NULL,
    `foto_path` VARCHAR(255) NULL,
    `ativo` TINYINT(1) NOT NULL DEFAULT 1,
    `data_criacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP(),
    `data_atualizacao` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP() ON UPDATE CURRENT_TIMESTAMP(),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_inventario_numero_tombo` (`numero_tombo`),
    CONSTRAINT `chk_inventario_andar` CHECK (`andar` IN ('TERREO', 'PRIMEIRO_ANDAR')),
    CONSTRAINT `chk_inventario_estado` CHECK (`estado_conservacao` IN ('BOM', 'REGULAR', 'PRECISA_REPARO', 'INSERVIVEL')),
    CONSTRAINT `fk_inventario_tipo_movel` FOREIGN KEY (`tipo_movel_id`)
      REFERENCES `tipo_movel` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_inventario_desc_caracteristica` FOREIGN KEY (`descricao_caracteristica_id`)
      REFERENCES `descricao_caracteristica` (`id`) ON DELETE RESTRICT,
    CONSTRAINT `fk_inventario_sala` FOREIGN KEY (`sala_id`)
      REFERENCES `sala` (`id`) ON DELETE RESTRICT,
    INDEX `idx_inventario_tipo_movel` (`tipo_movel_id`),
    INDEX `idx_inventario_desc_caracteristica` (`descricao_caracteristica_id`),
    INDEX `idx_inventario_sala` (`sala_id`),
    INDEX `idx_inventario_andar_ativo` (`andar`, `ativo`),
    INDEX `idx_inventario_estado_ativo` (`estado_conservacao`, `ativo`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;