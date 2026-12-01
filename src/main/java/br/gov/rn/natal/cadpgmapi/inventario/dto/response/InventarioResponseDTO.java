package br.gov.rn.natal.cadpgmapi.inventario.dto.response;

import br.gov.rn.natal.cadpgmapi.audit.annotations.AuditFriendlyId;
import br.gov.rn.natal.cadpgmapi.inventario.domain.enums.EstadoConservacao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;

import java.time.LocalDateTime;

public record InventarioResponseDTO(
        Integer id,
        @AuditFriendlyId
        String numeroTombo,
        Integer tipoMovelId,
        String tipoMovelNome,
        Integer descricaoCaracteristicaId,
        String descricaoCaracteristica,
        AndarCodigo andar,
        String andarRotulo,
        Integer salaId,
        String salaNumeroIdentificacao,
        EstadoConservacao estadoConservacao,
        String estadoConservacaoRotulo,
        String observacao,
        String fotoPath,
        boolean possuiFoto,
        boolean ativo,
        LocalDateTime dataCriacao,
        LocalDateTime dataAtualizacao
) {}
