package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.config.properties.MinioProperties;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@RequiredArgsConstructor
@Configuration
public class MinioConfig {
    private final MinioProperties minioProperties;

    // 1. CLIENTE INTERNO (Exclusivo para gerar URLs pré-assinadas com o endpoint acessível pelo navegador)
    @Bean("minioClient")
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(minioProperties.url())
                .credentials(minioProperties.accessKey(), minioProperties.secretKey())
                .build();
    }

    // 2. CLIENTE PÚBLICO (Exclusivo para gerar a URL com a assinatura matemática correta)
    @Bean("minioPublicClient")
    public MinioClient minioPublicClient() {
        return MinioClient.builder()
                .endpoint(minioProperties.publicUrl()) // Usa a URL do navegador!
                .credentials(minioProperties.accessKey(), minioProperties.secretKey())
                .region("us-east-1")
                .build();
    }
}
