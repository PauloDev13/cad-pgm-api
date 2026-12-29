package br.gov.rn.natal.cadpgmapi.inventario.controller;

import br.gov.rn.natal.cadpgmapi.inventario.dto.request.DescricaoCaracteristicaRequestDTO;
import br.gov.rn.natal.cadpgmapi.inventario.dto.response.DescricaoCaracteristicaResponseDTO;
import br.gov.rn.natal.cadpgmapi.inventario.service.DescricaoCaracteristicaService;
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
@RequestMapping("/api/v1/inventario/caracteristicas")
@RequiredArgsConstructor
@Tag(name = "Inventário - Características", description = "Endpoints para gerenciamento das especificações de móveis")
public class DescricaoCaracteristicaController {

    private final DescricaoCaracteristicaService service;

    @GetMapping
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Lista Características com paginação, filtrando opcionalmente por tipo de bem")
    public ResponseEntity<Page<DescricaoCaracteristicaResponseDTO>> listarPaginado(
            @RequestParam(required = false) Integer tipoMovelId,
            @RequestParam(required = false) String descricao,
            @RequestParam(required = false) Boolean ativo,
            @ParameterObject @PageableDefault(sort = "descricao", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return ResponseEntity.ok(service.listarComFiltros(tipoMovelId, descricao, ativo, pageable));
    }

    @GetMapping("/por-tipo/{tipoMovelId}/ativas")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Filtro dinâmico: lista características ativas vinculadas ao Tipo de Bem informado (para combo em cascata)")
    public ResponseEntity<List<DescricaoCaracteristicaResponseDTO>> listarAtivasPorTipo(
            @PathVariable Integer tipoMovelId
    ) {
        return ResponseEntity.ok(service.listarAtivasPorTipo(tipoMovelId));
    }

    @GetMapping("/{id}")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Busca Característica por ID")
    public ResponseEntity<DescricaoCaracteristicaResponseDTO> buscarPorId(@PathVariable Integer id) {
        return ResponseEntity.ok(service.buscarPorId(id));
    }

    @PostMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Cadastra uma nova Característica vinculada a um Tipo de Bem")
    public ResponseEntity<DescricaoCaracteristicaResponseDTO> criar(
            @Valid @RequestBody DescricaoCaracteristicaRequestDTO dto
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.criar(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Atualiza uma Característica existente")
    public ResponseEntity<DescricaoCaracteristicaResponseDTO> atualizar(
            @PathVariable Integer id,
            @Valid @RequestBody DescricaoCaracteristicaRequestDTO dto
    ) {
        return ResponseEntity.ok(service.atualizar(id, dto));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO)
    @Operation(summary = "Ativa ou desativa uma Característica")
    public ResponseEntity<Void> alterarStatus(@PathVariable Integer id, @RequestParam boolean ativo) {
        service.alterarStatus(id, ativo);
        return ResponseEntity.noContent().build();
    }
}
