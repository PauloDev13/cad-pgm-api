package br.gov.rn.natal.cadpgmapi.manutencao.listener;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.TipoNotificacaoResponsavel;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.event.ChamadoResponsavelAlteradoEvent;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.NotificacaoChamadoResponsavelDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ResumoChamadosResponsavelResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.ChamadoManutencaoRepository;
import br.gov.rn.natal.cadpgmapi.notifications.SseNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChamadoNotificationListener {

    public static final String EVENT_CHAMADO_RESPONSAVEL_UPDATE = "chamado-responsavel-update";

    public static final List<EstadoChamado> ESTADOS_ATIVOS_RESPONSAVEL = List.of(
            EstadoChamado.ATRIBUIDO,
            EstadoChamado.EM_ATENDIMENTO
    );

    private final ChamadoManutencaoRepository chamadoRepository;
    private final SseNotificationService sseNotificationService;

    @Async("asyncExecutor")
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void onChamadoResponsavelAlterado(ChamadoResponsavelAlteradoEvent event) {
        try {
            switch (event.tipo()) {
                case ATRIBUICAO, REATRIBUICAO -> {
                    notificarNovoResponsavel(event);
                    // Em caso de reatribuição, também decrementa o ícone do responsável anterior sem alerta visual
                    if (event.responsavelAnteriorId() != null
                            && !event.responsavelAnteriorId().equals(event.responsavelNovoId())) {
                        notificarAtualizacaoCarga(
                                event,
                                event.responsavelAnteriorId(),
                                event.responsavelAnteriorUserName(),
                                TipoNotificacaoResponsavel.ATUALIZACAO_CARGA_REMOCAO,
                                "Chamado " + event.protocolo() + " foi redistribuído."
                        );
                    }
                }
                case ATUALIZACAO_CARGA_CONCLUSAO, ATUALIZACAO_CARGA_CANCELAMENTO -> {
                    if (event.responsavelAnteriorId() != null) {
                        String acao = event.tipo() == TipoNotificacaoResponsavel.ATUALIZACAO_CARGA_CONCLUSAO
                                ? "concluído"
                                : "cancelado";
                        notificarAtualizacaoCarga(
                                event,
                                event.responsavelAnteriorId(),
                                event.responsavelAnteriorUserName(),
                                event.tipo(),
                                "Chamado " + event.protocolo() + " foi " + acao + "."
                        );
                    }
                }
                case ATUALIZACAO_CARGA_REMOCAO -> {
                    // Emitido apenas internamente no caso de REATRIBUICAO acima
                }
            }
        } catch (Exception e) {
            // Falha na notificação nunca deve corromper ou reverter a operação de negócio já confirmada
            log.error("Falha ao processar notificação SSE do chamado {} ({}): {}",
                    event.protocolo(), event.tipo(), e.getMessage(), e);
        }
    }

    private void notificarNovoResponsavel(ChamadoResponsavelAlteradoEvent event) {
        ResumoChamadosResponsavelResponseDTO resumo = consultarResumo(event.responsavelNovoId());
        boolean autoAtribuicao = event.isAutoAtribuicao();
        boolean exibirAlerta = !autoAtribuicao;

        String mensagem = String.format(
                "O chamado %s foi atribuído a você por %s. Total sob sua responsabilidade: %d.",
                event.protocolo(),
                event.atorDisplayName(),
                resumo.totalAtivos()
        );

        var payload = new NotificacaoChamadoResponsavelDTO(
                event.tipo(),
                exibirAlerta,
                autoAtribuicao,
                event.chamadoId(),
                event.protocolo(),
                event.responsavelNovoId(),
                event.responsavelNovoUserName(),
                event.atorUserName(),
                event.atorDisplayName(),
                resumo.totalAtivos(),
                resumo.totalAtribuidos(),
                resumo.totalEmAtendimento(),
                mensagem,
                event.ocorridoEm()
        );

        sseNotificationService.sendToUser(event.responsavelNovoId(), EVENT_CHAMADO_RESPONSAVEL_UPDATE, payload);
    }

    private void notificarAtualizacaoCarga(
            ChamadoResponsavelAlteradoEvent event,
            Integer targetUserId,
            String targetUserName,
            TipoNotificacaoResponsavel tipo,
            String mensagem
    ) {
        ResumoChamadosResponsavelResponseDTO resumo = consultarResumo(targetUserId);

        var payload = new NotificacaoChamadoResponsavelDTO(
                tipo,
                false, // Apenas atualiza o ícone no cabeçalho
                false,
                event.chamadoId(),
                event.protocolo(),
                targetUserId,
                targetUserName,
                event.atorUserName(),
                event.atorDisplayName(),
                resumo.totalAtivos(),
                resumo.totalAtribuidos(),
                resumo.totalEmAtendimento(),
                mensagem,
                event.ocorridoEm()
        );

        sseNotificationService.sendToUser(targetUserId, EVENT_CHAMADO_RESPONSAVEL_UPDATE, payload);
    }

    private ResumoChamadosResponsavelResponseDTO consultarResumo(Integer responsavelId) {
        ResumoChamadosResponsavelResponseDTO resumo = chamadoRepository.contarResumoAtivosPorResponsavel(
                responsavelId,
                ESTADOS_ATIVOS_RESPONSAVEL
        );
        return resumo != null ? resumo : ResumoChamadosResponsavelResponseDTO.vazio(responsavelId);
    }
}
