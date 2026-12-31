package br.gov.rn.natal.cadpgmapi.auth.controller;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.auth.dto.request.ForceChangePasswordRequestDTO;
import br.gov.rn.natal.cadpgmapi.auth.dto.request.LoginRequestDTO;
import br.gov.rn.natal.cadpgmapi.auth.dto.request.ValidateResetTokenRequestDTO;
import br.gov.rn.natal.cadpgmapi.auth.dto.response.LoginResponseDTO;
import br.gov.rn.natal.cadpgmapi.auth.service.AuthService;
import br.gov.rn.natal.cadpgmapi.dto.request.email.ForgotPasswordRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.email.ResetPasswordRequestDTO;
import br.gov.rn.natal.cadpgmapi.service.email.PasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Autenticação", description = "Endpoints para login e emissão de tokens de acesso")
public class AuthController {
    private final AuthService authService;
    private final PasswordResetService passwordResetService;

    @PostMapping("/login")
    @Operation(summary = "Realizar login no sistema", description = "Recebe as credenciais do usuário e " +
            "devolve um token JWT para acesso às rotas protegidas."
    )
    public ResponseEntity<LoginResponseDTO> login(@Valid @RequestBody LoginRequestDTO dto) {
        // Chama o serviço passando o login e senha digitados
        String tokenJWT = authService.authenticate(dto);

        return ResponseEntity.ok(new LoginResponseDTO(tokenJWT));
    }

    /**
     * O frontend DEVE chamar esta rota passando o token atual
     * logo ANTES de apagar o token do navegador.
     */
    @PostMapping("/logout")
    @Operation(summary = "Realizar logout no sistema", description = "Exclui as credenciais usuário.")
    @Auditable(action = AuditAction.LOGOUT, entity = "Acesso ao Sistema")
    public ResponseEntity<Void> registrarLogout() {
        // Como o usuário precisa mandar o Token JWT para acessar esta rota,
        // o Spring Security já sabe quem ele é!
        String username = Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getName();

        AuditContextHolder.setEntityName("Autenticação");
        AuditContextHolder.setFriendlyId(username);
        AuditContextHolder.setLogDetalhes("Logout realizado pelo usuário.");

        // O backend apenas registra o log e devolve 200 OK.
        // A responsabilidade de invalidar a credencial continua sendo do Frontend (apagar o token).
        return ResponseEntity.status(HttpStatus.OK).build();
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Solicitar recuperação de senha",
            description = "Valida se o e-mail está cadastrado e ativo; em caso positivo, envia o link de redefinição "
                        + "preferencialmente para o e-mail institucional (ou pessoal, na ausência do institucional). "
                        + "Retorna 404 se o e-mail não constar na base.")
    public ResponseEntity<String> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequestDTO dto,
            @RequestHeader(value = "Origin", required = false) String origin ) {

        passwordResetService.requestEmailRecovery(dto.email(), origin);

        // Retorno genérico de sucesso (independente de ter achado no banco ou não)
        return ResponseEntity.ok(
                "Link de redefinição enviado com sucesso! Consulte preferencialmente o seu e-mail institucional. "
                + "Caso não possua e-mail institucional cadastrado, verifique o seu e-mail pessoal informado.");
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Efetivar redefinição de senha",
            description = "Valida o token enviado pelo e-mail e atualiza a senha do usuário.")
    public ResponseEntity<String> resetPassword(@Valid @RequestBody ResetPasswordRequestDTO dto) {

        passwordResetService.resetPassword(dto.token(), dto.newPassword());

        return ResponseEntity.ok("Senha redefinida com sucesso. Você já pode fazer login.");
    }

    @PostMapping("/force-password-change")
    @Operation(
            summary = "Usuário: Troca obrigatória de senha",
            description = "Finaliza o fluxo de troca de senha no primeiro acesso."
    )
    public ResponseEntity<Void> forcePasswordChange(@Valid @RequestBody ForceChangePasswordRequestDTO dto) {
        authService.finalizeRequiredPasswordChange(dto);
        return ResponseEntity.noContent().build();
    }

    // Suporte simultâneo a POST (preferencial) e GET (retrocompatível com cad-pgm-front)
    @PostMapping("/validate-reset-token")
    @Operation(summary = "Validar token de redefinição de senha (POST seguro)",
            description = "Valida o token de redefinição enviado no corpo JSON sem expô-lo em query string ou logs de acesso.")
    public ResponseEntity<Void> validateResetTokenPost(@Valid @RequestBody ValidateResetTokenRequestDTO dto) {
        passwordResetService.validateToken(dto.token());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    /**
     * Mantido por retrocompatibilidade com cad-pgm-front (auth.service.ts:77).
     * O token não contém mais o hash BCrypt e possui uso único (one-time-use) via SHA-256(jti).
     */
    @GetMapping("/validate-reset-token")
    @Operation(summary = "Validar token de redefinição de senha (GET retrocompatível)",
            description = "Verifica se o token enviado pelo link do e-mail é válido, não expirou e não foi reutilizado.")
    public ResponseEntity<Void> validateResetToken(@RequestParam String token) {
        // Chama o serviço de validação.
        // Se houver erro (expirado, reuso, etc), o próprio Service lança a BusinessException
        // e o seu manipulador de erros global devolve o estado 400 pro frontend.
        passwordResetService.validateToken(token);

        // Se passar direto, retorna 200 OK sem corpo (Void)
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }
}
