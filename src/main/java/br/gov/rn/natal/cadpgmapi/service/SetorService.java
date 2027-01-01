package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.SetorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SetorResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Setor;
import br.gov.rn.natal.cadpgmapi.mapper.SetorMapper;
import br.gov.rn.natal.cadpgmapi.repository.SetorRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SetorService extends BaseNameGenericService<Setor, SetorRequestDTO, SetorResponseDTO, Integer> {
    private final SetorRepository setorRepository;

    // Construtor
    public SetorService(
            SetorRepository repository,
            SetorMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.setorRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.SETORES)
    public List<SetorResponseDTO> findAllSelect(){
        return List.copyOf(super.findAllSelect());
    }

    /**
     * ======================
     * Ó REGRA DE NEGÓCIO
     * ======================
     */
    @Override
    protected void beforeCreate(SetorRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Setor",
                dto.nome(),
                setorRepository::existsByNome
        );
    }

    @Override
    protected void beforeUpdate(SetorRequestDTO dto, Setor existingSetor) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Setor",
                existingSetor.getNome(),
                dto.nome(),
                setorRepository::existsByNome
        );
    }
}
