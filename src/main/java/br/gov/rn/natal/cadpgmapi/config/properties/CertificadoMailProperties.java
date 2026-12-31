package br.gov.rn.natal.cadpgmapi.config.properties;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.Arrays;

/**
 * [FASE 2 - F-22] Configurações imutáveis para envio de alertas de certificados digitais a vencer.
 */
@Validated
@ConfigurationProperties(prefix = "app.mail.certificado")
public record CertificadoMailProperties(
        @NotBlank(message = "A propriedade 'app.mail.certificado.remetente' é obrigatória.")
        String remetente,

        @NotBlank(message = "A propriedade 'app.mail.certificado.destinatario' é obrigatória.")
        String destinatario
) {
    public String[] destinatariosArray() {
        return Arrays.stream(destinatario.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toArray(String[]::new);
    }
}
