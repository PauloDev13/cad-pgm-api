package br.gov.rn.natal.cadpgmapi.inventario.repository;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.enums.EstadoConservacao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InventarioRepository extends JpaRepository<Inventario, Integer>, JpaSpecificationExecutor<Inventario> {
    boolean existsByNumeroTombo(String numeroTombo);
    boolean existsByNumeroTomboAndIdNot(String numeroTombo, Integer id);
    Optional<Inventario> findByNumeroTombo(String numeroTombo);
//    boolean existsByTipoMovelId(Integer tipoMovelId);
//    boolean existsByDescricaoCaracteristicaId(Integer descricaoCaracteristicaId);
//    boolean existsBySalaId(Integer salaId);

    @Query("""
        SELECT i FROM Inventario i
        JOIN FETCH i.tipoMovel tm
        JOIN FETCH i.descricaoCaracteristica dc
        JOIN FETCH i.sala s
        WHERE (:termo IS NULL OR LOWER(i.numeroTombo) LIKE LOWER(CONCAT('%', :termo, '%'))
               OR LOWER(i.observacao) LIKE LOWER(CONCAT('%', :termo, '%')))
          AND (:tipoMovelId IS NULL OR tm.id = :tipoMovelId)
          AND (:andar IS NULL OR i.andar = :andar)
          AND (:salaId IS NULL OR s.id = :salaId)
          AND (:estado IS NULL OR i.estadoConservacao = :estado)
          AND (:ativo IS NULL OR i.ativo = :ativo)
    """)
    Page<Inventario> buscarComFiltros(
            @Param("termo") String termo,
            @Param("tipoMovelId") Integer tipoMovelId,
            @Param("andar") AndarCodigo andar,
            @Param("salaId") Integer salaId,
            @Param("estado") EstadoConservacao estado,
            @Param("ativo") Boolean ativo,
            Pageable pageable
    );
}
