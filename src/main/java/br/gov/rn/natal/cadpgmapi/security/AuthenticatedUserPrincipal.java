package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public record AuthenticatedUserPrincipal(
        Integer id,
        String userName,
        String displayName,
        boolean activated,
        boolean forcePasswordChange, // Espelha force_password_change no snapshot imutável em cache
        List<SimpleGrantedAuthority> authorities
) implements UserDetails {

    public static AuthenticatedUserPrincipal from(Usuario usuario) {
        List<SimpleGrantedAuthority> auths = (usuario.getPermissions() == null)
                ? List.of()
                : usuario.getPermissions().stream()
                .map(SimpleGrantedAuthority::new)
                .toList();

        return new AuthenticatedUserPrincipal(
                usuario.getId(),
                usuario.getUsername(),
                usuario.getName(),
                usuario.isActivated(),
                usuario.isForcePasswordChange(),
                auths
        );
    }

    @NotNull
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return null; // Nunca expõe nem armazena hash de senha no cache de filtro JWT
    }

    @NotNull
    @Override
    public String getUsername() {
        return userName;
    }

    @Override
    public boolean isEnabled() {
        return activated;
    }
}
