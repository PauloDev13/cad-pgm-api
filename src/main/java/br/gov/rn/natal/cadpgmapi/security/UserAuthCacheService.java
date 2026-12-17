package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.UnauthorizedException;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserAuthCacheService {

    private final UsuarioRepository usuarioRepository;

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUTH_USER_PRINCIPAL, key = "#username.trim()")
    public AuthenticatedUserPrincipal loadPrincipalByUsername(String username) {
        Usuario usuario = usuarioRepository.findByUserName(username)
                .orElseThrow(() -> new UnauthorizedException(
                        "Usuário do token não encontrado na base de dados."));

        return AuthenticatedUserPrincipal.from(usuario);
    }
}
