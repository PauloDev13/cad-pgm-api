package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.entity.Alias;
import br.gov.rn.natal.cadpgmapi.entity.Cargo;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.notifications.ServidorSseNotificationListener;
import br.gov.rn.natal.cadpgmapi.notifications.SseNotificationService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Valida CacheConfig, invalidação de eventos (TipoMovel, Alias, ChamadoManutencao, Usuario)
 * e expressões SpEL críticas usadas em @Cacheable.
 */
class CacheInvalidationAndSpelTest {

    private final CacheManager cacheManager = new CacheConfig().cacheManager();

    @Test
    @DisplayName("GlobalCacheListener deve invalidar caches de TipoMovel, ChamadoManutencao e Alias")
    void deveInvalidarCachesPorEntidade() {
        CacheInvalidationListener  listener = new CacheInvalidationListener (cacheManager);

        Cache tiposAtivos = cacheManager.getCache(CacheNames.INVENTARIO_TIPOS_ATIVOS);
        Cache dashboardManutencao = cacheManager.getCache(CacheNames.MANUTENCAO_DASHBOARD);
        Cache aliases = cacheManager.getCache(CacheNames.ALIASES);

        assertThat(tiposAtivos).isNotNull();
        assertThat(dashboardManutencao).isNotNull();
        assertThat(aliases).isNotNull();

        tiposAtivos.put("k1", List.of("Cadeira"));
        dashboardManutencao.put("k2", "resumo");
        aliases.put("k3", List.of("a@natal.rn.gov.br"));

        listener.onEntityChange(new EntityChangeEvent(new TipoMovel()));
        listener.onEntityChange(new EntityChangeEvent(new ChamadoManutencao()));
        listener.onEntityChange(new EntityChangeEvent(new Alias()));

        assertThat(tiposAtivos.get("k1")).isNull();
        assertThat(dashboardManutencao.get("k2")).isNull();
        assertThat(aliases.get("k3")).isNull();
    }

    @Test
    @DisplayName("Expressões SpEL de cache com ZoneId America/Sao_Paulo e toLowerCase() devem avaliar sem exceção")
    void deveAvaliarExpressoesSpelSemErro() {
        ExpressionParser parser = new SpelExpressionParser();
        StandardEvaluationContext ctx = new StandardEvaluationContext();
        ctx.setVariable("descricao", "  Madeira Maciça  ");
        ctx.setVariable("username", "  pgmnet ");

        String certKey = parser
                .parseExpression("T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).toString()")
                .getValue(ctx, String.class);
        String descKey = parser
                .parseExpression("#descricao != null && !#descricao.isBlank() ? #descricao.trim().toLowerCase() : null")
                .getValue(ctx, String.class);
        String userKey = parser
                .parseExpression("#username.trim()")
                .getValue(ctx, String.class);

        assertThat(certKey).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(descKey).isEqualTo("madeira maciça");
        assertThat(userKey).isEqualTo("pgmnet");
    }

    @Test
    @DisplayName("NormalizedCollectionKeyGenerator deve normalizar listas independentemente de ordem e caixa")
    void keyGeneratorDeveNormalizarColecoes() throws NoSuchMethodException {
        NormalizedCollectionKeyGenerator generator = new NormalizedCollectionKeyGenerator();
        Method dummyMethod = Object.class.getMethod("toString");

        Object keyA = generator.generate(this, dummyMethod, List.of("  SEI ", "pje", "SEI"));
        Object keyB = generator.generate(this, dummyMethod, List.of("PJE", "sei"));

        assertThat(keyA).isEqualTo(keyB);
    }

    @Test
    @DisplayName("Cache AUTH_USER_PRINCIPAL deve invalidar entrada do usuário alterado")
    void deveInvalidarAuthUserPrincipal() {
        CacheInvalidationListener  listener = new CacheInvalidationListener (cacheManager);
        Cache authCache = cacheManager.getCache(CacheNames.AUTH_USER_PRINCIPAL);
        assertThat(authCache).isNotNull();

        authCache.put("maria", "principal-maria");
        Usuario maria = Usuario.builder().id(1).userName("maria").build();

        listener.onEntityChange(new EntityChangeEvent(maria));

        assertThat(authCache.get("maria")).isNull();
    }

    @Test
    @DisplayName("Cache INVENTARIO_FOTO_PATH deve invalidar cirurgicamente apenas o ID alterado")
    void deveInvalidarFotoPathInventarioCirurgicamente() {
        CacheInvalidationListener listener = new CacheInvalidationListener(cacheManager);
        Cache fotoCache = cacheManager.getCache(CacheNames.INVENTARIO_FOTO_PATH);
        assertThat(fotoCache).isNotNull();

        fotoCache.put(10, "inventario/fotos/tombo-10.jpg");
        fotoCache.put(20, "inventario/fotos/tombo-20.jpg");

        Inventario alterado = Inventario.builder().id(10).build();
        listener.onEntityChange(new EntityChangeEvent(alterado));

        assertThat(fotoCache.get(10)).isNull();
        assertThat(fotoCache.get(20)).isNotNull();
    }

    @Test
    @DisplayName("ServidorSseNotificationListener deve emitir evento dominio-changed granular por entidade")
    void deveEmitirDominioChangedGranularViaSse() {
        SseNotificationService sseMock = mock(SseNotificationService.class);
        ServidorSseNotificationListener listener = new ServidorSseNotificationListener(sseMock);

        listener.onEntityChange(new EntityChangeEvent(new Cargo()));
        listener.onEntityChange(new EntityChangeEvent(new Sala()));
        listener.onEntityChange(new EntityChangeEvent(new CategoriaDemanda()));
        listener.onEntityChange(new EntityChangeEvent(new Usuario()));

        verify(sseMock).notifyDominioChanged("cargos");
        verify(sseMock).notifyDominioChanged("salas");
        verify(sseMock).notifyDominioChanged("catalogo-manutencao");
        verify(sseMock).notifyDominioChanged("responsaveis");
    }
}