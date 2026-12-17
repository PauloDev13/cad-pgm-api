package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.SetorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SetorResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Setor;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.mapper.SetorMapper;
import br.gov.rn.natal.cadpgmapi.repository.SetorRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    // ================================================================
    // MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
    // ================================================================

    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.SETORES)
    public List<SetorResponseDTO> findAllSelect(){
        return List.copyOf(super.findAllSelect());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'setor', 'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<SetorResponseDTO> findAll(Pageable pageable) {
        return super.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'setor', 'filter', #filter != null ? #filter.trim().toLowerCase() : '', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<SetorResponseDTO> findByFilterName(String filter, Pageable pageable) {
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
    protected void beforeCreate(SetorRequestDTO dto) {
        if (setorRepository.existsByNome(dto.nome().trim())) {
            throw new BusinessException("Já existe um <strong>Setor</strong> cadastrado como " +
                    "(<strong>" + dto.nome() +"</strong>).");
        }
    }

    @Override
    protected void beforeUpdate(SetorRequestDTO dto, Setor existingSetor) {
        // Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail
        if (!existingSetor.getNome().equalsIgnoreCase(dto.nome())) {
            if (setorRepository.existsByNome(dto.nome())) {
                throw new BusinessException("Este <strong>Setor</strong> (<strong>" + dto.nome() +
                        "</strong>) já foi cadastrado");
            }
        }
    }
}
