package br.gov.rn.natal.cadpgmapi.inventario.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.inventario.audit.InventarioAuditHelper;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.inventario.dto.request.TipoMovelRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.TipoMovelResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.repository.TipoMovelRepository;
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
public class TipoMovelService {

    private final TipoMovelRepository tipoMovelRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
            key = "{'tipoMovel', #termo, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<TipoMovelResponseDTO> listarPaginado(String termo, Pageable pageable) {
        Page<TipoMovel> pagina = (termo != null && !termo.isBlank())
                ? tipoMovelRepository.findByNomeContainingIgnoreCase(termo.trim(), pageable)
                : tipoMovelRepository.findAll(pageable);

        return pagina.map(this::toResponseDTO);
    }

    @Transactional(readOnly = true)
    @Cacheable(CacheNames.INVENTARIO_TIPOS_ATIVOS)
    public List<TipoMovelResponseDTO> listarAtivos() {
        return tipoMovelRepository.findByAtivoTrueOrderByNomeAsc()
                .stream()
                .map(this::toResponseDTO)
                .toList();
    }

    @Transactional(readOnly = true)
    public TipoMovelResponseDTO buscarPorId(Integer id) {
        return toResponseDTO(obterEntidadePorId(id));
    }

    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Tipo de Móvel")
    public TipoMovelResponseDTO criar(TipoMovelRequestDTO dto) {
        String nomeNormalizado = dto.nome().trim();

        if (tipoMovelRepository.existsByNomeIgnoreCase(nomeNormalizado)) {
            throw new BusinessException("Já existe um Tipo de Bem cadastrado com o nome '" + nomeNormalizado + "'.");
        }

        TipoMovel novo = TipoMovel.builder()
                .nome(nomeNormalizado)
                .descricao(dto.descricao() != null ? dto.descricao().trim() : null)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build();

        TipoMovel salvo = tipoMovelRepository.save(novo);

        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarInclusaoTipoMovel(salvo));

        // Invalida caches de TipoMovel após commit da inserção
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));

        return toResponseDTO(salvo);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Tipo de Móvel")
    public TipoMovelResponseDTO atualizar(Integer id, TipoMovelRequestDTO dto) {
        TipoMovel existente = obterEntidadePorId(id);
        String nomeNormalizado = dto.nome().trim();

        if (tipoMovelRepository.existsByNomeIgnoreCaseAndIdNot(nomeNormalizado, id)) {
            throw new BusinessException("Já existe outro Tipo de Bem cadastrado com o nome '" + nomeNormalizado + "'.");
        }

        // Captura estado anterior antes das mutações
        InventarioAuditHelper.TipoMovelSnapshot antes = InventarioAuditHelper.TipoMovelSnapshot.from(existente);

        // Aplica alterações
        existente.setNome(nomeNormalizado);
        existente.setDescricao(dto.descricao() != null ? dto.descricao().trim() : null);
        if (dto.ativo() != null) {
            existente.setAtivo(dto.ativo());
        }

        TipoMovel salvo = tipoMovelRepository.save(existente);

        // Captura estado posterior e registra diff na auditoria
        InventarioAuditHelper.TipoMovelSnapshot depois = InventarioAuditHelper.TipoMovelSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoTipoMovel(antes, depois));

        // Invalida caches de TipoMovel após commit da atualização
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));

        return toResponseDTO(salvo);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Tipo de Móvel")
    public void alterarStatus(Integer id, boolean ativo) {
        TipoMovel existente = obterEntidadePorId(id);
        InventarioAuditHelper.TipoMovelSnapshot antes = InventarioAuditHelper.TipoMovelSnapshot.from(existente);

        existente.setAtivo(ativo);
        TipoMovel salvo = tipoMovelRepository.save(existente);
        InventarioAuditHelper.TipoMovelSnapshot depois = InventarioAuditHelper.TipoMovelSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoTipoMovel(antes, depois));

        // Invalida caches de TipoMovel após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));
    }

    @Transactional(readOnly = true)
    public TipoMovel obterEntidadePorId(Integer id) {
        return tipoMovelRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de Bem não encontrado para o ID: " + id));
    }

    /**
     * MÉTODOS PRIVADOS
     */
    private TipoMovelResponseDTO toResponseDTO(TipoMovel entity) {
        return new TipoMovelResponseDTO(
                entity.getId(),
                entity.getNome(),
                entity.getDescricao(),
                entity.isAtivo(),
                entity.getDataCriacao(),
                entity.getDataAtualizacao()
        );
    }
}
