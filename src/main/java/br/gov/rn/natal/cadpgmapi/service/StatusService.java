package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.StatusRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.StatusResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Status;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.mapper.StatusMapper;
import br.gov.rn.natal.cadpgmapi.repository.StatusRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseGenericService;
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

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'status', 'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<StatusResponseDTO> findAll(Pageable pageable) {
        return super.findAll(pageable);
    }

    // ================================================================
    // MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
    // ================================================================

    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.STATUS)
    public List<StatusResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    // ================================================================
    // SÓ REGRA DE NEGÓCIO, ZERO CÓDIGO DE INFRAESTRUTURA
    // ================================================================
    @Override
    protected void beforeCreate(StatusRequestDTO dto) {
        if (statusRepository.existsByDescricao(dto.descricao().trim())) {
            throw new BusinessException("Já existe um <strong>Status</strong> cadastrado como " +
                    "(<strong>" + dto.descricao() + "</strong>).");
        }
    }

    @Override
    protected void beforeUpdate(StatusRequestDTO dto, Status existingStatus) {
        // Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail
        if (!existingStatus.getDescricao().equalsIgnoreCase(dto.descricao())) {
            if (statusRepository.existsByDescricao(dto.descricao())) {
                throw new BusinessException("Este <strong>Status</strong> (<strong>" + dto.descricao() +
                        "</strong>) já está em uso.");
            }
        }
    }


    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'status', 'filter', #filter != null ? #filter.trim().toLowerCase() : '', " +
                    "#pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<StatusResponseDTO> findByFilterDescricao(String filter, Pageable pageable) {
        if (filter == null || filter.trim().isEmpty()) {
            return super.findAll(pageable); // Reaproveita o método do BaseGenericService!
        }

        return statusRepository.findByDescricaoContainingIgnoreCase(filter.trim(), pageable)
                .map(mapper::toDto); // Usamos o mapper genérico da classe pai
    }
}
