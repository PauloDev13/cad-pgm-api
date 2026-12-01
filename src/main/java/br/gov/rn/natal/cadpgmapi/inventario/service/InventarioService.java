package br.gov.rn.natal.cadpgmapi.inventario.service;

import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventarioService {

    private final InventarioRepository inventarioRepository;
    private final TipoMovelService tipoMovelService;
    private final DescricaoCaracteristicaService descricaoService;
    private final SalaRepository salaRepository;
    private final DocumentoStorageService storageService;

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

        return toResponseDTO(inventarioRepository.save(novo));
    }

    @Transactional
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

        existente.setNumeroTombo(tomboFormatado);
        existente.setTipoMovel(tipo);
        existente.setDescricaoCaracteristica(desc);
        existente.setAndar(dto.andar());
        existente.setSala(sala);
        existente.setEstadoConservacao(dto.estadoConservacao());
        existente.setObservacao(dto.observacao() != null ? dto.observacao().trim() : null);

        return toResponseDTO(inventarioRepository.save(existente));
    }

    @Transactional
    public void alterarStatus(Integer id, boolean ativo) {
        Inventario item = obterEntidadePorId(id);
        item.setAtivo(ativo);
        inventarioRepository.save(item);
    }

    // ==========================================
    //           GESTÃO DE FOTOS NO MinIO
    // ==========================================

    @Transactional
    public void uploadFoto(Integer id, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        Inventario item = obterEntidadePorId(id);

        // Valida Magic Numbers para JPG ou PNG
        String formatoImagem = detectarFormatoImagem(file);

        // Se já existia foto anterior, remove do MinIO antes de salvar a nova
        if (item.getFotoPath() != null && !item.getFotoPath().isBlank()) {
            try {
                storageService.remove(item.getFotoPath());
            } catch (Exception ignored) {
                // Não interrompe o fluxo caso o arquivo antigo não exista mais fisicamente no bucket
            }
        }

        // Monta path organizado por tombamento e UUID
        String objectName = String.format("inventario/fotos/%s-%s.%s",
                item.getNumeroTombo().replaceAll("[^a-zA-Z0-9_-]", "_"),
                UUID.randomUUID().toString().substring(0, 8),
                formatoImagem);

        // Upload no MinIO
        storageService.upload(file, objectName);

        // Atualiza entidade com o path persistido
        item.setFotoPath(objectName);
        inventarioRepository.save(item);
    }

    @Transactional(readOnly = true)
    public String obterFotoPath(Integer id) {
        Inventario item = obterEntidadePorId(id);
        return item.getFotoPath();
    }

    @Transactional
    public void removerFoto(Integer id) throws IOException {
        Inventario item = obterEntidadePorId(id);
        if (item.getFotoPath() != null) {
            storageService.remove(item.getFotoPath());
            item.setFotoPath(null);
            inventarioRepository.save(item);
        }
    }

    // ==========================================
    //           VALIDAÇÕES INTERNAS
    // ==========================================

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

    @Transactional(readOnly = true)
    public Inventario obterEntidadePorId(Integer id) {
        return inventarioRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Item de inventário não encontrado para o ID: " + id));
    }

    private String detectarFormatoImagem(MultipartFile file) throws IOException {
        byte[] header = new byte[4];
        try (InputStream is = file.getInputStream()) {
            is.read(header);
        }

        // Assinatura PNG: 89 50 4E 47
        if (header[0] == (byte) 0x89 && header[1] == (byte) 0x50 && header[2] == (byte) 0x4E && header[3] == (byte) 0x47) {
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
