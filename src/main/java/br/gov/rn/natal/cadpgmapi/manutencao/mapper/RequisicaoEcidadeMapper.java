package br.gov.rn.natal.cadpgmapi.manutencao.mapper;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.RequisicaoEcidade;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.RequisicaoEcidadeResponseDTO;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface RequisicaoEcidadeMapper {

    RequisicaoEcidadeResponseDTO toResponseDTO(RequisicaoEcidade entity);

    List<RequisicaoEcidadeResponseDTO> toResponseDTOList(List<RequisicaoEcidade> entities);
}
