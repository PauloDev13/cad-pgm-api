package br.gov.rn.natal.cadpgmapi.auth.dto.request;

import jakarta.validation.constraints.NotBlank;

/**
 * Payload seguro para validação do token de redefinição de senha via POST.
 */
public record ValidateResetTokenRequestDTO(
        @NotBlank(message = "O token é obrigatório")
        String token
) {}
