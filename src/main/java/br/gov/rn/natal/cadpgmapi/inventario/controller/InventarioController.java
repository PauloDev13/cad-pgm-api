package br.gov.rn.natal.cadpgmapi.inventario.controller;

import br.gov.rn.natal.cadpgmapi.inventario.domain.enums.EstadoConservacao;
import br.gov.rn.natal.cadpgmapi.inventario.dto.request.InventarioRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.EstadoConservacaoResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.InventarioResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.service.InventarioService;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.DocumentoStorageService;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/inventario/itens")
@RequiredArgsConstructor
@Tag(name = "Inventário - Itens Patrimoniais", description = "Endpoints para gestão e controle patrimonial de bens (tombamento)")
public class InventarioController {

    private final InventarioService service;
    private final DocumentoStorageService storageService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Lista itens de inventário com paginação e filtros dinâmicos")
    public ResponseEntity<Page<InventarioResponseDTO>> listarComFiltros(
            @RequestParam(required = false) String termo,
            @RequestParam(required = false) Integer tipoMovelId,
            @RequestParam(required = false) AndarCodigo andar,
            @RequestParam(required = false) Integer salaId,
            @RequestParam(required = false) EstadoConservacao estado,
            @RequestParam(required = false) Boolean ativo,
            @ParameterObject @PageableDefault(sort = "numeroTombo", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(service.listarComFiltros(termo, tipoMovelId, andar, salaId, estado, ativo, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Busca item de inventário por ID")
    public ResponseEntity<InventarioResponseDTO> buscarPorId(@PathVariable Integer id) {
        return ResponseEntity.ok(service.buscarPorId(id));
    }

    @GetMapping("/por-tombo/{numeroTombo}")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Busca item de inventário pelo número de tombamento")
    public ResponseEntity<InventarioResponseDTO> buscarPorTombo(@PathVariable String numeroTombo) {
        return ResponseEntity.ok(service.buscarPorTombo(numeroTombo));
    }

    @GetMapping("/estados-conservacao")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Lista os valores disponíveis do enum EstadoConservacao")
    public ResponseEntity<List<EstadoConservacaoResponseDTO>> listarEstadosConservacao() {
        return ResponseEntity.ok(service.listarEstadosConservacao());
    }

    @PostMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Cadastra um novo registro de tombamento")
    public ResponseEntity<InventarioResponseDTO> criar(@Valid @RequestBody InventarioRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.criar(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Atualiza um registro de tombamento existente")
    public ResponseEntity<InventarioResponseDTO> atualizar(
            @PathVariable Integer id,
            @Valid @RequestBody InventarioRequestDTO dto
    ) {
        return ResponseEntity.ok(service.atualizar(id, dto));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Ativa ou desativa um registro de inventário")
    public ResponseEntity<Void> alterarStatus(@PathVariable Integer id, @RequestParam boolean ativo) {
        service.alterarStatus(id, ativo);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    //           ENDPOINTS DE FOTO (MinIO)
    // ==========================================

    @PostMapping(value = "/{id}/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Realiza o upload ou substituição da foto do bem no MinIO")
    public ResponseEntity<Void> uploadFoto(
            @PathVariable Integer id,
            @RequestParam("file") MultipartFile file
    ) throws IOException {
        service.uploadFoto(id, file);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/{id}/foto")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Recupera o stream binário da foto do bem no MinIO")
    public ResponseEntity<InputStreamResource> obterFoto(@PathVariable Integer id) throws IOException {
        String fotoPath = service.obterFotoPath(id);
        if (fotoPath == null || fotoPath.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        InputStream stream = storageService.getDownloadStream(fotoPath);
        MediaType mediaType = fotoPath.toLowerCase().endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;

        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePublic())
                .contentType(mediaType)
                .body(new InputStreamResource(stream));
    }

    @DeleteMapping("/{id}/foto")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Remove a foto do bem no MinIO")
    public ResponseEntity<Void> removerFoto(@PathVariable Integer id) throws IOException {
        service.removerFoto(id);
        return ResponseEntity.noContent().build();
    }
}