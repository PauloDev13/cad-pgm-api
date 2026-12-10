package br.gov.rn.natal.cadpgmapi.manutencao.dto.request;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados para cadastro e atualização de Sala")
public record SalaRequestDTO(
        @Schema(description = "Nome ou número de identificação da sala", example = "Auditório")
        @NotBlank(message = "O nome/identificação da sala é obrigatório.")
        @Size(max = 50, message = "A identificação da sala deve ter no máximo 50 caracteres.")
        String numeroIdentificacao,

        @Schema(description = "Andar onde a sala está localizada", example = "PRIMEIRO_ANDAR")
        @NotNull(message = "O andar é obrigatório.")
        AndarCodigo andar,

        @Schema(description = "Descrição complementar da sala ou setor", example = "Auditório principal de eventos e reuniões")
        @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres.")
        String descricao,

        @Schema(description = "Status de ativação da sala", example = "true")
        Boolean ativo
) {}
