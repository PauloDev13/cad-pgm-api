package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.SistemaRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SistemaResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Sistema;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.mapper.SistemaMapper;
import br.gov.rn.natal.cadpgmapi.repository.SistemaRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    // ================================================================
    // MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
    // ================================================================

    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.SISTEMAS)
    public List<SistemaResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'sistema', 'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<SistemaResponseDTO> findAll(Pageable pageable) {
        return super.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'sistema', 'filter', #filter != null ? #filter.trim().toLowerCase() : '', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<SistemaResponseDTO> findByFilterName(String filter, Pageable pageable) {
        // Chamar repository diretamente se filter vazio evita preocupação com self-invocation de super.findAll
        if (filter == null || filter.trim().isEmpty()) {
            return super.findAll(pageable);
        }
        return super.findByFilterName(filter, pageable);
    }

    // ================================================================
    // SÓ REGRA DE NEGÓCIO, ZERO CÓDIGO DE INFRAESTRUTURA
    // ================================================================
    @Override
    protected void beforeCreate(SistemaRequestDTO dto) {
        if (sistemaRepository.existsByNome(dto.nome().trim())) {
            throw new BusinessException("Já existe um <strong>Sistema</strong> cadastrado como " +
                    "(<strong>" + dto.nome() +"</strong>).");
        }
    }

    @Override
    protected void beforeUpdate(SistemaRequestDTO dto, Sistema existingSistema) {
        // Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail
        if (!existingSistema.getNome().equalsIgnoreCase(dto.nome())) {
            if (sistemaRepository.existsByNome(dto.nome())) {
                throw new BusinessException("Este <strong>Sistema</strong> (<strong>" + dto.nome() +
                        "</strong>) já foi cadastrado");
            }
        }
    }
}
