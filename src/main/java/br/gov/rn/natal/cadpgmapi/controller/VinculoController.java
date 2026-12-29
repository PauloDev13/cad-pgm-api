package br.gov.rn.natal.cadpgmapi.controller;


import br.gov.rn.natal.cadpgmapi.controller.generic.BaseNameController;
import br.gov.rn.natal.cadpgmapi.dto.request.VinculoRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.VinculoResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Vinculo;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.VinculoService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/vinculos")
@Tag(name = "Vínculos", description = "API de gestão de vínculos")
// CRUD e pesquisa administrativa de Vínculos restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
public class VinculoController extends BaseNameController<Vinculo, VinculoRequestDTO, VinculoResponseDTO, Integer> {
    // Construtor
    public VinculoController(VinculoService service) {
        super(service);
    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(VinculoResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // Libera /select para preenchimento de combos no DominioService
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<VinculoResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
}
