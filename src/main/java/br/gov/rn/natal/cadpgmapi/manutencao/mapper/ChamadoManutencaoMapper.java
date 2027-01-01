package br.gov.rn.natal.cadpgmapi.manutencao.mapper;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.HistoricoChamado;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ChamadoDetalheResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ChamadoResumoResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.HistoricoChamadoResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", uses = { RequisicaoEcidadeMapper.class })
public interface ChamadoManutencaoMapper {

    @Mapping(target = "rotuloAndar", source = "andar.rotulo")
    @Mapping(target = "localExibicao", expression = "java(c.getSala() != null ? c.getSala().getNumeroIdentificacao() : c.getLocalDescricao())")
    @Mapping(target = "salaId", source = "sala.id")
    @Mapping(target = "categoriaNome", source = "categoria.nome")
    @Mapping(target = "tipoServicoNome", source = "tipoServico.nome")
    @Mapping(target = "rotuloEstado", source = "estado.rotulo")
    @Mapping(target = "solicitanteNome", source = "solicitante.name")
    @Mapping(target = "responsavelNome", expression = "java(c.getResponsavel() != null ? c.getResponsavel().getName() : \"Não atribuído\")")
    ChamadoResumoResponseDTO toResumoDTO(ChamadoManutencao c);

    @Mapping(target = "rotuloAndar", source = "c.andar.rotulo")
    @Mapping(target = "salaId", source = "c.sala.id")
    @Mapping(target = "salaNome", source = "c.sala.numeroIdentificacao")
    @Mapping(target = "categoriaId", source = "c.categoria.id")
    @Mapping(target = "categoriaNome", source = "c.categoria.nome")
    @Mapping(target = "subcategoriaId", source = "c.subcategoria.id")
    @Mapping(target = "subcategoriaNome", source = "c.subcategoria.nome")
    @Mapping(target = "tipoServicoId", source = "c.tipoServico.id")
    @Mapping(target = "tipoServicoNome", source = "c.tipoServico.nome")
    @Mapping(target = "descricaoProblema", source = "c.descricao")
    @Mapping(target = "rotuloEstado", source = "c.estado.rotulo")
    @Mapping(target = "rotuloPrioridade", source = "c.prioridade.rotulo")
    @Mapping(target = "requisicoesEcidade", source = "c.requisicoesEcidade")
    @Mapping(target = "solicitanteId", source = "c.solicitante.id")
    @Mapping(target = "solicitanteNome", source = "c.solicitante.name")
    @Mapping(target = "responsavelId", source = "c.responsavel.id")
    @Mapping(target = "responsavelNome", source = "c.responsavel.name")
    @Mapping(target = "rotuloTipoExecutor", source = "c.tipoExecutor.rotulo")
    @Mapping(target = "historico", source = "historico")
    ChamadoDetalheResponseDTO toDetalheDTO(ChamadoManutencao c, List<HistoricoChamadoResponseDTO> historico);

    @Mapping(target = "descricaoEvento", source = "evento.descricao")
    @Mapping(target = "responsavelAnteriorNome", source = "responsavelAnterior.name")
    @Mapping(target = "responsavelNovoNome", source = "responsavelNovo.name")
    @Mapping(target = "atorNome", source = "ator.name")
    HistoricoChamadoResponseDTO toHistoricoDTO(HistoricoChamado h);
}
