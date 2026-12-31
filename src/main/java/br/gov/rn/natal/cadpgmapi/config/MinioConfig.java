package br.gov.rn.natal.cadpgmapi.config;

//import io.minio.BucketExistsArgs;
//import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Getter
@Configuration
public class MinioConfig {
    @Value("${minio.url}") private String url;
    @Value("${minio.public-url}") private String publicUrl;
    @Value("${minio.access-key}") private String accessKey;
    @Value("${minio.secret-key}") private String secretKey;
    @Value("${minio.bucket-name}") private String bucketName;

    // 1. CLIENTE INTERNO (Exclusivo para gerar URLs pré-assinadas com o endpoint acessível pelo navegador)
    @Bean("minioClient")
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();
    }

    // 2. CLIENTE PÚBLICO (Exclusivo para gerar a URL com a assinatura matemática correta)
    @Bean("minioPublicClient")
    public MinioClient minioPublicClient() {
        return MinioClient.builder()
                .endpoint(publicUrl) // Usa a URL do navegador!
                .credentials(accessKey, secretKey)
                .region("us-east-1")
                .build();
    }
}
