package br.gov.rn.natal.cadpgmapi.controller;

import br.gov.rn.natal.cadpgmapi.controller.generic.BaseNameController;
import br.gov.rn.natal.cadpgmapi.dto.request.FeriadoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.FeriadoResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.update.FeriadoStatusPatchDTO;
import br.gov.rn.natal.cadpgmapi.entity.Feriado;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.FeriadoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/feriados")
@Tag(name = "Feriados", description = "API de gestão de feriados e pontos facultativos para a Folha de Ponto")
// Gestão (CRUD, status e pesquisa paginada) de feriados restrita a ADMIN e RH
@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
public class FeriadoController extends BaseNameController<Feriado, FeriadoRequestDTO, FeriadoResponseDTO, Integer> {
    private final FeriadoService feriadoService;

    public FeriadoController(FeriadoService service) {
        super(service);
        this.feriadoService = service;
    }

    @Override
    protected Integer getIdFromDto(FeriadoResponseDTO dto) {
        return dto.id();
    }

    @Override
    protected String getDefaultSortProperty() {
        return "data";
    }

    // Overrides explícitos dos endpoints herdados de BaseController/BaseNameController para aplicar HAS_ADMIN_OR_RH no Spring Security 7
    @Override
    @PostMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ResponseEntity<FeriadoResponseDTO> create(@Valid @RequestBody FeriadoRequestDTO dto) {
        return super.create(dto);
    }

    @Override
    @GetMapping
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public Page<FeriadoResponseDTO> findAll(@ParameterObject Pageable rawPageable) {
        return super.findAll(rawPageable);
    }

    @Override
    @GetMapping("/searchFilter")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public Page<FeriadoResponseDTO> findByNome(
            @RequestParam(required = false) String nome,
            @ParameterObject Pageable pageable) {
        return super.findByNome(nome, pageable);
    }

    @Override
    @GetMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public FeriadoResponseDTO findById(@PathVariable Integer id) {
        return super.findById(id);
    }

    @Override
    @PutMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public FeriadoResponseDTO update(@PathVariable Integer id, @Valid @RequestBody FeriadoRequestDTO dto) {
        return super.update(id, dto);
    }

    @Override
    @DeleteMapping("/{id}")
    @PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        return super.delete(id);
    }

    // Leitura pública de feriados ativos/select liberada para qualquer usuário autenticado (sem PII)
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<FeriadoResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }

    @GetMapping("/ativos")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(
            summary = "Buscar feriados ativos para a folha de ponto",
            description = "Retorna feriados com ativo=true, opcionalmente filtrados por mês"
    )
    public ResponseEntity<List<FeriadoResponseDTO>> getAtivos(
            @RequestParam(required = false) Integer mes) {
        return ResponseEntity.ok(feriadoService.findAtivos(mes));
    }

    @PatchMapping("/{id}/status")
    @Operation(
            summary = "Alternar status do checkbox de inclusão na folha de ponto",
            description = "Atualiza o campo ativo do feriado"
    )
    public ResponseEntity<FeriadoResponseDTO> toggleStatus(
            @PathVariable Integer id,
            @Valid @RequestBody FeriadoStatusPatchDTO dto) {
        return ResponseEntity.ok(feriadoService.toggleStatus(id, dto.ativo()));
    }
}
