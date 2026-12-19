package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.TipoNotificacaoResponsavel;

import java.time.LocalDateTime;

public record NotificacaoChamadoResponsavelDTO(
        TipoNotificacaoResponsavel tipo,
        boolean exibirAlerta,
        boolean autoAtribuicao,
        Integer chamadoId,
        String protocolo,
        Integer responsavelId,
        String responsavelUserName,
        String atorUserName,
        String atorNome,
        long totalAtivos,
        long totalAtribuidos,
        long totalEmAtendimento,
        String mensagem,
        LocalDateTime ocorridoEm
) {
}
