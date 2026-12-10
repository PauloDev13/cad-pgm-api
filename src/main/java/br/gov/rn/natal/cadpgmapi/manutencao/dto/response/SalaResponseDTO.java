package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;

public record SalaResponseDTO(
        Integer id,
        @AuditFriendlyId
        String numeroIdentificacao,
        AndarCodigo andar,
        String rotuloAndar,
        String descricao,
        boolean ativo
) {}
