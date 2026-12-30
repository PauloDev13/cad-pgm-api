package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.UnauthorizedException;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class SecurityFilter extends OncePerRequestFilter {
    // Rotas públicas e rotas permitidas durante troca obrigatória de senha
    private static final Set<String> PUBLIC_AUTH_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/auth/validate-reset-token"
    );

    private static final Set<String> PUBLIC_HEALTH_PATHS = Set.of(
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/readiness"
    );

    private static final Set<String> FORCE_PASSWORD_CHANGE_ALLOWED_POST_PATHS = Set.of(
            "/api/v1/auth/force-password-change",
            "/api/v1/auth/logout"
    );

    private final TokenService tokenService;
    private final UserAuthCacheService userAuthCacheService;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        // 1. Pega o token do cabeçalho da requisição
        var token = this.recoverToken(request);

        if (token != null) {
            // 2. Valida o token (se for falso/expirado, o validateToken retorna nulo)
            DecodedJWT decodedJWT = tokenService.validateToken(token);

            if (decodedJWT != null) {
                // 3. Extrai o username (subject) do token já assinado e válido
                String username = decodedJWT.getSubject();

                // Captura UnauthorizedException + bloqueia inativo e forcePasswordChange
                AuthenticatedUserPrincipal principal;

                try {
                    principal = userAuthCacheService.loadPrincipalByUsername(username);
                } catch (UnauthorizedException ex) {
                    SecurityContextHolder.clearContext();

                    if (isPublicEndpoint(request)) {
                        filterChain.doFilter(request, response);
                        return;
                    }
                    authenticationEntryPoint.commence(
                            request,
                            response,
                            new BadCredentialsException("Credencial inválida ou usuário não encontrado.", ex)
                    );
                    return;
                }

                if (!principal.activated()) {
                    SecurityContextHolder.clearContext();

                    if (isPublicEndpoint(request)) {
                        filterChain.doFilter(request, response);
                        return;
                    }

                    authenticationEntryPoint.commence(
                            request,
                            response,
                            new DisabledException("Usuário desativado.")
                    );
                    return;
                }

                // Verifica tanto o estado atual em cache/BD quanto a claim emitida no token:
                // - principal.forcePasswordChange(): bloqueia imediatamente após reset por admin.
                // - claim isForcePasswordChange: impede reutilizar token pré-troca mesmo após concluir a troca.
                boolean mustChangePassword = principal.forcePasswordChange()
                        || Boolean.TRUE.equals(decodedJWT.getClaim("isForcePasswordChange").asBoolean());

                if (mustChangePassword && !isAllowedDuringPasswordChange(request)) {
                    SecurityContextHolder.clearContext();
                    accessDeniedHandler.handle(
                            request,
                            response,
                            new AccessDeniedException(
                                    "Troca de senha obrigatória. Defina uma nova senha antes de acessar outros recursos."
                            )
                    );

                    return;
                }
                // 5. Cria o objeto de autenticação que o Spring Security entende
                // Principal é o snapshot imutável (authentication.getName() continua devolvendo userName
                var authentication = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );

                // 6. Guardamos o JWT nos detalhes — o AuditAspect usa o 'iat' (data de login)
                authentication.setDetails(decodedJWT);

                // 7. Salva a autenticação no contexto do Spring (Libera a catraca!)
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        // 8. Passa a requisição para frente (para o próximo filtro ou para o Controller)
        filterChain.doFilter(request, response);
    }

    /**
     * MÉTODOS AUXILIARES PRIVADOS
     */

    // Helpers de roteamento seguro durante troca obrigatória de senha
    private boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod()) || isPublicEndpoint(request)) {
            return true;
        }
        String path = normalizeRequestPath(request);
        return HttpMethod.POST.matches(request.getMethod())
                && FORCE_PASSWORD_CHANGE_ALLOWED_POST_PATHS.contains(path);
    }

    private boolean isPublicEndpoint(HttpServletRequest request) {
        String path = normalizeRequestPath(request);
        return PUBLIC_AUTH_PATHS.contains(path)
                || PUBLIC_HEALTH_PATHS.contains(path)
                || "/error".equals(path);
    }

    private String normalizeRequestPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }

    // Método auxiliar para extrair o token do cabeçalho Authorization.
    private String recoverToken(HttpServletRequest request) {
        var authHeader = request.getHeader("Authorization");
        if (!StringUtils.hasText(authHeader) || !authHeader.startsWith("Bearer ")) {
            return null;
        }
        // O token vem no formato "Bearer eyJhbGci...", então removemos apenas o prefixo "Bearer "
        return authHeader.substring("Bearer ".length());
    }
}
