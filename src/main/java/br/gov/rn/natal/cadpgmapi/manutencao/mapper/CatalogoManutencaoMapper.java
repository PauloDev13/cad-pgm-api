package br.gov.rn.natal.cadpgmapi.manutencao.mapper;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Subcategoria;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.TipoServico;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.CategoriaDemandaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.SubcategoriaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.TipoServicoResponseDTO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface CatalogoManutencaoMapper {
    CategoriaDemandaResponseDTO toCategoriaDTO(CategoriaDemanda entity);

    @Mapping(target = "categoriaId", source = "categoria.id")
    @Mapping(target = "categoriaNome", source = "categoria.nome")
    SubcategoriaResponseDTO toSubcategoriaDTO(Subcategoria entity);

    @Mapping(target = "categoriaId", source = "categoria.id")
    @Mapping(target = "categoriaNome", source = "categoria.nome")
    @Mapping(target = "subcategoriaId", source = "subcategoria.id")
    @Mapping(target = "subcategoriaNome", source = "subcategoria.nome")
    TipoServicoResponseDTO toTipoDTO(TipoServico entity);
}