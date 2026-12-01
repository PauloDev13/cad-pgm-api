package br.gov.rn.natal.cadpgmapi.inventario.repository;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TipoMovelRepository extends JpaRepository<TipoMovel, Integer> {
    boolean existsByNomeIgnoreCase(String nome);
    boolean existsByNomeIgnoreCaseAndIdNot(String nome, Integer id);
    List<TipoMovel> findByAtivoTrueOrderByNomeAsc();
    Page<TipoMovel> findByNomeContainingIgnoreCase(String termo, Pageable pageable);
}