package br.gov.rn.natal.cadpgmapi.inventario.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados para cadastro e atualização de Tipo de Bem")
public record TipoMovelRequestDTO(
        @NotBlank(message = "O nome do tipo de bem é obrigatório.")
        @Size(max = 100, message = "O nome deve ter no máximo 100 caracteres.")
        String nome,

        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres.")
        String descricao,

        Boolean ativo
) {}
