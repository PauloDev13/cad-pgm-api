package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;

public record CategoriaDemandaResponseDTO(
        Integer id,
        @AuditFriendlyId
        String nome,
        String descricao,
        boolean ativo,
        Integer ordemExibicao
) {}
