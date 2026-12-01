package br.gov.rn.natal.cadpgmapi.inventario.dto.response;

import java.time.LocalDateTime;

public record DescricaoCaracteristicaResponseDTO(
        Integer id,
        Integer tipoMovelId,
        String tipoMovelNome,
        String descricao,
        boolean ativo,
        LocalDateTime dataCriacao,
        LocalDateTime dataAtualizacao
) {}