package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.controller.CargoController;
import br.gov.rn.natal.cadpgmapi.controller.UsuarioController;
import br.gov.rn.natal.cadpgmapi.dto.response.CargoResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ServidorComboDTO;
import br.gov.rn.natal.cadpgmapi.exception.GlobalExceptionHandler;
import br.gov.rn.natal.cadpgmapi.manutencao.controller.LocalizacaoController;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.AndarResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.service.LocalizacaoService;
import br.gov.rn.natal.cadpgmapi.security.*;
import br.gov.rn.natal.cadpgmapi.service.CargoService;
import br.gov.rn.natal.cadpgmapi.service.UsuarioService;
import br.gov.rn.natal.cadpgmapi.config.properties.AppFrontendProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Valida a política seletiva de Cache HTTP (HttpCachePolicy + SelectiveHttpCacheAdvice + EtagConfig):
 * - Catálogos/selects sem PII: Cache-Control: no-cache, private + ETag -> 304 Not Modified no If-None-Match.
 * - Enums estáticos sem PII: Cache-Control: max-age=86400, private + ETag.
 * - Rotas sensíveis/PII: mantêm Cache-Control: no-store e NÃO recebem ETag (zero overhead de heap/MD5).
 */
@WebMvcTest(controllers = {
        CargoController.class,
        LocalizacaoController.class,
        UsuarioController.class
})
@Import({
        SecurityConfig.class,
        SecurityFilter.class,
        CustomAuthenticationEntryPoint.class,
        CustomAccessDeniedHandler.class,
        GlobalExceptionHandler.class,
        EtagConfig.class,
        SelectiveHttpCacheAdvice.class
})
@TestPropertySource(properties = {
        "app.frontend.urls=http://localhost:4200"
})
@EnableConfigurationProperties(AppFrontendProperties.class)
class HttpCachePolicyAndEtagTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TokenService tokenService;

    @MockitoBean
    private UserAuthCacheService userAuthCacheService;

    @MockitoBean
    private CargoService cargoService;

    @MockitoBean
    private LocalizacaoService localizacaoService;

    @MockitoBean
    private UsuarioService usuarioService;

    @Test
    @WithMockUser(username = "operador", authorities = { SecurityRoles.MANUTENCAO })
    @DisplayName("GET /api/v1/cargos/select deve emitir Cache-Control private, no-cache + ETag e responder 304 no If-None-Match")
    void catalogoSelectDeveRetornar304ComIfNoneMatch() throws Exception {
        when(cargoService.findAllSelect()).thenReturn(List.of(new CargoResponseDTO(1, "Procurador")));

        MvcResult firstResponse = mockMvc.perform(get("/api/v1/cargos/select"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, not(containsString("no-store"))))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();

        String etag = firstResponse.getResponse().getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();

        mockMvc.perform(get("/api/v1/cargos/select").header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified())
                .andExpect(content().string(""));
    }

    @Test
    @WithMockUser(username = "operador", authorities = { SecurityRoles.MANUTENCAO })
    @DisplayName("GET /api/v1/manutencao/andares (enum estático) deve emitir Cache-Control max-age=86400, private")
    void enumEstaticoDeveEmitirMaxAge24h() throws Exception {
        when(localizacaoService.listarAndares())
                .thenReturn(List.of(new AndarResponseDTO(AndarCodigo.TERREO, "Térreo")));

        mockMvc.perform(get("/api/v1/manutencao/andares"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("max-age=86400")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("private")))
                .andExpect(header().exists(HttpHeaders.ETAG));
    }

    @Test
    @WithMockUser(username = "pgmnet", authorities = { SecurityRoles.ADMIN })
    @DisplayName("Rota administrativa/PII deve manter Cache-Control no-store e NÃO gerar ETag")
    void rotaPiiDeveManterNoStoreESemEtag() throws Exception {
        when(usuarioService.findServidoresDisponiveis())
                .thenReturn(List.of(new ServidorComboDTO(10, "Maria (Matrícula: 12345)")));

        mockMvc.perform(get("/api/v1/usuarios/servidores-disponiveis"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().doesNotExist(HttpHeaders.ETAG));
    }

    @Test
    @DisplayName("HttpCachePolicy deve reconhecer rotas parametrizadas de catálogos ativos e rejeitar rotas dinâmicas/PII")
    void policyDeveClassificarRotasCorretamente() {
        var reqCatalogoParam = new org.springframework.mock.web.MockHttpServletRequest(
                "GET", "/api/v1/manutencao/categorias/5/subcategorias-ativas");
        var reqCaracteristicas = new org.springframework.mock.web.MockHttpServletRequest(
                "GET", "/api/v1/inventario/caracteristicas/por-tipo/12/ativas");
        var reqEnum = new org.springframework.mock.web.MockHttpServletRequest(
                "GET", "/api/v1/inventario/itens/estados-conservacao");
        var reqServidores = new org.springframework.mock.web.MockHttpServletRequest(
                "GET", "/api/v1/servidores/searchFilter");
        var reqFoto = new org.springframework.mock.web.MockHttpServletRequest(
                "GET", "/api/v1/inventario/itens/10/foto");
        var reqPost = new org.springframework.mock.web.MockHttpServletRequest(
                "POST", "/api/v1/cargos/select");

        assertThat(HttpCachePolicy.isRevalidatableCatalogGet(reqCatalogoParam)).isTrue();
        assertThat(HttpCachePolicy.isRevalidatableCatalogGet(reqCaracteristicas)).isTrue();
        assertThat(HttpCachePolicy.isStaticEnumGet(reqEnum)).isTrue();
        assertThat(HttpCachePolicy.shouldApplyShallowEtag(reqServidores)).isFalse();
        assertThat(HttpCachePolicy.shouldApplyShallowEtag(reqFoto)).isFalse();
        assertThat(HttpCachePolicy.shouldApplyShallowEtag(reqPost)).isFalse();
    }
}
