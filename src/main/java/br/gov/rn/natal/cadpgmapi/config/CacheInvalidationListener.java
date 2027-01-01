package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.entity.*;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.*;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Listener coeso exclusivamente para invalidação de cache Caffeine (AFTER_COMMIT).
 * - Usa Pattern Matching switch (Java 21).
 * - Aplica evicção cirúrgica em AUTH_USER_PRINCIPAL (apenas o username afetado, sem derrubar
 *   o cache de autenticação de todos os usuários logados).
 */
@Component
@RequiredArgsConstructor
public class CacheInvalidationListener {

    private final CacheManager cacheManager;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEntityChange(EntityChangeEvent event) {
        if (event == null || event.getEntity() == null) {
            return;
        }

        switch (event.getEntity()) {
            case Servidor servidor -> {
                if (servidor.getUsuario() != null && servidor.getUsuario().getUsername() != null) {
                    evictKey(CacheNames.AUTH_USER_PRINCIPAL, servidor.getUsuario().getUsername().trim());
                }
                if (servidor.getId() != null) {
                    evictKey(CacheNames.SERVIDOR_PHOTO_PATH, servidor.getId());
                    evictKey(CacheNames.SERVIDOR_EXCLUDED_BY_ID, servidor.getId());
                }
                clearCaches(
                        CacheNames.DASHBOARD_RESUMO,
                        CacheNames.SERVIDORES_SELECT,
                        CacheNames.ANIVERSARIANTES,
                        CacheNames.FOLHA_PONTO,
                        CacheNames.VINCULOS_PROCURADOR,
                        CacheNames.VINCULOS_SISTEMA,
                        CacheNames.SERVIDORES_DISPONIVEIS_USUARIO,
                        CacheNames.MANUTENCAO_RESPONSAVEIS
                );
            }
            case Usuario usuario -> {
                if (usuario.getUsername() != null) {
                    evictKey(CacheNames.AUTH_USER_PRINCIPAL, usuario.getUsername().trim());
                }
                clearCaches(
                        CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                        CacheNames.SERVIDORES_DISPONIVEIS_USUARIO,
                        CacheNames.MANUTENCAO_RESPONSAVEIS
                );
            }
            case Alias ignored -> clearCaches(
                    CacheNames.ALIASES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID
            );
            case Procurador ignored -> clearCaches(
                    CacheNames.PROCURADORES,
                    CacheNames.PROCURADORES_FULL,
                    CacheNames.CERTIFICADOS_A_VENCER,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.VINCULOS_PROCURADOR
            );
            case Cargo ignored -> clearCaches(
                    CacheNames.CARGOS,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES
            );
            case Setor ignored -> clearCaches(
                    CacheNames.SETORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES,
                    CacheNames.VINCULOS_PROCURADOR
            );
            case Sistema ignored -> clearCaches(
                    CacheNames.SISTEMAS,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.VINCULOS_SISTEMA
            );
            case Status ignored -> clearCaches(
                    CacheNames.STATUS,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.DASHBOARD_RESUMO,
                    CacheNames.FOLHA_PONTO,
                    CacheNames.ANIVERSARIANTES
            );
            case Vinculo ignored -> clearCaches(
                    CacheNames.VINCULOS,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID,
                    CacheNames.DASHBOARD_RESUMO,
                    CacheNames.FOLHA_PONTO
            );
            case Feriado ignored -> clearCaches(CacheNames.FERIADOS);
            case CategoriaDemanda ignored -> clearManutencaoCatalogo();
            case Subcategoria ignored -> clearManutencaoCatalogo();
            case TipoServico ignored -> clearManutencaoCatalogo();
            case Sala ignored -> clearCaches(CacheNames.MANUTENCAO_SALAS_POR_ANDAR);
            case TipoMovel ignored -> clearCaches(
                    CacheNames.INVENTARIO_TIPOS_ATIVOS,
                    CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO
            );
            case DescricaoCaracteristica ignored -> clearCaches(CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO);
            case Inventario inventario -> {
                if (inventario.getId() != null) {
                    evictKey(CacheNames.INVENTARIO_FOTO_PATH, inventario.getId());
                }
            }
            case ChamadoManutencao ignored -> clearCaches(CacheNames.MANUTENCAO_DASHBOARD);
            default -> {
                // Entidade sem região de cache associada
            }
        }
    }

    private void clearManutencaoCatalogo() {
        clearCaches(
                CacheNames.MANUTENCAO_CATEGORIAS_ATIVAS,
                CacheNames.MANUTENCAO_SUBCATEGORIAS_ATIVAS,
                CacheNames.MANUTENCAO_SUBCATEGORIAS_POR_CAT,
                CacheNames.MANUTENCAO_TIPOS_POR_SUB
        );
    }

    private void evictKey(String cacheName, Object key) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache != null && key != null) {
            cache.evict(key);
        }
    }

    private void clearCaches(String... cacheNames) {
        for (String cacheName : cacheNames) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}
