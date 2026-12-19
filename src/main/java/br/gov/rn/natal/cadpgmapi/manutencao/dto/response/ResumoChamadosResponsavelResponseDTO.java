package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resumo de chamados ativos sob responsabilidade do usuário autenticado")
public record ResumoChamadosResponsavelResponseDTO(
        @Schema(description = "ID do responsável pelo chamado", example = "4")
        Integer responsavelId,

        @Schema(description = "Total de chamados ativos (ATRIBUIDO + EM_ATENDIMENTO)", example = "4")
        long totalAtivos,

        @Schema(description = "Total de chamados no estado ATRIBUIDO", example = "3")
        long totalAtribuidos,

        @Schema(description = "Total de chamados no estado EM_ATENDIMENTO", example = "1")
        long totalEmAtendimento
) {
    public static ResumoChamadosResponsavelResponseDTO vazio(Integer responsavelId) {
        return new ResumoChamadosResponsavelResponseDTO(responsavelId, 0L, 0L, 0L);
    }
}
