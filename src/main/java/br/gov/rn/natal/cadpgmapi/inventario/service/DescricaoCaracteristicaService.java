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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DescricaoCaracteristicaService {

    private static final Map<String, String> ALLOWED_SORT_PROPERTIES = Map.of(
            "descricao", "descricao",
            "tipoMovelNome", "tipoMovel.nome",
            "tipoMovel.nome", "tipoMovel.nome"
    );

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "descricao");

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
            key = "{'caracteristicas', #tipoMovelId, #descricao != null && !#descricao.isBlank() ? " +
                    "#descricao.trim().toLowerCase() : null, #ativo, #pageable.pageNumber, " +
                    "#pageable.pageSize, #pageable.sort.toString()}")
    public Page<DescricaoCaracteristicaResponseDTO> listarComFiltros(
            Integer tipoMovelId,
            String descricao,
            Boolean ativo,
            Pageable pageable
    ) {

        if (tipoMovelId != null) {
            tipoMovelService.obterEntidadePorId(tipoMovelId);
        }

        String descricaoLimpa = (descricao != null && !descricao.isBlank())
                ? descricao.trim()
                : null;
        Pageable safePageable = resolverPageableSeguro(pageable);

        return repository.buscarComFiltros(tipoMovelId, descricaoLimpa, ativo, safePageable)
                .map(this::toResponseDTO);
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

        // Invalida caches de CaracteristicaMovel após commit da inserção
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

        // Captura estado anterior (incluindo nome do TipoMovel ainda carregado na sessão)
        InventarioAuditHelper.CaracteristicaSnapshot antes = InventarioAuditHelper.CaracteristicaSnapshot.from(existente);

        // Aplica alterações
        existente.setTipoMovel(tipo);
        existente.setDescricao(descNormalizada);
        if (dto.ativo() != null) {
            existente.setAtivo(dto.ativo());
        }

        DescricaoCaracteristica salva = repository.save(existente);

        // Captura estado posterior e registra diff na auditoria
        InventarioAuditHelper.CaracteristicaSnapshot depois = InventarioAuditHelper.CaracteristicaSnapshot.from(salva);
        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoCaracteristica(antes, depois));

        // Invalida caches de CaracteristicaMovel após commit da atualização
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

        // Invalida caches de TipoMovel após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(salva));
    }

    @Transactional(readOnly = true)
    public DescricaoCaracteristica obterEntidadePorId(Integer id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Descrição/Característica não encontrada para o ID: " + id)
                );
    }

    /**
     * MÉTHODS PRIVADOS
     */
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

    // Não permite mais de 100 registro por paginação
    private Pageable resolverPageableSeguro(Pageable pageable) {
        int page = pageable.isPaged() ? Math.max(pageable.getPageNumber(), 0) : 0;
        int size = pageable.isPaged() ? pageable.getPageSize() : 10;

        if (size < 1 || size > 100) {
            size = 10;
        }

        List<Sort.Order> orders = new ArrayList<>();
        boolean ordenandoPorTipo = false;
        boolean ordenandoPorDescricao = false;

        for (Sort.Order order : pageable.getSort()) {
            String mappedProperty = ALLOWED_SORT_PROPERTIES.get(order.getProperty());

            if (mappedProperty == null) {
                continue;
            }

            orders.add(new Sort.Order(order.getDirection(), mappedProperty));

            if ("tipoMovel.nome".equals(mappedProperty)) {
                ordenandoPorTipo = true;
            } else if ("descricao".equals(mappedProperty)) {
                ordenandoPorDescricao = true;
            }
        }

        if (orders.isEmpty()) {
            return PageRequest.of(page, size, DEFAULT_SORT);
        }

        // Desempate determinístico ao ordenar por Tipo de Bem
        if (ordenandoPorTipo && !ordenandoPorDescricao) {
            orders.add(Sort.Order.asc("descricao"));
        }

        return PageRequest.of(page, size, Sort.by(orders));
    }
}
