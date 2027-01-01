package br.gov.rn.natal.cadpgmapi.mapper.generic;

import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.util.List;
import java.util.Set;

public interface BaseMapper<E, Req, Res> {
    @Mapping(target = "id", ignore = true)
    E toEntity(Req dto);

    Res toDto(E entity);

    // O @MappingTarget é essencial para o método de UPDATE do CRUD.
    // Ele pega os dados do DTO e joga numa entidade que já existe,
    // sem precisar criar uma nova instância (o que perderia o ID e o tracking do Hibernate).
    @Mapping(target = "id", ignore = true)
    void updateEntityFromDTO(@MappingTarget E entity, Req dto);

    List<Res> toDtoList(List<E> entities);
    Set<Res> toDtoSet(Set<E> entities);
}
