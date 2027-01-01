package br.gov.rn.natal.cadpgmapi.inventario.mapper;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.DescricaoCaracteristicaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface DescricaoCaracteristicaMapper {
    @Mapping(target = "tipoMovelId", source = "tipoMovel.id")
    @Mapping(target = "tipoMovelNome", source = "tipoMovel.nome")
    DescricaoCaracteristicaResponseDTO toResponseDTO(DescricaoCaracteristica entity);
}
