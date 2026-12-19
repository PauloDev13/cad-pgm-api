package br.gov.rn.natal.cadpgmapi.manutencao.domain.event;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.TipoNotificacaoResponsavel;

import java.time.LocalDateTime;

/**
 * Transporta apenas tipos primitivos/imutáveis para evitar LazyInitializationException
 * e perda do SecurityContextHolder na execução assíncrona pós-commit.
 */
public record ChamadoResponsavelAlteradoEvent(
        Integer chamadoId,
        String protocolo,
        TipoNotificacaoResponsavel tipo,
        Integer responsavelAnteriorId,
        String responsavelAnteriorUserName,
        Integer responsavelNovoId,
        String responsavelNovoUserName,
        String responsavelNovoNome,
        Integer atorId,
        String atorUserName,
        String atorDisplayName,
        LocalDateTime ocorridoEm
) {
    public boolean isAutoAtribuicao() {
        return atorId != null && atorId.equals(responsavelNovoId);
    }
}
