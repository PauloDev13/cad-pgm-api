package br.gov.rn.natal.cadpgmapi.manutencao.mapper;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.SalaResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SalaMapper {
    @Mapping(target = "rotuloAndar", source = "andar.rotulo")
    SalaResponseDTO toResponseDTO(Sala entity);
}