package br.gov.rn.natal.cadpgmapi.config.properties;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * [FASE 2 - F-22] Configurações imutáveis do MinIO com validação fail-fast no startup.
 */
@Validated
@ConfigurationProperties(prefix = "minio")
public record MinioProperties(
        @NotBlank(message = "A propriedade 'minio.url' (MINIO_URL) é obrigatória.")
        String url,

        @NotBlank(message = "A propriedade 'minio.public-url' (MINIO_PUBLIC_URL) é obrigatória.")
        String publicUrl,

        @NotBlank(message = "A propriedade 'minio.access-key' (MINIO_ACCESS_KEY) é obrigatória.")
        String accessKey,

        @NotBlank(message = "A propriedade 'minio.secret-key' (MINIO_SECRET_KEY) é obrigatória.")
        String secretKey,

        @NotBlank(message = "A propriedade 'minio.bucket-name' (MINIO_BUCKET_NAME) é obrigatória.")
        String bucketName,

        Boolean autoInitBucket
) {
    public MinioProperties {
        autoInitBucket = (autoInitBucket == null) ? Boolean.TRUE : autoInitBucket;
    }
}
