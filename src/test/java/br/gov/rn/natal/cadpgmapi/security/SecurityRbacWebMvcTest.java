package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.audit.controllers.AuditController;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.MediaStreamingService;
import br.gov.rn.natal.cadpgmapi.audit.services.AuditService;
import br.gov.rn.natal.cadpgmapi.config.SecurityConfig;
import br.gov.rn.natal.cadpgmapi.config.properties.AppFrontendProperties;
import br.gov.rn.natal.cadpgmapi.controller.CargoController;
import br.gov.rn.natal.cadpgmapi.controller.ServidorController;
import br.gov.rn.natal.cadpgmapi.controller.UsuarioController;
import br.gov.rn.natal.cadpgmapi.dto.response.CargoResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ServidorComboDTO;
import br.gov.rn.natal.cadpgmapi.exception.GlobalExceptionHandler;
import br.gov.rn.natal.cadpgmapi.exception.UnauthorizedException;
import br.gov.rn.natal.cadpgmapi.inventario.controller.TipoMovelController;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.TipoMovelResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.service.TipoMovelService;
import br.gov.rn.natal.cadpgmapi.service.CargoService;
import br.gov.rn.natal.cadpgmapi.service.ServidorService;
import br.gov.rn.natal.cadpgmapi.service.UsuarioService;
import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
     Suíte base @WebMvcTest cobrindo RBAC (@PreAuthorize), SecurityFilter
     * (forcePasswordChange e usuário excluído) e respostas JSON padronizadas 401/403.
     */
    @WebMvcTest(controllers = {
            UsuarioController.class,
            AuditController.class,
            ServidorController.class,
            CargoController.class,
            TipoMovelController.class
    })
    @Import({
            SecurityConfig.class,
            SecurityFilter.class,
            CustomAuthenticationEntryPoint.class,
            CustomAccessDeniedHandler.class,
            GlobalExceptionHandler.class
    })
    @TestPropertySource(properties = {
            "app.frontend.urls=http://localhost:4200"
    })

    @EnableConfigurationProperties(AppFrontendProperties.class)
    class SecurityRbacWebMvcTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private TokenService tokenService;

        @MockitoBean
        private UserAuthCacheService userAuthCacheService;

        @MockitoBean
        private UsuarioService usuarioService;

        @MockitoBean
        private AuditService auditService;

        @MockitoBean
        private ServidorService servidorService;

        @MockitoBean
        private MediaStreamingService mediaStreamingService;

        @MockitoBean
        private CargoService cargoService;

        @MockitoBean
        private TipoMovelService tipoMovelService;

        @Test
        @DisplayName("Anônimo deve receber 401 JSON ao acessar rota protegida")
        void anonimoDeveReceber401() throws Exception {
            mockMvc.perform(get("/api/v1/usuarios/servidores-disponiveis"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.detail").isNotEmpty());
        }

        @Test
        @WithMockUser(username = "operador", authorities = { SecurityRoles.MANUTENCAO })
        @DisplayName("Perfil não-admin deve receber 403 ao tentar resetar senha administrativa")
        void naoAdminNaoPodeResetarSenhaAdmin() throws Exception {
            mockMvc.perform(post("/api/v1/usuarios/1/reset-password"))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.detail").isNotEmpty());
        }

        @Test
        @WithMockUser(username = "guest_user", authorities = { SecurityRoles.GUEST })
        @DisplayName("Perfil guest não pode acessar auditoria nem criar cargo")
        void guestBloqueadoEmAuditoriaECriacaoCargo() throws Exception {
            mockMvc.perform(get("/api/v1/auditoria/searchAuditFilter"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/v1/cargos")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Analista\"}"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @WithMockUser(username = "operador", authorities = { SecurityRoles.MANUTENCAO })
        @DisplayName("Qualquer autenticado pode ler combos /select de tabelas auxiliares")
        void autenticadoPodeLerSelectDeCargos() throws Exception {
            when(cargoService.findAllSelect()).thenReturn(List.of(new CargoResponseDTO(1, "Procurador")));

            mockMvc.perform(get("/api/v1/cargos/select"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].nome").value("Procurador"));
        }

        @Test
        @WithMockUser(username = "pgmnet", authorities = { SecurityRoles.ADMIN })
        @DisplayName("Admin consegue acessar rota administrativa de usuários")
        void adminAcessaServidoresDisponiveis() throws Exception {
            when(usuarioService.findServidoresDisponiveis())
                    .thenReturn(List.of(new ServidorComboDTO(10, "Maria (Matrícula: 12345)")));

            mockMvc.perform(get("/api/v1/usuarios/servidores-disponiveis"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(10));
        }

        @Test
        @WithMockUser(username = "daglc", authorities = { SecurityRoles.ADMIN_DAGLC })
        @DisplayName("Perfil admin-daglc pode cadastrar Tipo de Bem no Inventário")
        void adminDaglcPodeCriarTipoMovel() throws Exception {
            when(tipoMovelService.criar(any())).thenReturn(
                    new TipoMovelResponseDTO(1, "Cadeira", "Giratória", true, LocalDateTime.now(), LocalDateTime.now())
            );

            mockMvc.perform(post("/api/v1/inventario/tipos-movel")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nome\":\"Cadeira\",\"descricao\":\"Giratória\",\"ativo\":true}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.nome").value("Cadeira"));
        }

        @Test
        @DisplayName("Usuário com forcePasswordChange=true é bloqueado com 403 no SecurityFilter")
        void usuarioComForcePasswordChangeBloqueadoEmRotasGerais() throws Exception {
            DecodedJWT jwt = mock(DecodedJWT.class);
            Claim forceClaim = mock(Claim.class);
            when(forceClaim.asBoolean()).thenReturn(true);
            when(jwt.getSubject()).thenReturn("joao");
            when(jwt.getClaim("isForcePasswordChange")).thenReturn(forceClaim);
            when(tokenService.validateToken("jwt-force")).thenReturn(jwt);

            AuthenticatedUserPrincipal principal = new AuthenticatedUserPrincipal(
                    2, "joao", "João Silva", true, true,
                    List.of(new SimpleGrantedAuthority(SecurityRoles.ADMIN))
            );
            when(userAuthCacheService.loadPrincipalByUsername("joao")).thenReturn(principal);

            mockMvc.perform(get("/api/v1/cargos/select")
                            .header("Authorization", "Bearer jwt-force"))
                    .andExpect(status().isForbidden())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(403))
                    .andExpect(jsonPath("$.detail").isNotEmpty());
        }

        @Test
        @DisplayName("JWT de usuário excluído da base deve retornar 401 (nunca 500)")
        void jwtDeUsuarioExcluidoRetorna401() throws Exception {
            DecodedJWT jwt = mock(DecodedJWT.class);
            when(jwt.getSubject()).thenReturn("fantasma");
            when(tokenService.validateToken("jwt-ghost")).thenReturn(jwt);
            when(userAuthCacheService.loadPrincipalByUsername("fantasma"))
                    .thenThrow(new UnauthorizedException("Usuário não encontrado."));

            mockMvc.perform(get("/api/v1/cargos/select")
                            .header("Authorization", "Bearer jwt-ghost"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.status").value(401))
                    .andExpect(jsonPath("$.detail").isNotEmpty());
        }
    }
