package br.gov.rn.natal.cadpgmapi.inventario.controller;

import br.gov.rn.natal.cadpgmapi.inventario.dto.request.TipoMovelRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.TipoMovelResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.service.TipoMovelService;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/inventario/tipos-movel")
@RequiredArgsConstructor
@Tag(name = "Inventário - Tipos de Bem",
        description = "Endpoints para gerenciamento das categorias de móveis e equipamentos")
public class TipoMovelController {

    private final TipoMovelService service;

    @GetMapping
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Lista Tipos de Bem com paginação e busca por nome")
    public ResponseEntity<Page<TipoMovelResponseDTO>> listarPaginado(
            @RequestParam(required = false) String termo,
            @ParameterObject @PageableDefault(sort = "nome", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(service.listarPaginado(termo, pageable));
    }

    @GetMapping("/ativos")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Lista todos os Tipos de Bem ativos (para preenchimento de dropdowns)")
    public ResponseEntity<List<TipoMovelResponseDTO>> listarAtivos() {
        return ResponseEntity.ok(service.listarAtivos());
    }

    @GetMapping("/{id}")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Busca Tipo de Bem por ID")
    public ResponseEntity<TipoMovelResponseDTO> buscarPorId(@PathVariable Integer id) {
        return ResponseEntity.ok(service.buscarPorId(id));
    }

    @PostMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC)
    @Operation(summary = "Cadastra um novo Tipo de Bem")
    public ResponseEntity<TipoMovelResponseDTO> criar(@Valid @RequestBody TipoMovelRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.criar(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC)
    @Operation(summary = "Atualiza um Tipo de Bem existente")
    public ResponseEntity<TipoMovelResponseDTO> atualizar(
            @PathVariable Integer id,
            @Valid @RequestBody TipoMovelRequestDTO dto
    ) {
        return ResponseEntity.ok(service.atualizar(id, dto));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC)
    @Operation(summary = "Ativa ou desativa um Tipo de Bem")
    public ResponseEntity<Void> alterarStatus(@PathVariable Integer id, @RequestParam boolean ativo) {
        service.alterarStatus(id, ativo);
        return ResponseEntity.noContent().build();
    }
}