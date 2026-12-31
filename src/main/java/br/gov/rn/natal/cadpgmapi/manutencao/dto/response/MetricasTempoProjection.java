package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

/**
 * Projeção leve retornada pela agregação nativa no MariaDB
 * para cálculo de tempo médio de resposta e resolução sem carregar entidades em memória.
 */
public interface MetricasTempoProjection {

    Double getMediaRespostaHoras();

    Long getQtdChamadosTempoResposta();

    Double getMediaResolucaoHoras();

    Long getQtdChamadosTempoResolucao();
}
