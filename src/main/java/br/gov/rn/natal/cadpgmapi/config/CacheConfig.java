package br.gov.rn.natal.cadpgmapi.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

@Configuration
@EnableCaching
public class CacheConfig {
    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager();

        cacheManager.setAllowNullValues(false);
        cacheManager.setCacheNames(List.of());


        // 1. Autenticação JWT (TTL curto de segurança + eviction imediato em mudança de Usuario/Servidor)
        register(cacheManager, CacheNames.AUTH_USER_PRINCIPAL, Duration.ofMinutes(10), 500);

        // 2. Tabelas auxiliares e catálogos estáticos (1 entrada ou poucas combinações, TTL longo com eviction por evento)
        register(cacheManager, CacheNames.ALIASES, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.CARGOS, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.SETORES, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.SISTEMAS, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.STATUS, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.VINCULOS, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.PROCURADORES, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.PROCURADORES_FULL, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.FERIADOS, Duration.ofHours(12), 30);

        // 3. Catálogos de Manutenção
        register(cacheManager, CacheNames.MANUTENCAO_CATEGORIAS_ATIVAS, Duration.ofHours(12), 20);
        register(cacheManager, CacheNames.MANUTENCAO_SUBCATEGORIAS_ATIVAS, Duration.ofHours(12), 50);
        register(cacheManager, CacheNames.MANUTENCAO_SUBCATEGORIAS_POR_CAT, Duration.ofHours(12), 100);
        register(cacheManager, CacheNames.MANUTENCAO_TIPOS_POR_SUB, Duration.ofHours(12), 200);
        register(cacheManager, CacheNames.MANUTENCAO_SALAS_POR_ANDAR, Duration.ofHours(12), 30);
        register(cacheManager, CacheNames.MANUTENCAO_RESPONSAVEIS, Duration.ofMinutes(30), 20);
        register(cacheManager, CacheNames.AUXILIARES_PAGINADAS, Duration.ofHours(6), 300);
        register(cacheManager, CacheNames.MANUTENCAO_CATALOGO_PAGINADO, Duration.ofHours(6), 200);
        register(cacheManager, CacheNames.MANUTENCAO_SALAS_PAGINADAS, Duration.ofHours(6), 200);
        register(cacheManager, CacheNames.MANUTENCAO_DASHBOARD, Duration.ofMinutes(5), 50);

        // 4. Inventário
        register(cacheManager, CacheNames.INVENTARIO_TIPOS_ATIVOS, Duration.ofHours(12), 50);
        register(cacheManager, CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO, Duration.ofHours(12), 200);
        register(cacheManager, CacheNames.INVENTARIO_AUXILIARES_PAGINADO, Duration.ofHours(6), 200);

        // 5. Listagens paginadas e agregações de Servidores (objetos maiores TTL e limite de memória mais restritos)
        register(cacheManager, CacheNames.SERVIDORES, Duration.ofMinutes(30), 500);
        register(cacheManager, CacheNames.DASHBOARD_RESUMO, Duration.ofMinutes(15), 10);
        register(cacheManager, CacheNames.CERTIFICADOS_A_VENCER, Duration.ofHours(6), 10);
        register(cacheManager, CacheNames.ANIVERSARIANTES, Duration.ofHours(6), 24);
        register(cacheManager, CacheNames.FOLHA_PONTO, Duration.ofHours(2), 100);
        register(cacheManager, CacheNames.VINCULOS_PROCURADOR, Duration.ofHours(2), 100);
        register(cacheManager, CacheNames.VINCULOS_SISTEMA, Duration.ofHours(2), 100);
        register(cacheManager, CacheNames.SERVIDORES_DISPONIVEIS_USUARIO, Duration.ofMinutes(30), 10);
        register(cacheManager, CacheNames.SERVIDORES_SELECT, Duration.ofMinutes(30), 10);
        register(cacheManager, CacheNames.SERVIDORES_EXCLUDED, Duration.ofMinutes(30), 200);
        register(cacheManager, CacheNames.SERVIDOR_EXCLUDED_BY_ID, Duration.ofMinutes(30), 200);
        register(cacheManager, CacheNames.SERVIDOR_PHOTO_PATH, Duration.ofHours(6), 2000);

        return cacheManager;
    }

    private void register(CaffeineCacheManager manager, String name, Duration ttl, long maxSize) {
        manager.registerCustomCache(
                name,
                Caffeine.newBuilder()
                        .expireAfterWrite(ttl)
                        .maximumSize(maxSize)
                        .recordStats()
                        .build()
        );
    }
}
