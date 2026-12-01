package br.gov.rn.natal.cadpgmapi.inventario.repository;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DescricaoCaracteristicaRepository extends JpaRepository<DescricaoCaracteristica, Integer> {
    List<DescricaoCaracteristica> findByTipoMovelIdAndAtivoTrueOrderByDescricaoAsc(Integer tipoMovelId);
    Page<DescricaoCaracteristica> findByTipoMovelId(Integer tipoMovelId, Pageable pageable);
    boolean existsByTipoMovelIdAndDescricaoIgnoreCase(Integer tipoMovelId, String descricao);
    boolean existsByTipoMovelIdAndDescricaoIgnoreCaseAndIdNot(Integer tipoMovelId, String descricao, Integer id);
//    long countByTipoMovelId(Integer tipoMovelId);
}
