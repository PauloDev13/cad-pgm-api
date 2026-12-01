package br.gov.rn.natal.cadpgmapi.inventario.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;

import java.time.LocalDateTime;

public record DescricaoCaracteristicaResponseDTO(
        @AuditFriendlyId
        Integer id,
        Integer tipoMovelId,
        String tipoMovelNome,
        String descricao,
        boolean ativo,
        LocalDateTime dataCriacao,
        LocalDateTime dataAtualizacao
) {}