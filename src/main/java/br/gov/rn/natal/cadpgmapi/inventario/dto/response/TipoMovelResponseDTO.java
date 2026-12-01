package br.gov.rn.natal.cadpgmapi.inventario.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;

import java.time.LocalDateTime;

public record TipoMovelResponseDTO(
        @AuditFriendlyId
        Integer id,
        String nome,
        String descricao,
        boolean ativo,
        LocalDateTime dataCriacao,
        LocalDateTime dataAtualizacao
) {}