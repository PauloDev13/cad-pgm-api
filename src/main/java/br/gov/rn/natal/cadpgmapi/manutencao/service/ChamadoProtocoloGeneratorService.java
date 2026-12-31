package br.gov.rn.natal.cadpgmapi.manutencao.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
public class ChamadoProtocoloGeneratorService {

    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_BASE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private final JdbcTemplate jdbcTemplate;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String gerarProximoProtocolo() {
        LocalDate hoje = LocalDate.now(ZONE_BR);

        jdbcTemplate.update(
                """
                INSERT INTO chamado_protocolo_sequencia (data_referencia, ultimo_numero)
                VALUES (?, LAST_INSERT_ID(1))
                ON DUPLICATE KEY UPDATE ultimo_numero = LAST_INSERT_ID(ultimo_numero + 1)
                """,
                Date.valueOf(hoje)
        );

        Long sequencial = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);

        if (sequencial == null || sequencial <= 0) {
            throw new IllegalStateException("Falha ao obter sequencial atômico para protocolo de manutenção.");
        }

        return String.format("MAN-%s-%04d", hoje.format(DATA_BASE_FORMATTER), sequencial);
    }
}
