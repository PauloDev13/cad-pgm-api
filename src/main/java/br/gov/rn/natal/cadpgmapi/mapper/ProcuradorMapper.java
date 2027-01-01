package br.gov.rn.natal.cadpgmapi.mapper;

import br.gov.rn.natal.cadpgmapi.dto.request.ProcuradorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Procurador;
import br.gov.rn.natal.cadpgmapi.enums.TipoCertificado;
import br.gov.rn.natal.cadpgmapi.mapper.generic.BaseMapper;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.time.LocalDateTime;

@Mapper(componentModel = "spring")
public interface ProcuradorMapper extends BaseMapper<
        Procurador, ProcuradorRequestDTO, ProcuradorResponseDTO> {

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataExpiracao", expression = "java(calcularExpiracao(dto.tipoCertificado(), dto.dataExpedicao()))")
    Procurador toEntity(ProcuradorRequestDTO dto);

    @Override
    @Mapping(target = "dataExpiracao", expression = "java(resolverExpiracao(entity))")
    ProcuradorResponseDTO toDto(Procurador entity);

    @Override
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "dataExpiracao", expression = "java(calcularExpiracao(dto.tipoCertificado(), dto.dataExpedicao()))")
    void updateEntityFromDTO(@MappingTarget Procurador entity, ProcuradorRequestDTO dto);

    default LocalDateTime calcularExpiracao(TipoCertificado tipoCertificado, LocalDateTime dataExpedicao) {
        return (tipoCertificado != null) ? tipoCertificado.calcularDataExpiracao(dataExpedicao) : null;
    }

    default LocalDateTime resolverExpiracao(Procurador entity) {
        if (entity == null) {
            return null;
        }
        if (entity.getDataExpiracao() != null) {
            return entity.getDataExpiracao();
        }
        return calcularExpiracao(entity.getTipoCertificado(), entity.getDataExpedicao());
    }
}
