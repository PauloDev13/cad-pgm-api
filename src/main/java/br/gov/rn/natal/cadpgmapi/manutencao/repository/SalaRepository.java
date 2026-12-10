package br.gov.rn.natal.cadpgmapi.manutencao.repository;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SalaRepository extends JpaRepository<Sala, Integer>, JpaSpecificationExecutor<Sala> {
    List<Sala> findByAndarAndAtivoTrueOrderByNumeroIdentificacaoAsc(AndarCodigo andar);

    boolean existsByNumeroIdentificacaoIgnoreCaseAndAndar(String numeroIdentificacao, AndarCodigo andar);

    boolean existsByNumeroIdentificacaoIgnoreCaseAndAndarAndIdNot(
            String numeroIdentificacao,
            AndarCodigo andar,
            Integer id
    );
}

