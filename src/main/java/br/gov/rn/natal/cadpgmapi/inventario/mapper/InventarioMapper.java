package br.gov.rn.natal.cadpgmapi.inventario.mapper;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.InventarioResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface InventarioMapper {
    @Mapping(target = "tipoMovelId", source = "tipoMovel.id")
    @Mapping(target = "tipoMovelNome", source = "tipoMovel.nome")
    @Mapping(target = "descricaoCaracteristicaId", source = "descricaoCaracteristica.id")
    @Mapping(target = "descricaoCaracteristica", source = "descricaoCaracteristica.descricao")
    @Mapping(target = "andarRotulo", source = "andar.rotulo")
    @Mapping(target = "salaId", source = "sala.id")
    @Mapping(target = "salaNumeroIdentificacao", source = "sala.numeroIdentificacao")
    @Mapping(target = "estadoConservacaoRotulo", source = "estadoConservacao.rotulo")
    @Mapping(target = "possuiFoto", expression = "java(entity.getFotoPath() != null && !entity.getFotoPath().isBlank())")
    InventarioResponseDTO toResponseDTO(Inventario entity);
}
