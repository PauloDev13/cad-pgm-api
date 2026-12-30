package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.entity.*;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.*;
import br.gov.rn.natal.cadpgmapi.notifications.SseNotificationService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import org.springframework.cache.CacheManager;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class GlobalCacheListener {
    private final CacheManager cacheManager;
    private final SseNotificationService sseService;

    // Construtor
    public GlobalCacheListener(CacheManager cacheManager, SseNotificationService sseService) {
        this.cacheManager = cacheManager;
        this.sseService = sseService;
    }

    // Fica escutando os eventos silenciosamente
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEntityChange(EntityChangeEvent event) {
        Object entity = event.getEntity();

        if (entity instanceof Servidor) {
            clearCaches(
                    CacheNames.DASHBOARD_RESUMO,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.SERVIDOR_PHOTO_PATH,
                    CacheNames.AUTH_USER_PRINCIPAL,
                    CacheNames.ANIVERSARIANTES,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.VINCULOS_PROCURADOR,
                    CacheNames.VINCULOS_SISTEMA,
                    CacheNames.SERVIDORES_DISPONIVEIS_USUARIO,
                    CacheNames.MANUTENCAO_RESPONSAVEIS
            );
        }

        // Usuário afeta hasUsuario/usuarioId em servidoresCache e os combos de disponibilidade
        else if (entity instanceof Usuario) {
            clearCaches(
                    CacheNames.AUTH_USER_PRINCIPAL,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.SERVIDORES_DISPONIVEIS_USUARIO,
                    CacheNames.MANUTENCAO_RESPONSAVEIS
            );
        }

        // Invalidação cruzada garante consistência nos DTOs compostos de ServidorResponseDTO e relatórios.
        else if (entity instanceof Alias) {
            clearCaches(
                    CacheNames.ALIASES,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID
            );
        }
        else if (entity instanceof Procurador) {
            clearCaches(
                    CacheNames.PROCURADORES,
                    CacheNames.PROCURADORES_FULL,
                    CacheNames.CERTIFICADOS_A_VENCER,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.VINCULOS_PROCURADOR
            );
        }
        else if (entity instanceof Cargo) {
            clearCaches(
                    CacheNames.CARGOS,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES
            );
        }
        else if (entity instanceof Setor) {
            clearCaches(
                    CacheNames.SETORES,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES,
                    CacheNames.VINCULOS_PROCURADOR
            );
        }
        else if (entity instanceof Sistema) {
            clearCaches(
                    CacheNames.SISTEMAS,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.VINCULOS_SISTEMA
            );
        }
        else if (entity instanceof Status) {
            clearCaches(
                    CacheNames.STATUS,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.DASHBOARD_RESUMO,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES
            );
        }
        else if (entity instanceof Vinculo) {
            clearCaches(
                    CacheNames.VINCULOS,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.DASHBOARD_RESUMO,
                    CacheNames.FOLHA_PONTO
            );
        }
        else if (entity instanceof Feriado) {
            clearCaches(
                    CacheNames.FERIADOS,
                    CacheNames.AUXILIARES_PAGINADAS
            );
        }
        // Invalidação unificada para Catálogo de Manutenção, Salas e Auxiliares de Inventário
        else if (entity instanceof CategoriaDemanda || entity instanceof Subcategoria || entity instanceof TipoServico) {
            clearCaches(
                    CacheNames.MANUTENCAO_CATEGORIAS_ATIVAS,
                    CacheNames.MANUTENCAO_SUBCATEGORIAS_ATIVAS,
                    CacheNames.MANUTENCAO_SUBCATEGORIAS_POR_CAT,
                    CacheNames.MANUTENCAO_TIPOS_POR_SUB,
                    CacheNames.MANUTENCAO_CATALOGO_PAGINADO
            );
        }
        else if (entity instanceof Sala) {
            clearCaches(
                    CacheNames.MANUTENCAO_SALAS_POR_ANDAR,
                    CacheNames.MANUTENCAO_SALAS_PAGINADAS
            );
        }
        else if (entity instanceof TipoMovel) {
            clearCaches(
                    CacheNames.INVENTARIO_TIPOS_ATIVOS,
                    CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO,
                    CacheNames.INVENTARIO_AUXILIARES_PAGINADO
            );
        }
        else if (entity instanceof DescricaoCaracteristica) {
            clearCaches(
                    CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO,
                    CacheNames.INVENTARIO_AUXILIARES_PAGINADO
            );
        }
        // Invalida dashboard de manutenção sempre que um chamado for criado/atualizado/tramitado
        else if (entity instanceof ChamadoManutencao) {
            clearCaches(CacheNames.MANUTENCAO_DASHBOARD);
        }
    }


    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleEntityChange(EntityChangeEvent event) {
        // Guarda o usuário da requisição (ou "sistema" quando não há sessão)
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String loggedUser = (auth != null) ? auth.getName() : "sistema";

        // Se a entidade que disparou o evento for um Servidor
        if (event.getEntity() instanceof Servidor servidor) {
            // DEFICIÊNCIA CORRIGIDA (bloqueio de alerta): antes o "pendentes-update" era emitido
            // para QUALQUER servidor salvo (Criação, Atualização) — qualquer movimento gerava o
            // alerta. Agora só emitimos quando o status é o Pendente, que é o gatilho correto.
            if (servidor.getStatus() != null
                    && Status.STATUS_PENDENTE.equalsIgnoreCase(servidor.getStatus().getDescricao())) {
                sseService.notifyPendentesUpdate();
            }
        }

        if (event.getEntity() instanceof Servidor
                || event.getEntity() instanceof Alias
                || event.getEntity() instanceof Procurador
                || event.getEntity() instanceof Cargo
                || event.getEntity() instanceof Setor
                || event.getEntity() instanceof Sistema
                || event.getEntity() instanceof Status
                || event.getEntity() instanceof Vinculo) {
            // Avisa que a tabela principal está desatualizada!
            sseService.notifyServidoresChanged(loggedUser);
        }

    }

    private void clearCaches(String... cacheNames) {
        for (String cacheName : cacheNames) {
            var cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}
