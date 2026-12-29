package br.gov.rn.natal.cadpgmapi.controller;

import br.gov.rn.natal.cadpgmapi.controller.generic.BaseNameController;
import br.gov.rn.natal.cadpgmapi.dto.request.ProcuradorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorSelectDTO;
import br.gov.rn.natal.cadpgmapi.entity.Procurador;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.ProcuradorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/procuradores")
@Tag(name = "Procuradores", description = "API de gestão de procuradores")
// CRUD e pesquisa administrativa de Procuradores/Certificados restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
public class ProcuradorController extends BaseNameController<
        Procurador, ProcuradorRequestDTO, ProcuradorResponseDTO, Integer> {

    private final ProcuradorService procuradorService;

    // Construtor
    public ProcuradorController(ProcuradorService service, ProcuradorService procuradorService) {
        super(service);
        this.procuradorService = procuradorService;
    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(ProcuradorResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // Libera /select e /select-combo para combos no DominioService e Relatório de Certificados
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<ProcuradorResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }

    @GetMapping("/select-combo")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Buscar lista de procuradores resumida",
            description = "Retorna lista de procuradores com ID e Nome para preenchimento de combos")
    public List<ProcuradorSelectDTO> getProcuradoresSelect() {
        return procuradorService.listarProcuradoresSelect();
    }
}
