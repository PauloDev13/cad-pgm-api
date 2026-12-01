package br.gov.rn.natal.cadpgmapi.inventario.dto.request;

import br.gov.rn.natal.cadpgmapi.inventario.domain.enums.EstadoConservacao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados para cadastro e atualização do registro de Inventário")
public record InventarioRequestDTO(
        @NotBlank(message = "O número de tombamento é obrigatório.")
        @Size(max = 50, message = "O número de tombamento deve ter no máximo 50 caracteres.")
        String numeroTombo,

        @NotNull(message = "O tipo de bem é obrigatório.")
        Integer tipoMovelId,

        @NotNull(message = "A descrição/característica é obrigatória.")
        Integer descricaoCaracteristicaId,

        @NotNull(message = "O andar é obrigatório.")
        AndarCodigo andar,

        @NotNull(message = "A sala é obrigatória.")
        Integer salaId,

        @NotNull(message = "O estado de conservação é obrigatório.")
        EstadoConservacao estadoConservacao,

        String observacao
) {}
