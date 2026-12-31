package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.ForbiddenException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Objects;
import java.util.Optional;

/**
 * Utilitário centralizado para extração do principal autenticado e checagem de authorities.
 */
public final class SecurityContextUtil {

    private SecurityContextUtil() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    public static AuthenticatedUserPrincipal requireAuthenticatedPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated()) {
            throw new ForbiddenException("Usuário não autenticado no contexto de segurança.");
        }

        if (auth.getPrincipal() instanceof AuthenticatedUserPrincipal principal) {
            return principal;
        }

        if (auth.getPrincipal() instanceof Usuario usuario) {
            return AuthenticatedUserPrincipal.from(usuario);
        }

        throw new ForbiddenException("Principal de autenticação inválido.");
    }

    public static Optional<String> getLoggedUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return Optional.empty();
        }
        return Optional.ofNullable(auth.getName());
    }

    public static boolean hasAuthority(String authority) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated() || authority == null) {
            return false;
        }

        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .anyMatch(authority::equalsIgnoreCase);
    }

    public static void requireAuthority(String authority, String errorMessage) {
        if (!hasAuthority(authority)) {
            throw new ForbiddenException(errorMessage);
        }
    }
}
