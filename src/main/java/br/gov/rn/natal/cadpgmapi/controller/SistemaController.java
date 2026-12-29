package br.gov.rn.natal.cadpgmapi.controller;

import br.gov.rn.natal.cadpgmapi.controller.generic.BaseNameController;
import br.gov.rn.natal.cadpgmapi.dto.request.SistemaRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SistemaResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Sistema;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.SistemaService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sistemas")
@Tag(name = "Sistemas", description = "API de gestão de sistemas")
// CRUD e pesquisa administrativa de Sistemas restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
public class SistemaController extends BaseNameController<Sistema, SistemaRequestDTO, SistemaResponseDTO, Integer> {
    // Construtor
    public SistemaController(SistemaService service) {
        super(service);

    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(SistemaResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // Libera /select para preenchimento de combos no DominioService e Relatório de Sistemas Vinculados
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<SistemaResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
}
