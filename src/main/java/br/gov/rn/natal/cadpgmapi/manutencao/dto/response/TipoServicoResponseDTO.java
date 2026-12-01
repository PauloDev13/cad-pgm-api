package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;

public record TipoServicoResponseDTO(
        Integer id,
        Integer categoriaId,
        String categoriaNome,
        Integer subcategoriaId,
        String subcategoriaNome,
        @AuditFriendlyId
        String nome,
        String descricao,
        boolean ativo,
        Integer ordemExibicao
) {}
