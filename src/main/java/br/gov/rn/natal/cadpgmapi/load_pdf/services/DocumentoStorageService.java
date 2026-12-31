package br.gov.rn.natal.cadpgmapi.load_pdf.services;

import br.gov.rn.natal.cadpgmapi.config.properties.MinioProperties;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import io.minio.*;
import io.minio.errors.ErrorResponseException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

@Service
public class DocumentoStorageService {

    private final MinioClient minioClient;
    private final MinioClient minioPublicClient;
    private final MinioProperties minioProperties;

    public DocumentoStorageService(
            @Qualifier("minioClient")
            MinioClient minioClient,

            @Qualifier("minioPublicClient")
            MinioClient minioPublicClient,
            MinioProperties minioProperties
    ) {
        this.minioClient = minioClient;
        this.minioPublicClient = minioPublicClient;
        this.minioProperties = minioProperties;
    }

    /**
     * Agora as falhas do "MinIO" são traduzidas para IOException com mensagem descritiva,
     * e as assinaturas públicas ficam limpas e coerentes com o restante do projeto.
     */
    public void upload(MultipartFile file, String path) throws IOException {
        try {
            try (InputStream inputStream = file.getInputStream()) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(minioProperties.bucketName())
                                .object(path)
                                .stream(file.getInputStream(), file.getSize(), -1L)
                                .contentType(file.getContentType())
                                .build()
                );
            }
        } catch (Exception e) {
            throw new IOException("Falha ao gravar o arquivo no MinIO: " + path, e);
        }
    }

    public String getDownloadUrl(String objectName) throws IOException {
        try {
            return minioPublicClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Http.Method.GET)
                            .bucket(minioProperties.bucketName())
                            .object(objectName)
                            .expiry(15, TimeUnit.MINUTES) // Link expira em 15 min por segurança
                            .build()
            );
        } catch (Exception e) {
            throw new IOException("Falha ao gerar URL pré-assinada do arquivo: " + objectName, e);
        }
    }

    public void remove(String objectName) throws IOException {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(minioProperties.bucketName())
                    .object(objectName)
                    .build());
        } catch (Exception e) {
            throw new IOException("Falha ao remover o arquivo do MinIO: " + objectName, e);
        }
    }

    // Puxa o fluxo de dados (bytes) diretamente do MinIO
    public InputStream getDownloadStream(String objectName) throws IOException {
        try {
            return minioClient.getObject(
                    GetObjectArgs.builder()
                            .bucket(minioProperties.bucketName()) // O mesmo bucket que já usam
                            .object(objectName)
                            .build()
            );
        } catch (ErrorResponseException e) {
            if ("NoSuchKey".equals(e.errorResponse().code() )) {
                throw new ResourceNotFoundException("Arquivo não encontrado no MinIO: " + objectName);
            }
            throw new IOException("Erro ao acessar o arquivo no MinIO: " + objectName, e );
        } catch (Exception e) {
            throw new IOException("Falha ao acessar o arquivo no MinIO: " + objectName, e);
        }
    }
}