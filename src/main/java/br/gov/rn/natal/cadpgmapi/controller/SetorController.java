package br.gov.rn.natal.cadpgmapi.controller;

import br.gov.rn.natal.cadpgmapi.controller.generic.BaseNameController;
import br.gov.rn.natal.cadpgmapi.dto.request.SetorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.SetorResponseDTO;
import br.gov.rn.natal.cadpgmapi.entity.Setor;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.SetorService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/setores")
@Tag(name = "Setores", description = "API de gestão de setores")
// CRUD e pesquisa administrativa de Setores restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
public class SetorController extends BaseNameController<Setor, SetorRequestDTO, SetorResponseDTO, Integer> {

    // Construtor
    public SetorController(SetorService service) {
        super(service);
    }

    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(SetorResponseDTO dto) {
        return dto.id();
    }

    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // ibera /select para preenchimento de combos no DominioService e Folha de Ponto
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<SetorResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
}
