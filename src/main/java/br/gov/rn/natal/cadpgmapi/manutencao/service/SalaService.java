package br.gov.rn.natal.cadpgmapi.manutencao.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.inventario.repository.InventarioRepository;
import br.gov.rn.natal.cadpgmapi.manutencao.audit.SalaAuditHelper;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.SalaRequestDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.SalaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.ChamadoManutencaoRepository;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.SalaRepository;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SalaService {

    private final SalaRepository salaRepository;
    private final ChamadoManutencaoRepository chamadoManutencaoRepository;
    private final InventarioRepository inventarioRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_SALAS_PAGINADAS,
            key = "{'sala', #nome != null ? #nome.trim().toLowerCase() : '', " +
                    "#andar, #ativo, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<SalaResponseDTO> listarPaginado(
            String nome,
            AndarCodigo andar,
            Boolean ativo,
            Pageable pageable
    ) {
        String nomeLimpo = (nome != null && !nome.isBlank()) ? nome.trim().toLowerCase() : null;

        Specification<Sala> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (nomeLimpo != null) {
                predicates.add(cb.like(cb.lower(root.get("numeroIdentificacao")), "%" + nomeLimpo + "%"));
            }
            if (andar != null) {
                predicates.add(cb.equal(root.get("andar"), andar));
            }
            if (ativo != null) {
                predicates.add(cb.equal(root.get("ativo"), ativo));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return salaRepository.findAll(spec, pageable).map(this::toResponseDTO);
    }

    @Transactional(readOnly = true)
    public SalaResponseDTO buscarPorId(Integer id) {
        return toResponseDTO(obterEntidadePorId(id));
    }

    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Sala")
    public SalaResponseDTO criar(SalaRequestDTO dto) {
        String identificacaoNormalizada = dto.numeroIdentificacao().trim();
        String descricaoNormalizada = normalizarTextoOpcional(dto.descricao());

        if (salaRepository.existsByNumeroIdentificacaoIgnoreCaseAndAndar(identificacaoNormalizada, dto.andar())) {
            throw new BusinessException(String.format(
                    "Já existe uma sala cadastrada com a identificação '%s' no %s.",
                    identificacaoNormalizada,
                    dto.andar().getRotulo()
            ));
        }

        Sala nova = Sala.builder()
                .numeroIdentificacao(identificacaoNormalizada)
                .andar(dto.andar())
                .descricao(descricaoNormalizada)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build();

        Sala salva = salaRepository.save(nova);

        AuditContextHolder.setFriendlyId(salva.getNumeroIdentificacao());
        AuditContextHolder.setLogDetalhes(SalaAuditHelper.formatarInclusao(salva));

        // Invalida caches de Sala após commit de inserção
        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toResponseDTO(salva);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Sala")
    public SalaResponseDTO atualizar(Integer id, SalaRequestDTO dto) {
        Sala existente = obterEntidadePorId(id);
        String identificacaoNormalizada = dto.numeroIdentificacao().trim();
        String descricaoNormalizada = normalizarTextoOpcional(dto.descricao());

        if (existente.getAndar() != dto.andar() && possuiVinculos(id)) {
            throw new BusinessException(String.format(
                    "Não é possível alterar o andar da sala '%s' pois ela já possui chamados de manutenção " +
                            "ou itens de inventário vinculados.",
                    existente.getNumeroIdentificacao()
            ));
        }

        if (salaRepository.existsByNumeroIdentificacaoIgnoreCaseAndAndarAndIdNot(
                identificacaoNormalizada, dto.andar(), id)) {
            throw new BusinessException(String.format(
                    "Já existe outra sala cadastrada com a identificação '%s' no %s.",
                    identificacaoNormalizada,
                    dto.andar().getRotulo()
            ));
        }

        SalaAuditHelper.SalaSnapshot antes = SalaAuditHelper.SalaSnapshot.from(existente);

        existente.setNumeroIdentificacao(identificacaoNormalizada);
        existente.setAndar(dto.andar());
        existente.setDescricao(descricaoNormalizada);
        if (dto.ativo() != null) {
            existente.setAtivo(dto.ativo());
        }

        Sala salva = salaRepository.save(existente);

        SalaAuditHelper.SalaSnapshot depois = SalaAuditHelper.SalaSnapshot.from(salva);
        AuditContextHolder.setFriendlyId(salva.getNumeroIdentificacao());
        AuditContextHolder.setLogDetalhes(SalaAuditHelper.formatarAtualizacao(antes, depois));

        // Invalida caches de Sala após commit de atualização
        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toResponseDTO(salva);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Sala")
    public void alterarStatus(Integer id, boolean ativo) {
        Sala existente = obterEntidadePorId(id);
        boolean statusAnterior = existente.isAtivo();

        if (statusAnterior == ativo) {
            AuditContextHolder.setFriendlyId(existente.getNumeroIdentificacao());
            AuditContextHolder.setLogDetalhes(
                    SalaAuditHelper.formatarAlteracaoStatus(existente, statusAnterior, ativo)
            );
            return;
        }

        existente.setAtivo(ativo);
        Sala salva = salaRepository.save(existente);

        AuditContextHolder.setFriendlyId(salva.getNumeroIdentificacao());
        AuditContextHolder.setLogDetalhes(
                SalaAuditHelper.formatarAlteracaoStatus(salva, statusAnterior, ativo)
        );

        // Invalida caches de Sala após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(salva));
    }

    @Transactional
    @Auditable(action = AuditAction.DELETE, entity = "Sala")
    public void excluir(Integer id) {
        Sala existente = obterEntidadePorId(id);

        boolean vinculadaChamados = chamadoManutencaoRepository.existsBySalaId(id);
        boolean vinculadaInventario = inventarioRepository.existsBySalaId(id);

        if (vinculadaChamados || vinculadaInventario) {
            List<String> origens = new ArrayList<>();
            if (vinculadaChamados) origens.add("chamados de manutenção");
            if (vinculadaInventario) origens.add("itens de inventário");

            throw new BusinessException(String.format(
                    "Não é possível excluir a sala '%s' pois ela está vinculada a %s. Utilize a inativação.",
                    existente.getNumeroIdentificacao(),
                    String.join(" e ", origens)
            ));

        }

        AuditContextHolder.setFriendlyId(existente.getNumeroIdentificacao());
        AuditContextHolder.setLogDetalhes(SalaAuditHelper.formatarExclusao(existente));

        salaRepository.delete(existente);
        salaRepository.flush();

        // Invalida caches de Categoria após commit de exclusão
        eventPublisher.publishEvent(new EntityChangeEvent(existente));
    }

    @Transactional(readOnly = true)
    public Sala obterEntidadePorId(Integer id) {
        return salaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Sala não encontrada para o ID: " + id));
    }

    /**
     * MÉTODOS PRIVADOS
     */

    private boolean possuiVinculos(Integer salaId) {
        return chamadoManutencaoRepository.existsBySalaId(salaId)
                || inventarioRepository.existsBySalaId(salaId);
    }

    private String normalizarTextoOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        return valor.trim();
    }

    private SalaResponseDTO toResponseDTO(Sala sala) {
        return new SalaResponseDTO(
                sala.getId(),
                sala.getNumeroIdentificacao(),
                sala.getAndar(),
                sala.getAndar().getRotulo(),
                sala.getDescricao(),
                sala.isAtivo()
        );
    }
}
