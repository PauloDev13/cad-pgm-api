package br.gov.rn.natal.cadpgmapi.inventario.repository;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DescricaoCaracteristicaRepository extends JpaRepository<DescricaoCaracteristica, Integer> {
    List<DescricaoCaracteristica> findByTipoMovelIdAndAtivoTrueOrderByDescricaoAsc(Integer tipoMovelId);

    @Query(
            value = """
                SELECT dc FROM DescricaoCaracteristica dc
                JOIN FETCH dc.tipoMovel tm
                WHERE (:tipoMovelId IS NULL OR tm.id = :tipoMovelId)
                  AND (:descricao IS NULL OR LOWER(dc.descricao) LIKE LOWER(CONCAT('%', :descricao, '%')))
                  AND (:ativo IS NULL OR dc.ativo = :ativo)
                """,
            countQuery = """
                SELECT COUNT(dc) FROM DescricaoCaracteristica dc
                WHERE (:tipoMovelId IS NULL OR dc.tipoMovel.id = :tipoMovelId)
                  AND (:descricao IS NULL OR LOWER(dc.descricao) LIKE LOWER(CONCAT('%', :descricao, '%')))
                  AND (:ativo IS NULL OR dc.ativo = :ativo)
                """
    )
    Page<DescricaoCaracteristica> buscarComFiltros(
            @Param("tipoMovelId") Integer tipoMovelId,
            @Param("descricao") String descricao,
            @Param("ativo") Boolean ativo,
            Pageable pageable
    );

    boolean existsByTipoMovelIdAndDescricaoIgnoreCase(Integer tipoMovelId, String descricao);
    boolean existsByTipoMovelIdAndDescricaoIgnoreCaseAndIdNot(Integer tipoMovelId, String descricao, Integer id);
}
