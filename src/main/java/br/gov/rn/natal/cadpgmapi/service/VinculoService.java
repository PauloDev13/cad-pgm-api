package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.VinculoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.VinculoResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Vinculo;
import br.gov.rn.natal.cadpgmapi.mapper.VinculoMapper;
import br.gov.rn.natal.cadpgmapi.repository.VinculoRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class VinculoService extends BaseNameGenericService<Vinculo, VinculoRequestDTO, VinculoResponseDTO, Integer> {
    private final VinculoRepository vinculoRepository;

    // Construtor
    protected VinculoService(
            VinculoRepository repository,
            VinculoMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.vinculoRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.VINCULOS)
    public List<VinculoResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    /**
     * ======================
     * Ó REGRA DE NEGÓCIO
     * ======================
     */
    @Override
    protected void beforeCreate(VinculoRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Vínculo",
                dto.nome(),
                vinculoRepository::existsByNome
        );
    }

    @Override
    protected void beforeUpdate(VinculoRequestDTO dto, Vinculo existingVinculo) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Vínculo",
                existingVinculo.getNome(),
                dto.nome(),
                vinculoRepository::existsByNome)
        ;
    }
}
