package br.gov.rn.natal.cadpgmapi.inventario.mapper;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.TipoMovelResponseDTO;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface TipoMovelMapper {
    TipoMovelResponseDTO toResponseDTO(TipoMovel entity);
}
