package br.gov.rn.natal.cadpgmapi.service.email;

import br.gov.rn.natal.cadpgmapi.config.properties.CertificadoMailProperties;
import br.gov.rn.natal.cadpgmapi.dto.response.ProcuradorResponseDTO;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.util.HtmlUtils;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

@Service
public class EmailService {
    private static final String LOGO_CID = "logoPgm";
    private static final ClassPathResource LOGO_RESOURCE = new ClassPathResource("images/logo.png");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JavaMailSender mailSender;
    private final String remetentePadrao;
    private final CertificadoMailProperties certificadoMailProperties;

    public EmailService(
            JavaMailSender mailSender,
            @Value("${spring.mail.username}")
            String remetentePadrao,
            CertificadoMailProperties certificadoMailProperties
    ) {
        this.mailSender = mailSender;
        this.remetentePadrao = remetentePadrao;
        this.certificadoMailProperties = certificadoMailProperties;
    }

    public void sendEmailRecovery(String recipient, String link) {
        if (link == null || (!link.startsWith("https://") && !link.startsWith("http://"))) {
            throw new BusinessException("URL de recuperação inválida.");
        }

        String safeLink = HtmlUtils.htmlEscape(link);

        String bodyContent = """
                <h2>Recuperação de Senha</h2>
                <p>Você solicitou a recuperação da sua senha.</p>
                <p>Clique no botão abaixo para redefinir sua senha de acesso:</p>
                <div style='margin: 25px 0;'>
                  <a href='%s'
                     style='background-color: #007BFF; color: #FFFFFF; padding: 12px 25px;
                            text-decoration: none; border-radius: 5px; font-weight: bold;
                            display: inline-block; font-size: 16px;'>
                     Redefinir Senha
                  </a>
                </div>
                <p>Este link é válido por <strong>30 minutos</strong>.</p>
                <p style='font-size: 12px; color: #777777; border-top: 1px solid #DDDDDD; padding-top: 15px;'>
                  Se você não solicitou a alteração de senha, por favor, ignore este e-mail.
                  Sua senha atual permanecerá inalterada.
                </p>
                """.formatted(safeLink);

        enviarEmailHtmlComLogo(
                remetentePadrao,
                new String[]{recipient},
                "Recuperação de Senha - PGM TI",
                wrapEmailLayout(bodyContent),
                "Falha ao montar o e-mail HTML de recuperação."
        );

    }

    public void enviarEmailCertificadosAVencer(List<ProcuradorResponseDTO> procuradores) {
        if (procuradores == null || procuradores.isEmpty()) return;

        String intro = procuradores.size() > 1
                ? "Solicitamos o envio de autorização para RENOVAÇÃO/EMISSÃO dos Certificados Digitais abaixo " +
                "relacionados <strong>(vencimento em 7 dias):</strong>"
                : "Solicitamos o envio de autorização para RENOVAÇÃO/EMISSÃO do Certificado Digital abaixo " +
                "relacionado (vencimento em 7 dias):";

        StringBuilder rows = new StringBuilder();

        for (ProcuradorResponseDTO p : procuradores) {
            String dataFormatada = p.dataExpiracao() != null ? p.dataExpiracao().format(DATE_FORMATTER) : "N/D";
            rows.append("<tr>")
                    .append("<td style='border: 1px solid #dddddd; padding: 8px;'>")
                    .append(HtmlUtils.htmlEscape(Objects.toString(p.nome(), ""))).append("</td>")
                    .append("<td style='border: 1px solid #dddddd; padding: 8px; text-align: center;'>")
                    .append(HtmlUtils.htmlEscape(Objects.toString(p.tipoCertificado(), "N/D"))).append("</td>")
                    .append("<td style='border: 1px solid #dddddd; padding: 8px; text-align: right; color: #FF2C2C; font-weight: bold;'>")
                    .append(HtmlUtils.htmlEscape(dataFormatada)).append("</td>")
                    .append("</tr>");
        }

        String bodyContent = """
                <h2 style='color: #0541FF;'>Certificados Digitais A VENCER (em 7 dias)</h2>
                <p style='font-size: 15px; margin: 0 0 15px 0;'>%s</p>
                <table style='width: 100%%; border-collapse: collapse; margin-top: 20px;'>
                  <tr style='background-color: #f2f2f2;'>
                    <th style='border: 1px solid #dddddd; padding: 8px; text-align: left;'>Titular/Procurador</th>
                    <th style='border: 1px solid #dddddd; padding: 8px; text-align: center;'>Tipo</th>
                    <th style='border: 1px solid #dddddd; padding: 8px; text-align: center;'>Validade</th>
                  </tr>
                  %s
                </table>
                <p style='font-size: 12px; color: #777777; margin-top: 25px; padding-top: 5px;'>
                  Clayton Liberato<br>
                  Diretor do Departamento de Tecnologia da Informação<br>
                  Procuradoria Geral do Município - PGM
                </p>
                <p style='font-size: 12px; color: #777777; border-top: 1px solid #DDDDDD; padding-top: 15px;'>
                  Este é um e-mail automático gerado pelo sistema CAD PGM. Por favor, não responda.
                </p>
                """.formatted(intro, rows);

        enviarEmailHtmlComLogo(
                certificadoMailProperties.remetente(),
                certificadoMailProperties.destinatariosArray(),
                "Aviso: Certificados Digitais com Vencimento em 7 dias - PGM",
                wrapEmailLayout(bodyContent),
                "Falha ao montar o e-mail HTML de certificados a vencer."
        );
    }

    /**
     * MÉTODOS AUXILIARES PRIVADOS
     */
    private String wrapEmailLayout(String innerHtml) {
        return """
                <div style='font-family: Arial, sans-serif; color: #333333; line-height: 1.6; max-width: 600px; 
                            margin: 0; padding: 0;'>
                  <div style='text-align: left; margin-bottom: 25px;'>
                    <img src='cid:%s' alt='Logomarca PGM' style='max-width: 250px; height: auto;' />
                  </div>
                  %s
                </div>
                """.formatted(LOGO_CID, innerHtml);
    }

    private void enviarEmailHtmlComLogo(
            String from,
            String[] recipients,
            String subject,
            String htmlBody,
            String errorMessage
    ) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setValidateAddresses(true);
            helper.setFrom(from);
            helper.setTo(recipients);
            helper.setSubject(subject);
            helper.setText(htmlBody, true);
            helper.addInline(LOGO_CID, LOGO_RESOURCE);
            mailSender.send(message);
        } catch (MessagingException e) {
            throw new BusinessException(errorMessage, e);
        }
    }
}