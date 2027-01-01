package br.gov.rn.natal.cadpgmapi.notifications;

import br.gov.rn.natal.cadpgmapi.entity.*;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Subcategoria;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.TipoServico;
import br.gov.rn.natal.cadpgmapi.security.SecurityContextUtil;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listener coeso exclusivamente para notificações SSE de Servidores, Pendências e Domínios.
 * Desacoplado de CacheInvalidationListener e corrigido para notificar também a SAÍDA do status Pendente.
 */
@Component
@RequiredArgsConstructor
public class ServidorSseNotificationListener {

    private final SseNotificationService sseService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onServidorPendenteChanged(ServidorPendenteChangedEvent event) {
        sseService.notifyPendentesUpdate();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEntityChange(EntityChangeEvent event) {
        if (event == null || event.getEntity() == null) {
            return;
        }

        Object entity = event.getEntity();
        if (entity instanceof Servidor
                || entity instanceof Alias
                || entity instanceof Procurador
                || entity instanceof Cargo
                || entity instanceof Setor
                || entity instanceof Sistema
                || entity instanceof Status
                || entity instanceof Vinculo) {
            String loggedUser = SecurityContextUtil.getLoggedUsername().orElse("sistema");
            sseService.notifyServidoresChanged(loggedUser);
        }

        // Notifica o frontend qual domínio/catálogo mudou para recarregar apenas ele
        String dominioKey = switch (entity) {
            case Alias ignored -> "alias";
            case Procurador ignored -> "procuradores";
            case Cargo ignored -> "cargos";
            case Setor ignored -> "setores";
            case Sistema ignored -> "sistemas";
            case Status ignored -> "status";
            case Vinculo ignored -> "vinculos";
            case Sala ignored -> "salas";
            case CategoriaDemanda ignored -> "catalogo-manutencao";
            case Subcategoria ignored -> "catalogo-manutencao";
            case TipoServico ignored -> "catalogo-manutencao";
            case Usuario ignored -> "responsaveis";
            case TipoMovel ignored -> "tipos-movel";
            case DescricaoCaracteristica ignored -> "caracteristicas";
            default -> null;
        };

        if (dominioKey != null) {
            sseService.notifyDominioChanged(dominioKey);
        }
    }
}
