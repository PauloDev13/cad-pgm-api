package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.StatusRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.StatusResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Status;
import br.gov.rn.natal.cadpgmapi.mapper.StatusMapper;
import br.gov.rn.natal.cadpgmapi.repository.StatusRepository;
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
public class StatusService extends BaseGenericService<Status, StatusRequestDTO, StatusResponseDTO, Integer> {
    private final StatusRepository statusRepository;

    // Construtor
    protected StatusService(
            StatusRepository repository,
            StatusMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.statusRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.STATUS)
    public List<StatusResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    @Transactional(readOnly = true)
    public Page<StatusResponseDTO> findByFilterDescricao(String filter, Pageable pageable) {
        if (filter == null || filter.trim().isEmpty()) {
            return super.findAll(pageable); // Reaproveita o método do BaseGenericService!
        }

        return statusRepository.findByDescricaoContainingIgnoreCase(filter.trim(), pageable)
                .map(mapper::toDto); // Usamos o mapper genérico da classe pai
    }

    /**
     * =======================
     * SÓ REGRA DE NEGÓCIO
     * =======================
     */
    @Override
    protected void beforeCreate(StatusRequestDTO dto) {
        UniquenessValidator.ensureUniqueOnCreate(
                "Status",
                dto.descricao(),
                statusRepository::existsByDescricao
        );
    }

    @Override
    protected void beforeUpdate(StatusRequestDTO dto, Status existingStatus) {
        UniquenessValidator.ensureUniqueOnUpdate(
                "Status",
                existingStatus.getDescricao(),
                dto.descricao(),
                statusRepository::existsByDescricao
        );
    }

}
