package br.gov.rn.natal.cadpgmapi.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Inicializador resiliente do bucket MinIO fora da factory @Bean.
 * Não derruba o 'startup' da aplicação nem testes de contexto caso o 'MinIO' esteja
 * momentaneamente indisponível durante a inicialização.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "minio.auto-init-bucket", havingValue = "true", matchIfMissing = true)
public class MinioBucketInitializer implements ApplicationRunner {

    private final MinioClient minioClient;
    private final MinioConfig minioConfig;

    public MinioBucketInitializer(
            @Qualifier("minioClient") MinioClient minioClient,
            MinioConfig minioConfig
    ) {
        this.minioClient = minioClient;
        this.minioConfig = minioConfig;
    }

    @Override
    public void run(@NonNull ApplicationArguments args) {
        String bucketName = minioConfig.getBucketName();
        if (bucketName == null || bucketName.isBlank()) {
            log.warn("Propriedade 'minio.bucket-name' não informada; verificação automática de bucket ignorada.");
            return;
        }

        try {
            boolean found = minioClient.bucketExists(
                    BucketExistsArgs.builder().bucket(bucketName).build()
            );

            if (!found) {
                minioClient.makeBucket(
                        MakeBucketArgs.builder().bucket(bucketName).build()
                );
                log.info("Bucket MinIO '{}' criado automaticamente na inicialização.", bucketName);
            } else {
                log.info("Bucket MinIO '{}' verificado e disponível.", bucketName);
            }
        } catch (Exception ex) {
            log.error(
                    "Falha transitória ao verificar/criar bucket MinIO '{}' no startup. " +
                            "A aplicação permanecerá ativa; verifique conectividade com '{}'. Motivo: {}",
                    bucketName, minioConfig.getUrl(), ex.getMessage()
            );
        }
    }
}
