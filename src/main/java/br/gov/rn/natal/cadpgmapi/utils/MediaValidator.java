package br.gov.rn.natal.cadpgmapi.utils;

import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Validador centralizado de Magic Numbers para imagens (PNG/JPEG) e documentos PDF.
 */
@Component
public class MediaValidator {
    /**
     * Valida a assinatura binária (Magic Numbers) de imagem e devolve a extensão real ("png" ou "jpg").
     */
    public String detectImageFormat(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        byte[] header;
        try (InputStream is = file.getInputStream()) {
            header = is.readNBytes(4);
        }

        if (header.length >= 4
                && header[0] == (byte) 0x89 && header[1] == (byte) 0x50
                && header[2] == (byte) 0x4E && header[3] == (byte) 0x47) {
            return "png";
        }

        if (header.length >= 3
                && header[0] == (byte) 0xFF && header[1] == (byte) 0xD8
                && header[2] == (byte) 0xFF) {
            return "jpg";
        }

        throw new BusinessException("Formato de arquivo inválido. Apenas imagens JPG ou PNG são permitidas.");
    }

    /**
     * Valida Content-Type e assinatura binária "%PDF" de arquivos PDF enviados para upload.
     */
    public void validatePdf(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo PDF foi selecionado.");
        }

        String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "arquivo";

        if (!"application/pdf".equalsIgnoreCase(file.getContentType())) {
            throw new BusinessException("O arquivo '" + originalName + "' não é um PDF válido.");
        }

        try (InputStream is = file.getInputStream()) {
            byte[] header = is.readNBytes(4);
            String magicNumber = new String(header, StandardCharsets.US_ASCII);
            if (header.length < 4 || !"%PDF".equals(magicNumber)) {
                throw new BusinessException(
                        "O arquivo '" + originalName + "' não é um PDF válido ou está corrompido."
                );
            }
        } catch (IOException e) {
            throw new BusinessException("Erro ao ler o arquivo '" + originalName + "'.", e);
        }
    }
}
