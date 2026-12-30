package br.gov.rn.natal.cadpgmapi.repository;

import br.gov.rn.natal.cadpgmapi.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Integer> {

    @EntityGraph(attributePaths = {"usuario", "usuario.servidor", "usuario.permissions"})
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /**
     * Consumo atômico one-time-use: retorna 1 somente para a primeira requisição concorrente
     * que consumir um token válido e ainda não expirado.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE PasswordResetToken t
           SET t.usedAt = :now
         WHERE t.tokenHash = :tokenHash
           AND t.usedAt IS NULL
           AND t.expiresAt > :now
    """)
    int markAsUsedIfValid(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    /**
     * Revoga imediatamente quaisquer links pendentes de recuperação do usuário
     * (chamado ao solicitar novo link, redefinir senha, troca obrigatória ou reset por admin).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE PasswordResetToken t
           SET t.usedAt = :now
         WHERE t.usuario.id = :usuarioId
           AND t.usedAt IS NULL
    """)
    int revokeAllActiveByUsuarioId(@Param("usuarioId") Integer usuarioId, @Param("now") Instant now);
}
