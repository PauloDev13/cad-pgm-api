-- abela contadora diária para geração atômica de protocolos de manutenção (MAN-yyyyMMdd-0001).
-- Elimina synchronized em memória (Virtual Thread Pinning no Java 21) e race condition sob concorrência/multi-instância.
CREATE TABLE `chamado_protocolo_sequencia` (
   `data_referencia` DATE NOT NULL,
   `ultimo_numero` BIGINT NOT NULL DEFAULT 0,
   PRIMARY KEY (`data_referencia`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;

-- Preserva a continuidade da numeração caso já existam chamados abertos na data da implantação
INSERT INTO `chamado_protocolo_sequencia` (`data_referencia`, `ultimo_numero`)
SELECT
    DATE(`criado_em`) AS data_ref,
    GREATEST(
        COUNT(*),
        COALESCE(MAX(CAST(SUBSTRING_INDEX(`protocolo`, '-', -1) AS UNSIGNED)), 0)
    ) AS max_seq
FROM `chamado_manutencao`
WHERE `criado_em` >= CURRENT_DATE()
GROUP BY DATE(`criado_em`)
ON DUPLICATE KEY UPDATE `ultimo_numero` = GREATEST(`ultimo_numero`, VALUES(`ultimo_numero`));