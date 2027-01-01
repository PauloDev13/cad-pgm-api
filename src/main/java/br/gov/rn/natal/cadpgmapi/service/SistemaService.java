package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.SistemaRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SistemaResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Sistema;
import br.gov.rn.natal.cadpgmapi.mapper.SistemaMapper;
import br.gov.rn.natal.cadpgmapi.repository.SistemaRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SistemaService extends BaseNameGenericService<
        Sistema, SistemaRequestDTO, SistemaResponseDTO, Integer>
{
    private final SistemaRepository sistemaRepository;

    // Construtor
    public SistemaService(
            SistemaRepository repository,
            SistemaMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.sistemaRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.SISTEMAS)
    public List<SistemaResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    /**
     * ======================
     * Ó REGRA DE NEGÓCIO
     * ======================
     */
    @Override
    protected void beforeCreate(SistemaRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Sistema",
                dto.nome(),
                sistemaRepository::existsByNome
        );
    }

    @Override
    protected void beforeUpdate(SistemaRequestDTO dto, Sistema existingSistema) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Sistema",
                existingSistema.getNome(),
                dto.nome(),
                sistemaRepository::existsByNome
        );
    }
}
