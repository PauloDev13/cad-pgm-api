package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.ProcuradorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorSelectDTO;
import br.gov.rn.natal.cadpgmapi.entity.Procurador;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.mapper.ProcuradorMapper;
import br.gov.rn.natal.cadpgmapi.repository.ProcuradorRepository;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseNameGenericService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

@Slf4j
@Service
public class ProcuradorService extends
        BaseNameGenericService<Procurador, ProcuradorRequestDTO, ProcuradorResponseDTO, Integer> {

    private final ProcuradorRepository procuradorRepository;

    // Construtor
    public ProcuradorService(
            ProcuradorRepository repository,
            ProcuradorMapper mapper,
            ApplicationEventPublisher eventPublisher) {
        super(repository, mapper, eventPublisher);
        this.procuradorRepository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'procurador', 'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<ProcuradorResponseDTO> findAll(Pageable pageable) {
        return super.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.AUXILIARES_PAGINADAS,
            key = "{'procurador', 'filter', #filter != null ? #filter.trim().toLowerCase() : '', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<ProcuradorResponseDTO> findByFilterName(String filter, Pageable pageable) {
        // Chamar repository diretamente se filter vazio evita preocupação com self-invocation de super.findAll
        if (filter == null || filter.trim().isEmpty()) {
            return super.findAll(pageable);
        }
        return super.findByFilterName(filter, pageable);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.PROCURADORES) // Uso da constante centralizada em CacheNames.
    public List<ProcuradorSelectDTO> listarProcuradoresSelect() {
        return procuradorRepository.findAllToCombo()
                .stream()
                .toList();
    }

    // Cobre também o endpoint herdado GET /api/v1/procuradores/select (BaseController)
    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.PROCURADORES_FULL)
    public List<ProcuradorResponseDTO> findAllSelect() {
        return List.copyOf(super.findAllSelect());
    }

    // [FASE 1 - F-08] REFATORAÇÃO: Início - Constante de fuso horário institucional
    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");
    /**
     * Retorna a lista de procuradores cujos certificados digitais
     * vencem exatamente daqui a 7 dias a contar da data atual.
     * Inclui a data corrente na chave (yyyy-MM-dd) para evitar que chamadas noturnas
     *  sirvam dados defasados ao CertificadoSchedulerService na virada do dia.
     */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.CERTIFICADOS_A_VENCER,
            key = "T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).toString()")
    public List<ProcuradorResponseDTO> listarCertificadosProximosDoVencimento() {
        LocalDate dataAlvo = LocalDate.now(ZONE_BR).plusDays(7);
        LocalDateTime inicioDia = dataAlvo.atStartOfDay();
        LocalDateTime fimDia = dataAlvo.atTime(LocalTime.MAX);

        return procuradorRepository.findCertificadosExpirandoEntre(inicioDia, fimDia)
                .stream()
                .toList();
    }


    // SÓ REGRA DE NEGÓCIO, ZERO CÓDIGO DE INFRAESTRUTURA
    @Override
    protected void beforeCreate(ProcuradorRequestDTO dto) {
        if (procuradorRepository.existsByNome(dto.nome().trim())) {
            throw new BusinessException("Já existe um <strong>Procurador</strong> cadastrado como " +
                    "(<strong>" + dto.nome() + "</strong>).");
        }
    }

    @Override
    protected void beforeUpdate(ProcuradorRequestDTO dto, Procurador existingProcurador) {
        // Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail
        if (!existingProcurador.getNome().equalsIgnoreCase(dto.nome())) {
            if (procuradorRepository.existsByNome(dto.nome())) {
                throw new BusinessException("Este <strong>Procurador</strong> (<strong>" + dto.nome() +
                        "</strong>) já foi cadastrado");
            }
        }
    }
}
