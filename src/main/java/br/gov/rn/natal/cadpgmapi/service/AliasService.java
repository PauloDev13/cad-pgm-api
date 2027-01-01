package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.AliasRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.AliasResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Alias;
import br.gov.rn.natal.cadpgmapi.mapper.AliasMapper;
import br.gov.rn.natal.cadpgmapi.repository.AliasRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AliasService extends BaseGenericService<Alias, AliasRequestDTO, AliasResponseDTO, Integer> {
    private final AliasRepository aliasRepository;

    // Construtor
    public AliasService(
            AliasRepository repository,
            AliasMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.aliasRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.ALIASES)
    public List<AliasResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    @Transactional(readOnly = true)
    public Page<AliasResponseDTO> findByFilterEmail(String filter, Pageable pageable) {
        if (filter == null || filter.trim().isEmpty()) {
            return super.findAll(pageable); // Reaproveita o método do BaseGenericService!
        }

        return aliasRepository.findByEmailContainingIgnoreCase(filter.trim(), pageable)
                .map(mapper::toDto); // Usamos o mapper genérico da classe pai
    }

    /**
     * =======================
     * SÓ REGRA DE NEGÓCIO
     * =======================
     */
    @Override
    protected void beforeCreate(AliasRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Alias",
                dto.email(),
                aliasRepository::existsByEmail
        );
    }

    @Override
    protected void beforeUpdate(AliasRequestDTO dto, Alias existingAlias) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Alias",
                existingAlias.getEmail(),
                dto.email(),
                aliasRepository::existsByEmail
        );
    }
}
