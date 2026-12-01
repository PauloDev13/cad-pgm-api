package br.gov.rn.natal.cadpgmapi.inventario.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados para cadastro e atualização de Descrição/Característica vinculada a um Tipo de Bem")
public record DescricaoCaracteristicaRequestDTO(
        @NotNull(message = "O identificador do tipo de bem é obrigatório.")
        Integer tipoMovelId,

        @NotBlank(message = "A descrição/característica é obrigatória.")
        @Size(max = 150, message = "A descrição deve ter no máximo 150 caracteres.")
        String descricao,

        Boolean ativo
) {}
