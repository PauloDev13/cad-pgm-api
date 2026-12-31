package br.gov.rn.natal.cadpgmapi.manutencao.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.DashboardManutencaoResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.MetricasTempoProjection;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.ChamadoManutencaoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardManutencaoService {

    private final ChamadoManutencaoRepository chamadoRepository;
    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");

    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.MANUTENCAO_DASHBOARD,
            key = "{'dashboard', #inicioFiltro != null ? " +
                    "#inicioFiltro.toString() : " +
                    "T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).minusMonths(1).toString(), " +
                    "#fimFiltro != null " +
                    "? #fimFiltro.toString() " +
                    ": 'hoje:' + T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).toString()}"
    )
    public DashboardManutencaoResponseDTO gerarDashboard(LocalDate inicioFiltro, LocalDate fimFiltro) {
        LocalDateTime inicio = (inicioFiltro != null)
                ? inicioFiltro.atStartOfDay()
                : LocalDate.now(ZONE_BR).minusMonths(1).atStartOfDay();
        LocalDateTime fim = (fimFiltro != null)
                ? fimFiltro.atTime(23, 59, 59)
                : LocalDateTime.now(ZONE_BR);

        long totalAbertos = chamadoRepository.countTotalNoPeriodo(inicio, fim);
        long totalConcluidos = chamadoRepository.countPorEstadoNoPeriodo(inicio, fim, EstadoChamado.CONCLUIDO);
        long totalCancelados = chamadoRepository.countPorEstadoNoPeriodo(inicio, fim, EstadoChamado.CANCELADO);

        // Agrupamentos
        List<ItemAgrupadoDTO> volumeTipo = chamadoRepository.aggregateVolumePorTipo(inicio, fim);
        List<ItemAgrupadoDTO> volumeCategoria = chamadoRepository.aggregateVolumePorCategoria(inicio, fim);
        List<ItemAgrupadoDTO> volumeEstado = chamadoRepository.aggregateVolumePorEstado(inicio, fim);

        // Substitui findAll() em memória por projeção agregada O(1) no MariaDB
        MetricasTempoProjection metricas = chamadoRepository.calcularMetricasTempoNoPeriodo(inicio, fim);

        long qtdResposta = (metricas != null && metricas.getQtdChamadosTempoResposta() != null)
                ? metricas.getQtdChamadosTempoResposta()
                : 0L;
        Double mediaResposta = (qtdResposta > 0 && metricas != null)
                ? metricas.getMediaRespostaHoras()
                : null;

        long qtdResolucao = (metricas != null && metricas.getQtdChamadosTempoResolucao() != null)
                ? metricas.getQtdChamadosTempoResolucao()
                : 0L;
        Double mediaResolucao = (qtdResolucao > 0 && metricas != null)
                ? metricas.getMediaResolucaoHoras()
                : null;

        return new DashboardManutencaoResponseDTO(
                totalAbertos,
                totalConcluidos,
                totalCancelados,
                mediaResposta,
                qtdResposta,
                mediaResolucao,
                qtdResolucao,
                volumeTipo,
                volumeCategoria,
                volumeEstado
        );
    }
}
