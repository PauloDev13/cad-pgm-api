package br.gov.rn.natal.cadpgmapi.manutencao.controller;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.SalaRequestDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.SalaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.service.SalaService;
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

@RestController
@RequestMapping("/api/v1/manutencao/salas")
@RequiredArgsConstructor
@Tag(name = "Manutenção - Salas", description = "Gerenciamento administrativo (CRUD) e pesquisa paginada de salas da PGM")
public class SalaController {

    private final SalaService salaService;

    @GetMapping("/paginadas")
    @PreAuthorize("isAuthenticated()")
    @Operation(
            summary = "Lista salas com paginação e filtros opcionais",
            description = "Permite busca parcial case-insensitive por nome/identificação combinada com filtro por andar e status."
    )
    public ResponseEntity<Page<SalaResponseDTO>> listarPaginado(
            @RequestParam(required = false) String nome,
            @RequestParam(required = false) AndarCodigo andar,
            @RequestParam(required = false) Boolean ativo,
            @ParameterObject
            @PageableDefault(sort = "numeroIdentificacao", direction = Sort.Direction.ASC)
            Pageable pageable
    ) {
        return ResponseEntity.ok(salaService.listarPaginado(nome, andar, ativo, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Busca uma sala pelo ID")
    public ResponseEntity<SalaResponseDTO> buscarPorId(@PathVariable Integer id) {
        return ResponseEntity.ok(salaService.buscarPorId(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('admin', 'admin-daglc') or hasAllAuthorities('almoxarifado', 'tramitador')")
    @Operation(summary = "Cadastra uma nova sala")
    public ResponseEntity<SalaResponseDTO> criar(@Valid @RequestBody SalaRequestDTO dto) {
        return ResponseEntity.status(HttpStatus.CREATED).body(salaService.criar(dto));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('admin', 'admin-daglc') or hasAllAuthorities('almoxarifado', 'tramitador')")
    @Operation(summary = "Atualiza os dados de uma sala existente")
    public ResponseEntity<SalaResponseDTO> atualizar(
            @PathVariable Integer id,
            @Valid @RequestBody SalaRequestDTO dto
    ) {
        return ResponseEntity.ok(salaService.atualizar(id, dto));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyAuthority('admin', 'admin-daglc') or hasAllAuthorities('almoxarifado', 'tramitador')")
    @Operation(summary = "Ativa ou desativa uma sala")
    public ResponseEntity<Void> alterarStatus(@PathVariable Integer id, @RequestParam boolean ativo) {
        salaService.alterarStatus(id, ativo);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('admin', 'admin-daglc') or hasAllAuthorities('almoxarifado', 'tramitador')")
    @Operation(
            summary = "Exclui uma sala",
            description = "Exclui fisicamente a sala apenas se não houver chamados de manutenção ou itens " +
                    "de inventário vinculados."
    )
    public ResponseEntity<Void> excluir(@PathVariable Integer id) {
        salaService.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
