package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.CargoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.CargoResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Cargo;
import br.gov.rn.natal.cadpgmapi.mapper.CargoMapper;
import br.gov.rn.natal.cadpgmapi.repository.CargoRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;


import java.util.List;

@Service
public class CargoService extends BaseNameGenericService<Cargo, CargoRequestDTO, CargoResponseDTO, Integer> {
    private final CargoRepository cargoRepository;

    // Construtor
    public CargoService(
            CargoRepository repository,
            CargoMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.cargoRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.CARGOS)
    public List<CargoResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    /**
     * =======================
     * SÓ REGRA DE NEGÓCIO
     * =======================
     */
    @Override
    protected void beforeCreate(CargoRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Cargo",
                dto.nome(),
                cargoRepository::existsByNome
        );
    }

    @Override
    protected void beforeUpdate(CargoRequestDTO dto, Cargo existingCargo) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Cargo",
                existingCargo.getNome(),
                dto.nome(),
                cargoRepository::existsByNome
        );
    }
}
