package br.gov.rn.natal.cadpgmapi.inventario.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.inventario.audit.InventarioAuditHelper;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.inventario.dto.request.DescricaoCaracteristicaRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.DescricaoCaracteristicaResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.repository.DescricaoCaracteristicaRepository;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DescricaoCaracteristicaService {

    private final DescricaoCaracteristicaRepository repository;
    private final TipoMovelService tipoMovelService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO, key = "#tipoMovelId")
    public List<DescricaoCaracteristicaResponseDTO> listarAtivasPorTipo(Integer tipoMovelId) {
        // Valida se o TipoMovel existe
        tipoMovelService.obterEntidadePorId(tipoMovelId);

        return repository.findByTipoMovelIdAndAtivoTrueOrderByDescricaoAsc(tipoMovelId)
                .stream()
                .map(this::toResponseDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
            key = "{#tipoMovelId, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<DescricaoCaracteristicaResponseDTO> listarPaginadoPorTipo(Integer tipoMovelId, Pageable pageable) {
        if (tipoMovelId != null) {
            tipoMovelService.obterEntidadePorId(tipoMovelId);
            return repository.findByTipoMovelId(tipoMovelId, pageable).map(this::toResponseDTO);
        }
        return repository.findAll(pageable).map(this::toResponseDTO);
    }

    @Transactional(readOnly = true)
    public DescricaoCaracteristicaResponseDTO buscarPorId(Integer id) {
        return toResponseDTO(obterEntidadePorId(id));
    }

    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Característica de Móvel")
    public DescricaoCaracteristicaResponseDTO criar(DescricaoCaracteristicaRequestDTO dto) {
        TipoMovel tipo = tipoMovelService.obterEntidadePorId(dto.tipoMovelId());
        String descNormalizada = dto.descricao().trim();

        if (repository.existsByTipoMovelIdAndDescricaoIgnoreCase(tipo.getId(), descNormalizada)) {
            throw new BusinessException("Já existe a descrição '" + descNormalizada +
                    "' cadastrada para este Tipo de Bem.");
        }

        DescricaoCaracteristica nova = DescricaoCaracteristica.builder()
                .tipoMovel(tipo)
                .descricao(descNormalizada)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build();

        DescricaoCaracteristica salva = repository.save(nova);

        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarInclusaoCaracteristica(salva));

        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toResponseDTO(salva);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Característica de Móvel")
    public DescricaoCaracteristicaResponseDTO atualizar(Integer id, DescricaoCaracteristicaRequestDTO dto) {
        DescricaoCaracteristica existente = obterEntidadePorId(id);
        TipoMovel tipo = tipoMovelService.obterEntidadePorId(dto.tipoMovelId());
        String descNormalizada = dto.descricao().trim();

        if (repository.existsByTipoMovelIdAndDescricaoIgnoreCaseAndIdNot(tipo.getId(), descNormalizada, id)) {
            throw new BusinessException("Já existe outra descrição '" + descNormalizada +
                    "' cadastrada para este Tipo de Bem.");
        }

        // 1. Captura estado anterior (incluindo nome do TipoMovel ainda carregado na sessão)
        InventarioAuditHelper.CaracteristicaSnapshot antes = InventarioAuditHelper.CaracteristicaSnapshot.from(existente);

        // 2. Aplica alterações
        existente.setTipoMovel(tipo);
        existente.setDescricao(descNormalizada);
        if (dto.ativo() != null) {
            existente.setAtivo(dto.ativo());
        }

        DescricaoCaracteristica salva = repository.save(existente);

        // 3. Captura estado posterior e registra diff na auditoria
        InventarioAuditHelper.CaracteristicaSnapshot depois = InventarioAuditHelper.CaracteristicaSnapshot.from(salva);
        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoCaracteristica(antes, depois));

        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toResponseDTO(salva);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Característica de Móvel")
    public void alterarStatus(Integer id, boolean ativo) {
        DescricaoCaracteristica existente = obterEntidadePorId(id);

        InventarioAuditHelper.CaracteristicaSnapshot antes = InventarioAuditHelper
                .CaracteristicaSnapshot.from(existente);

        existente.setAtivo(ativo);

        DescricaoCaracteristica salva = repository.save(existente);

        InventarioAuditHelper.CaracteristicaSnapshot depois = InventarioAuditHelper.CaracteristicaSnapshot.from(salva);
        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoCaracteristica(antes, depois));

        eventPublisher.publishEvent(new EntityChangeEvent(salva));
    }

    @Transactional(readOnly = true)
    public DescricaoCaracteristica obterEntidadePorId(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Descrição/Característica não encontrada para o ID: " + id)
                );
    }

    private DescricaoCaracteristicaResponseDTO toResponseDTO(DescricaoCaracteristica entity) {
        return new DescricaoCaracteristicaResponseDTO(
                entity.getId(),
                entity.getTipoMovel().getId(),
                entity.getTipoMovel().getNome(),
                entity.getDescricao(),
                entity.isAtivo(),
                entity.getDataCriacao(),
                entity.getDataAtualizacao()
        );
    }
}
