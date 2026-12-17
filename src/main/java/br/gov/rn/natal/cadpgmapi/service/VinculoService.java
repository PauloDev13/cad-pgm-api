package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.VinculoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.VinculoResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Vinculo;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.mapper.VinculoMapper;
import br.gov.rn.natal.cadpgmapi.repository.VinculoRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    // ================================================================
    // MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
    // ================================================================

    // CACHE DA LISTA DE DROPDOWNS (Sobrescrevendo o método avô)
    @Override
    @Cacheable(value = CacheNames.VINCULOS)
    public List<VinculoResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'vinculo', 'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<VinculoResponseDTO> findAll(Pageable pageable) {
        return super.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'vinculo', 'filter', #filter != null ? #filter.trim().toLowerCase() : '', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<VinculoResponseDTO> findByFilterName(String filter, Pageable pageable) {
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
    protected void beforeCreate(VinculoRequestDTO dto) {
        if (vinculoRepository.existsByNome(dto.nome().trim())) {
            throw new BusinessException("Já existe um <strong>Vínculo</strong> cadastrado como " +
                    "(<strong>" + dto.nome() + "</strong>).");
        }
    }

    @Override
    protected void beforeUpdate(VinculoRequestDTO dto, Vinculo existingVinculo) {
        // Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail
        if (!existingVinculo.getNome().equalsIgnoreCase(dto.nome())) {
            if (vinculoRepository.existsByNome(dto.nome())) {
                throw new BusinessException("Este <strong>Vínculo</strong> (<strong>" + dto.nome() +
                        "</strong>) já está em uso.");
            }
        }
    }
}
