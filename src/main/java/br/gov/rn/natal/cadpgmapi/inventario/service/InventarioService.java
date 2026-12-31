package br.gov.rn.natal.cadpgmapi.inventario.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.inventario.audit.InventarioAuditHelper;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;
import br.gov.rn.natal.cadpgmapi.inventario.domain.enums.EstadoConservacao;
import br.gov.rn.natal.cadpgmapi.inventario.dto.request.InventarioRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.EstadoConservacaoResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.InventarioResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.repository.InventarioRepository;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.DocumentoStorageService;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.SalaRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventarioService {

    private final InventarioRepository inventarioRepository;
    private final TipoMovelService tipoMovelService;
    private final DescricaoCaracteristicaService descricaoService;
    private final SalaRepository salaRepository;
    private final DocumentoStorageService storageService;
    private final TransactionTemplate transactionTemplate;

    // ==========================================
    //           CONSULTAS & FILTROS
    // ==========================================

    @Transactional(readOnly = true)
    public Page<InventarioResponseDTO> listarComFiltros(
            String termo,
            Integer tipoMovelId,
            AndarCodigo andar,
            Integer salaId,
            EstadoConservacao estado,
            Boolean ativo,
            Pageable pageable
    ) {
        String termoLimpo = (termo != null && !termo.isBlank()) ? termo.trim() : null;
        return inventarioRepository.buscarComFiltros(termoLimpo, tipoMovelId, andar, salaId, estado, ativo, pageable)
                .map(this::toResponseDTO);
    }

    @Transactional(readOnly = true)
    public InventarioResponseDTO buscarPorId(Integer id) {
        return toResponseDTO(obterEntidadePorId(id));
    }

    @Transactional(readOnly = true)
    public InventarioResponseDTO buscarPorTombo(String numeroTombo) {
        return inventarioRepository.findByNumeroTombo(numeroTombo.trim())
                .map(this::toResponseDTO)
                .orElseThrow(() -> new ResourceNotFoundException("Bem não encontrado para o tombamento: " + numeroTombo));
    }

    @Transactional(readOnly = true)
    public List<EstadoConservacaoResponseDTO> listarEstadosConservacao() {
        return Arrays.stream(EstadoConservacao.values())
                .map(e -> new EstadoConservacaoResponseDTO(e.name(), e.getRotulo()))
                .toList();
    }

    // ==========================================
    //           CADASTRO & ATUALIZAÇÃO
    // ==========================================

    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Inventário de Mobiliário")
    public InventarioResponseDTO criar(InventarioRequestDTO dto) {
        String tomboFormatado = dto.numeroTombo().trim();

        // 1. Unicidade de Tombamento
        if (inventarioRepository.existsByNumeroTombo(tomboFormatado)) {
            throw new BusinessException("Já existe um bem cadastrado com o número de tombamento '" + tomboFormatado + "'.");
        }

        // 2. Carrega Entidades Relacionadas
        TipoMovel tipo = tipoMovelService.obterEntidadePorId(dto.tipoMovelId());
        DescricaoCaracteristica desc = descricaoService.obterEntidadePorId(dto.descricaoCaracteristicaId());
        Sala sala = obterSalaPorId(dto.salaId());

        // 3. REGRA DE OURO: Validação de Consistência Relacional (Tipo x Descrição)
        validarConsistenciaTipoEDescricao(tipo, desc);

        // 4. REGRA DE LOCALIZAÇÃO: Validação de Sala x Andar
        validarConsistenciaSalaEAndar(sala, dto.andar());

        Inventario novo = Inventario.builder()
                .numeroTombo(tomboFormatado)
                .tipoMovel(tipo)
                .descricaoCaracteristica(desc)
                .andar(dto.andar())
                .sala(sala)
                .estadoConservacao(dto.estadoConservacao())
                .observacao(dto.observacao() != null ? dto.observacao().trim() : null)
                .ativo(true)
                .build();

        Inventario salvo = inventarioRepository.save(novo);

        // Auditoria: usa o número do tombo como ID amigável
        AuditContextHolder.setFriendlyId(salvo.getNumeroTombo());
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarInclusaoInventario(salvo));

        return toResponseDTO(salvo);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public InventarioResponseDTO atualizar(Integer id, InventarioRequestDTO dto) {
        Inventario existente = obterEntidadePorId(id);
        String tomboFormatado = dto.numeroTombo().trim();

        // 1. Unicidade de Tombamento
        if (inventarioRepository.existsByNumeroTomboAndIdNot(tomboFormatado, id)) {
            throw new BusinessException("Já existe outro bem cadastrado com o número de tombamento '" + tomboFormatado + "'.");
        }

        // 2. Carrega Entidades Relacionadas
        TipoMovel tipo = tipoMovelService.obterEntidadePorId(dto.tipoMovelId());
        DescricaoCaracteristica desc = descricaoService.obterEntidadePorId(dto.descricaoCaracteristicaId());
        Sala sala = obterSalaPorId(dto.salaId());

        // 3. REGRA DE OURO: Validação de Consistência Relacional (Tipo x Descrição)
        validarConsistenciaTipoEDescricao(tipo, desc);

        // 4. REGRA DE LOCALIZAÇÃO: Validação de Sala x Andar
        validarConsistenciaSalaEAndar(sala, dto.andar());

        // 5. Captura Snapshot Anterior (com associações LAZY já resolvidas antes dos setters)
        InventarioAuditHelper.InventarioSnapshot antes = InventarioAuditHelper.InventarioSnapshot.from(existente);

        // 6. Aplica alterações
        existente.setNumeroTombo(tomboFormatado);
        existente.setTipoMovel(tipo);
        existente.setDescricaoCaracteristica(desc);
        existente.setAndar(dto.andar());
        existente.setSala(sala);
        existente.setEstadoConservacao(dto.estadoConservacao());
        existente.setObservacao(dto.observacao() != null ? dto.observacao().trim() : null);

        Inventario salvo = inventarioRepository.save(existente);

        // 7. Captura Snapshot Posterior e registra Diff na auditoria
        InventarioAuditHelper.InventarioSnapshot depois = InventarioAuditHelper.InventarioSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(salvo.getNumeroTombo());
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoInventario(antes, depois));

        return toResponseDTO(salvo);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void alterarStatus(Integer id, boolean ativo) {
        Inventario item = obterEntidadePorId(id);
        InventarioAuditHelper.InventarioSnapshot antes = InventarioAuditHelper.InventarioSnapshot.from(item);

        item.setAtivo(ativo);
        Inventario salvo = inventarioRepository.save(item);

        InventarioAuditHelper.InventarioSnapshot depois = InventarioAuditHelper.InventarioSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(salvo.getNumeroTombo());
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoInventario(antes, depois));
    }

    // ==========================================
    //           GESTÃO DE FOTOS NO MinIO
    // ==========================================

    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void uploadFoto(Integer id, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        // Valida Magic Numbers antes de abrir conexão com o banco
        String formatoImagem = detectarFormatoImagem(file);

        // Transação curta de leitura: valida existência e captura tombo e foto anterior
        record ItemFotoSnapshot(String numeroTombo, String fotoAnterior) {}

        ItemFotoSnapshot snapshot = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            Inventario item = obterEntidadePorId(id);
            return new ItemFotoSnapshot(item.getNumeroTombo(), item.getFotoPath());
        });

        // Monta path único e executa UPLOAD NO MinIO PRIMEIRO (foto anterior permanece intacta se falhar!)
        assert snapshot != null;
        String objectName = String.format("inventario/fotos/%s-%s.%s",
                snapshot.numeroTombo().replaceAll("[^a-zA-Z0-9_-]", "_"),
                UUID.randomUUID().toString().substring(0, 8),
                formatoImagem);
        storageService.upload(file, objectName);

        // 4. Transação curta de escrita no banco + compensação MinIO se o commit falhar
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Inventario item = obterEntidadePorId(id);
                item.setFotoPath(objectName);
                inventarioRepository.save(item);
            });
        } catch (RuntimeException ex) {
            try {
                storageService.remove(objectName);
            } catch (Exception cleanupEx) {
                log.warn("Falha ao remover objeto órfão '{}' do MinIO após rollback no item {}: {}",
                        objectName, id, cleanupEx.getMessage());
            }
            throw ex;
        }

        // Remove a foto anterior do MinIO SOMENTE após o novo path estar confirmado no banco
        String fotoAnterior = snapshot.fotoAnterior();
        if (fotoAnterior != null && !fotoAnterior.isBlank() && !fotoAnterior.equals(objectName)) {
            try {
                storageService.remove(fotoAnterior);
            } catch (Exception cleanupEx) {
                log.warn("Não foi possível remover foto antiga '{}' do item {} no MinIO: {}",
                        fotoAnterior, id, cleanupEx.getMessage());
            }
        }

        // Registra detalhes para auditoria (@Auditable)
        AuditContextHolder.setFriendlyId(snapshot.numeroTombo());
        AuditContextHolder.setLogDetalhes(String.format(
                "ATUALIZAÇÃO DE FOTO: %s foto do bem '%s'. [fotoPath: de '%s' para '%s']",
                (fotoAnterior == null || fotoAnterior.isBlank()) ? "Inclusão de" : "Substituição de",
                snapshot.numeroTombo(),
                (fotoAnterior == null || fotoAnterior.isBlank()) ? "Vazio" : fotoAnterior,
                objectName
        ));
    }

    @Transactional(readOnly = true)
    public String obterFotoPath(Integer id) {
        Inventario item = obterEntidadePorId(id);
        return item.getFotoPath();
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void removerFoto(Integer id) {
        // Transação curta: limpa referência no banco primeiro (evita referência quebrada caso MinIO oscile)
        record RemocaoFotoSnapshot(String numeroTombo, String fotoAnterior) {}

        RemocaoFotoSnapshot snapshot = transactionTemplate.execute(status -> {
            Inventario item = obterEntidadePorId(id);
            String fotoAnterior = item.getFotoPath();
            if (fotoAnterior == null || fotoAnterior.isBlank()) {
                return null;
            }
            item.setFotoPath(null);
            inventarioRepository.save(item);
            return new RemocaoFotoSnapshot(item.getNumeroTombo(), fotoAnterior);
        });

        if (snapshot == null) {
            return;
        }

        // Remove arquivo físico do 'MinIO' FORA da transação JPA
        try {
            storageService.remove(snapshot.fotoAnterior());
        } catch (Exception ex) {
            log.error("Referência da foto '{}' removida do banco (item {}), mas falhou remoção física no MinIO: {}",
                    snapshot.fotoAnterior(), id, ex.getMessage(), ex);
        }

        AuditContextHolder.setFriendlyId(snapshot.numeroTombo());
        AuditContextHolder.setLogDetalhes(String.format(
                    "REMOÇÃO DE FOTO: Foto do bem '%s' removida do MinIO. [fotoPath: de '%s' para 'Vazio']",
                    snapshot.numeroTombo(),
                    snapshot.fotoAnterior()
        ));
    }

    @Transactional(readOnly = true)
    public Inventario obterEntidadePorId(Integer id) {
        return inventarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Item de inventário não encontrado para o ID: " + id));
    }

    /**
     * ==================================================
     * MÉTODOS AUXILIARES PRIVADOS - VALIDAÇÕES INTERNAS
     * ==================================================
     */

    private void validarConsistenciaTipoEDescricao(TipoMovel tipo, DescricaoCaracteristica desc) {
        if (!desc.getTipoMovel().getId().equals(tipo.getId())) {
            throw new BusinessException("A descrição/característica '" + desc.getDescricao()
                    + "' não pertence ao Tipo de Bem '" + tipo.getNome() + "'.");
        }
        if (!desc.isAtivo()) {
            throw new BusinessException("A descrição/característica informada está inativa.");
        }
        if (!tipo.isAtivo()) {
            throw new BusinessException("O tipo de bem informado está inativo.");
        }
    }

    private void validarConsistenciaSalaEAndar(Sala sala, AndarCodigo andar) {
        if (sala.getAndar() != andar) {
            throw new BusinessException("A sala informada (" + sala.getNumeroIdentificacao()
                    + ") pertence ao " + sala.getAndar().getRotulo() + ", não ao " + andar.getRotulo() + ".");
        }
        if (!sala.isAtivo()) {
            throw new BusinessException("A sala selecionada está inativa.");
        }
    }

    private Sala obterSalaPorId(Integer salaId) {
        return salaRepository.findById(salaId)
                .orElseThrow(() -> new ResourceNotFoundException("Sala não encontrada para o ID: " + salaId));
    }

    private String detectarFormatoImagem(MultipartFile file) throws IOException {
        byte[] header;
        try (InputStream is = file.getInputStream()) {
            header = is.readNBytes(4);
        }

        if (header.length < 3) {
            throw new BusinessException("Formato de arquivo inválido. Apenas imagens JPG ou PNG são permitidas.");
        }

        // Assinatura PNG: 89 50 4E 47
        if (header.length >= 4
                && header[0] == (byte) 0x89 && header[1] == (byte) 0x50
                && header[2] == (byte) 0x4E && header[3] == (byte) 0x47) {
            return "png";
        }
        // Assinatura JPEG: FF D8 FF
        if (header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF) {
            return "jpg";
        }

        throw new BusinessException("Formato de arquivo inválido. Apenas imagens JPG ou PNG são permitidas.");
    }

    private InventarioResponseDTO toResponseDTO(Inventario entity) {
        return new InventarioResponseDTO(
                entity.getId(),
                entity.getNumeroTombo(),
                entity.getTipoMovel().getId(),
                entity.getTipoMovel().getNome(),
                entity.getDescricaoCaracteristica().getId(),
                entity.getDescricaoCaracteristica().getDescricao(),
                entity.getAndar(),
                entity.getAndar().getRotulo(),
                entity.getSala().getId(),
                entity.getSala().getNumeroIdentificacao(),
                entity.getEstadoConservacao(),
                entity.getEstadoConservacao().getRotulo(),
                entity.getObservacao(),
                entity.getFotoPath(),
                entity.getFotoPath() != null && !entity.getFotoPath().isBlank(),
                entity.isAtivo(),
                entity.getDataCriacao(),
                entity.getDataAtualizacao()
        );
    }
}
