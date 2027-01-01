package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.FeriadoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.FeriadoResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Feriado;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.mapper.FeriadoMapper;
import br.gov.rn.natal.cadpgmapi.repository.FeriadoRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import br.gov.rn.natal.cadpgmapi.service.validation.UniquenessValidator;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FeriadoService extends BaseNameGenericService<Feriado, FeriadoRequestDTO, FeriadoResponseDTO, Integer> {

    private final FeriadoRepository feriadoRepository;

    public FeriadoService(
            FeriadoRepository repository,
            FeriadoMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        feriadoRepository = repository;
    }

    /**
     * ================================================================
     * MÉTODOS SOBRESCRITOS EXCLUSIVAMENTE PARA GERENCIAMENTO DO CACHE
     * ================================================================
     */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.FERIADOS, key = "#mes != null ? #mes : 'todos'")
    public List<FeriadoResponseDTO> findAtivos(Integer mes) {
        List<Feriado> feriados;

        if (mes != null) {
            String mesPrefix = String.format("%02d-", mes);
            feriados = feriadoRepository.findAtivosByMes(mesPrefix);
        } else {
            feriados = feriadoRepository.findAllAtivos();
        }
        return mapper.toDtoList(feriados);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.FERIADOS, key = "'select-all'")
    public List<FeriadoResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    /**==================================================
     * ATUALIZAÇÃO ATÔMICA DO CHECKBOX (STATUS ATIVO)
     * ==================================================
     */
    @Transactional
    @Auditable(action = AuditAction.UPDATE)
    public FeriadoResponseDTO toggleStatus(Integer id, Boolean novoStatus) {
        Feriado feriado = feriadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feriado não encontrado para alteração de status"));

        feriado.setAtivo(novoStatus);

        Feriado saved = feriadoRepository.save(feriado);

        // Invalida cache de Feriado após commit no toggle status
        eventPublisher.publishEvent(new EntityChangeEvent(saved));

        return mapper.toDto(saved);
    }

    /**
     * ===========================================================
     * REGRAS DE NEGÓCIO E VALIDAÇÕES (HOOKS DO BASE SERVICE)
     * ===========================================================
     */
    @Override
    protected void beforeCreate(FeriadoRequestDTO dto) {
        UniquenessValidator.ensureUniqueValueOnCreate(
                "Feriado/Ponto Facultativo",
                dto.data(),
                feriadoRepository::existsByData
        );
    }

    @Override
    protected void beforeUpdate(FeriadoRequestDTO dto, Feriado existingFeriado) {
        UniquenessValidator.ensureUniqueValueOnUpdate(
                "Feriado/Ponto Facultativo",
                existingFeriado.getData(),
                dto.data(),
                d -> feriadoRepository.existsByDataAndIdNot(
                        d,
                        existingFeriado.getId()
                )
        );
    }
}
