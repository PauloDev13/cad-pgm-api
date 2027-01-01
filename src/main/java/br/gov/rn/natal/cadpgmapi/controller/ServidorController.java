package br.gov.rn.natal.cadpgmapi.controller;

import br.gov.rn.natal.cadpgmapi.controller.generic.BaseController;
import br.gov.rn.natal.cadpgmapi.dto.request.ServidorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.*;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.DocumentoStorageService;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.MediaStreamingService;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.ServidorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/servidores")
@Tag(name = "Servidores", description = "API de Gestão de Servidores")
// Restringe gestão, dados pessoais (PII/LGPD) e relatórios de Servidores a ADMIN e RH
@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
public class ServidorController extends BaseController<
        Servidor, ServidorRequestDTO, ServidorResponseDTO, Integer> {

    private final ServidorService service;
    private final MediaStreamingService mediaStreamingService;

    public ServidorController(
            ServidorService service,
            MediaStreamingService mediaStreamingService
           ) {
        super(service);
        this.service = service;
        this.mediaStreamingService = mediaStreamingService;
    }

    // Ensina ao pai como extrair o ID para montar a URL do HTTP 201
    @Override
    protected Integer getIdFromDto(ServidorResponseDTO dto) {
        return dto.id();
    }

    // Define que, se o usuário não mandar paginação, a lista vem ordenada por nome!
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // Overrides explícitos dos endpoints herdados de BaseController para aplicar HAS_ADMIN_OR_RH no Spring Security 7
    @Override
    @PostMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ResponseEntity<ServidorResponseDTO> create(@Valid @RequestBody ServidorRequestDTO dto) {
        return super.create(dto);
    }

    @Override
    @GetMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public Page<ServidorResponseDTO> findAll(@ParameterObject Pageable rawPageable) {
        return super.findAll(rawPageable);
    }

    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public List<ServidorResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }

    @Override
    @GetMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ServidorResponseDTO findById(@PathVariable Integer id) {
        return super.findById(id);
    }

    @Override
    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ServidorResponseDTO update(@PathVariable Integer id, @Valid @RequestBody ServidorRequestDTO dto) {
        return super.update(id, dto);
    }

    @Override
    @DeleteMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        return super.delete(id);
    }

    /* ==================================
     ENDPOINTS PARA STATUS ATIVOS
    *==================================== */

    // Busca paginada de todos os Servidores com status ATIVO
    @GetMapping("/searchFilter")
    @Operation(summary = "Filtrar servidores por CPF, Matrícula, Nome, Status, Cargo e Setor",
            description = "Informe a combinação de filtros para realizar a pesquisa.")
    public Page<ServidorResponseDTO> findByFilters(
            @RequestParam(required = false) String cpf,
            @RequestParam(required = false) String matricula,
            @RequestParam(required = false) String nome,
            @RequestParam(required = false) Integer statusId,
            @RequestParam(required = false) Integer cargoId,
            @RequestParam(required = false) Integer setorId,
            @ParameterObject @PageableDefault(
                    sort = "nome", direction = Sort.Direction.ASC) Pageable pageable
    ) {

        return service.findByFilters(cpf, matricula, nome, statusId, cargoId, setorId, pageable);
    }

    // Busca os aniversariantes do mês entre os Servidores ATIVOS
    @GetMapping("/aniversariantes")
    @Operation(summary = "Lista aniversariantes",
            description = "Retorna os servidores ativos que fazem aniversário no mês informado")
    public ResponseEntity<List<AniversarianteResponseDTO>> getAniversariantes(
            @RequestParam("month") @Min(1) @Max(12) Integer month
    ) {
        List<AniversarianteResponseDTO> lista = service.obterAniversariantesPorMes(month);
        return ResponseEntity.ok(lista);
    }

    // Busca registros para emitir a folha de ponto
    @GetMapping("/folha-ponto")
    @Operation(
            summary = "Gerar dados da Folha de Ponto por Setores",
            description = "Retorna os servidores ativos agrupados por setor. Permite filtrar por um ou múltiplos setores. " +
                    "Caso nenhum setor seja informado (ou lista vazia), retorna todos os setores."
    )
    public ResponseEntity<List<FolhaPontoSetorResponseDTO>> getDadosFolhaPonto(
            @RequestParam(name = "setorIds", required = false) List<Integer> setorIds
    ) {
        List<FolhaPontoSetorResponseDTO> folhaPonto = service.obterFolhaDePonto(setorIds);
        return ResponseEntity.ok(folhaPonto);
    }

    // retorna lista de procuradores com os servidores a eles vinculados (uso do certificado digitaç
    @Operation(
            summary = "Listar vínculos de servidores por procurador",
            description = "Retorna a listagem de servidores (com seus respectivos setores) vinculados a um determinado " +
                    "procurador pesquisado por nome."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Lista de servidores vinculados retornada com sucesso"),
            @ApiResponse(responseCode = "500", description = "Erro interno do servidor")
    })
    @GetMapping("/vinculos")
    public ResponseEntity<List<ProcuradorVinculoResponseDTO>> listarVinculosPorProcurador(
            @Parameter(
                    description = "Lista de nomes de procuradores para filtragem (opcional). Aceita múltiplos " +
                            "parâmetros ou valores separados por vírgula.",
                    example = "Carlos Eduardo, Maria Helena"
            )
            @RequestParam(name = "procuradores", required = false) List<String> procuradores
    ) {
        List<ProcuradorVinculoResponseDTO> response = service.listarVinculosAgrupadosPorProcurador(procuradores);
        return ResponseEntity.ok(response);
    }

    // retorna lista de sistema com os servidores a eles vinculados (uso do certificado digitaç
    @GetMapping("/sistemas")
    @Operation(
            summary = "Listar vínculos de servidores por sistema",
            description = "Retorna a listagem de servidores vinculados a um determinado sistema pesquisado por nome."
    )
    public ResponseEntity<List<SistemaVinculoResponseDTO>> listarVinculosPorSistema(
            @Parameter(
                    description = "Lista de nomes de sistema para filtragem (opcional). Aceita múltiplos " +
                            "parâmetros ou valores separados por vírgula.",
                    example = "eCidade, Directa"
            )
            @RequestParam(name = "sistemas", required = false) List<String> sistemas
    ) {
        List<SistemaVinculoResponseDTO> response = service.listarVinculosAgrupadosPorSistema(sistemas);
        return ResponseEntity.ok(response);
    }

    // Faz o upload de fotos para os Servidores com status ATIVO
    @PostMapping(value = "/{servidorId}/photo",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Faz o upload/atualização da foto de perfil do servidor",
            description = "Recebe a imagem, valida os Magic Numbers e salva no MinIO")
    public ResponseEntity<Void> uploadFotoPerfil(
            @PathVariable Integer servidorId,
            @RequestParam("file") MultipartFile file) throws IOException {

        // 1. Impede o avanço se o arquivo vier nulo ou totalmente vazio
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        service.uploadProfilePicture(servidorId, file);

        return ResponseEntity.status(HttpStatus.CREATED).body(null);
    }

    /* ==================================
     ENDPOINTS PARA STATUS DESLIGADOS
    *==================================== */

    // Busca paginada de todos os Servidores com status DESLIGADO
    @GetMapping("/excluded")
    @Operation(summary = "Buscar todos os servidores com status de excluído",
            description = "Retorna os registros excluídos com 'Soft Delete'")
    public Page<ServidorResponseDTO> getExcluded(
            @ParameterObject @PageableDefault(
                    sort = "excludedDate", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return service.listExcluded(pageable);
    }

    // Busca um Servidor com status DESLIGADO pelo ID
    @GetMapping("/excluded/{id}")
    @Operation(summary = "Busca um servidor com status de excluído",
            description = "Retorna um registro excluído com 'Soft Delete'")
    public ServidorResponseDTO getExcludedById(@PathVariable Integer id) {
        return service.getExcludedById(id);
    }

    // Aplica filtragem paginada nos Servidores com status DESLIGADOS
    @GetMapping("/searchExcluded")
    @Operation(summary = "Buscar por Nome ou CPF servidores com status excluído",
            description = "Informe o Nome ou o CPF via query parameter. " +
                    "Exemplo: /searchExcluded?term=maria")
    public Page<ServidorResponseDTO> searchExcluded(
            @RequestParam(required = false) String term,
            @ParameterObject @PageableDefault(
                    sort = "nome", direction = Sort.Direction.ASC) Pageable pageable
    ) {

        return service.searchExcluded(term, pageable);
    }

    // Muda o status de um Servidor de DESLIGADO para ATIVO (READMISSÃO)
    // Usamos PATCH, pois é uma alteração parcial/específica
    @PatchMapping("/{id}/reactivate")
    @Operation(summary = "Reativa o cadastro que está com status excluído",
            description = "Inverte o fluxo do 'Soft Delete'")
    public ResponseEntity<ServidorResponseDTO> reactivate(
            @PathVariable Integer id,
            @Valid @RequestBody ServidorRequestDTO dto) {
        return ResponseEntity.ok(service.reactivate(id, dto));
    }

    // Busca a foto do Servidor ATIVO OU DESLIGADO
    @GetMapping(value = "/{servidorId}/photo")
    // Libera foto de avatar para qualquer usuário autenticado
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Busca a foto de perfil do Servidor ativo ou desligado",
            description = "Exibe a foto do Servidor ativo ou desligado no formulário de cadastro")
    public ResponseEntity<InputStreamResource> exibirFotoPerfil(
            @PathVariable Integer servidorId,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch
    ) throws IOException {

        // Retorna o caminho da foto gravada no BD
        String photoPath = service.getPhotoPathById(servidorId);

        return mediaStreamingService.streamImage(photoPath, ifNoneMatch);
    }
}