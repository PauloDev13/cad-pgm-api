package br.gov.rn.natal.cadpgmapi.manutencao.repository;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.MetricasTempoProjection;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ResumoChamadosResponsavelResponseDTO;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ChamadoManutencaoRepository extends JpaRepository<ChamadoManutencao, Integer>,
        JpaSpecificationExecutor<ChamadoManutencao> {

    @Query("""
        SELECT new br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ResumoChamadosResponsavelResponseDTO(
                    :responsavelId,
                    COUNT(c),
                    COALESCE(SUM(CASE WHEN c.estado = br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado.ATRIBUIDO
                    THEN 1L ELSE 0L END), 0L),
                    COALESCE(SUM(CASE WHEN c.estado = br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado.EM_ATENDIMENTO
                    THEN 1L ELSE 0L END), 0L)
                )
                FROM ChamadoManutencao c
                WHERE c.responsavel.id = :responsavelId
                  AND c.estado IN (:estadosAtivos)
    """)
    ResumoChamadosResponsavelResponseDTO contarResumoAtivosPorResponsavel(
            @Param("responsavelId") Integer responsavelId,
            @Param("estadosAtivos") Collection<EstadoChamado> estadosAtivos
    );

    @EntityGraph(attributePaths = {
            "solicitante", "solicitante.servidor",
            "responsavel", "responsavel.servidor",
            "sala", "categoria", "subcategoria", "tipoServico", "requisicoesEcidade"})
    Optional<ChamadoManutencao> findDetailById(Integer id);

    @EntityGraph(attributePaths = {
            "solicitante",
            "solicitante.servidor",
            "responsavel",
            "responsavel.servidor",
            "sala",
            "categoria",
            "tipoServico"
    })
    Page<ChamadoManutencao> findBySolicitanteId(Integer solicitanteId, Pageable pageable);

    @NonNull
    @Override
    @EntityGraph(attributePaths = {
            "solicitante",
            "solicitante.servidor",
            "responsavel",
            "responsavel.servidor",
            "sala",
            "categoria",
            "tipoServico"
    })
    Page<ChamadoManutencao> findAll(@NonNull Specification<ChamadoManutencao> spec, @NonNull Pageable pageable);

    boolean existsBySalaId(Integer salaId);

//    @Query("SELECT COUNT(c) FROM ChamadoManutencao c WHERE c.criadoEm >= :inicioDoDia")
//    long countChamadosCriadosApos(@Param("inicioDoDia") LocalDateTime inicioDoDia);

    // --- AGREGADOS DO DASHBOARD ---
    @Query("""
        SELECT COUNT(c) FROM ChamadoManutencao c
        WHERE c.criadoEm BETWEEN :inicio AND :fim
    """)
    long countTotalNoPeriodo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT COUNT(c) FROM ChamadoManutencao c
        WHERE c.criadoEm BETWEEN :inicio AND :fim
          AND c.estado = :estado
    """)
    long countPorEstadoNoPeriodo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim,
                                 @Param("estado") EstadoChamado estado);

    @Query("""
        SELECT new br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO(c.tipoServico.nome, COUNT(c))
        FROM ChamadoManutencao c
        WHERE c.criadoEm BETWEEN :inicio AND :fim
        GROUP BY c.tipoServico.nome
        ORDER BY COUNT(c) DESC
    """)
    List<ItemAgrupadoDTO> aggregateVolumePorTipo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT new br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO(c.categoria.nome, COUNT(c))
        FROM ChamadoManutencao c
        WHERE c.criadoEm BETWEEN :inicio AND :fim
        GROUP BY c.categoria.nome
        ORDER BY COUNT(c) DESC
    """)
    List<ItemAgrupadoDTO> aggregateVolumePorCategoria(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
        SELECT new br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO(STR(c.estado), COUNT(c))
        FROM ChamadoManutencao c
        WHERE c.criadoEm BETWEEN :inicio AND :fim
        GROUP BY c.estado
    """)
    List<ItemAgrupadoDTO> aggregateVolumePorEstado(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // Agregação O(1) de tempos médios direto no MariaDB
    // TIMESTAMPDIFF(HOUR, inicio, fim) reproduz exatamente a semântica inteira de Duration.between(inicio, fim).toHours().
    // Quando não há chamados elegíveis no período, AVG(...) retorna NULL e COALESCE(SUM(...), 0) retorna 0.
    @Query(value = """
        SELECT
            AVG(
                CASE
                    WHEN c.atribuido_em IS NOT NULL
                         AND (c.cancelado_em IS NULL OR c.cancelado_em > c.atribuido_em)
                    THEN TIMESTAMPDIFF(HOUR, c.criado_em, c.atribuido_em)
                END
            ) AS mediaRespostaHoras,
            COALESCE(SUM(
                CASE
                    WHEN c.atribuido_em IS NOT NULL
                         AND (c.cancelado_em IS NULL OR c.cancelado_em > c.atribuido_em)
                    THEN 1 ELSE 0
                END
            ), 0) AS qtdChamadosTempoResposta,
            AVG(
                CASE
                    WHEN c.concluido_em IS NOT NULL
                         AND c.estado = 'CONCLUIDO'
                    THEN TIMESTAMPDIFF(HOUR, c.criado_em, c.concluido_em)
                END
            ) AS mediaResolucaoHoras,
            COALESCE(SUM(
                CASE
                    WHEN c.concluido_em IS NOT NULL
                         AND c.estado = 'CONCLUIDO'
                    THEN 1 ELSE 0
                END
            ), 0) AS qtdChamadosTempoResolucao
        FROM chamado_manutencao c
        WHERE c.criado_em BETWEEN :inicio AND :fim
    """, nativeQuery = true)
    MetricasTempoProjection calcularMetricasTempoNoPeriodo(
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim
    );
}
