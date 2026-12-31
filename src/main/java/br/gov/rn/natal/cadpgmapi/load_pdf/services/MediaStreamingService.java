package br.gov.rn.natal.cadpgmapi.load_pdf.services;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
/**
 * Serviço centralizado de streaming seguro de fotos (Servidor e Inventário).
 * - Sempre aplica Cache-Control privado (cachePrivate + mustRevalidate) para mídia autenticada.
 * - Deriva ETag leve do objectName (UUID único por upload) sem bufferizar binários na heap.
 */
@Service
@RequiredArgsConstructor
public class MediaStreamingService {
    private static final CacheControl PRIVATE_MEDIA_CACHE =
            CacheControl.maxAge(7, TimeUnit.DAYS).cachePrivate().mustRevalidate();
    private final DocumentoStorageService storageService;
    public ResponseEntity<InputStreamResource> streamImage(String objectPath, String ifNoneMatch) throws IOException {
        if (objectPath == null || objectPath.isBlank()) {
            return ResponseEntity.notFound().build();
        }

        String eTag = buildWeakFreeEtag(objectPath);

        if (eTag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(PRIVATE_MEDIA_CACHE)
                    .eTag(eTag)
                    .build();
        }
        InputStream stream = storageService.getDownloadStream(objectPath);
        MediaType mediaType = objectPath.toLowerCase().endsWith(".png")
                ? MediaType.IMAGE_PNG
                : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok()
                .cacheControl(PRIVATE_MEDIA_CACHE)
                .eTag(eTag)
                .contentType(mediaType)
                .body(new InputStreamResource(stream));
    }
    private static String buildWeakFreeEtag(String objectPath) {
        return "\"" + Integer.toHexString(objectPath.hashCode()) + "-" + objectPath.length() + "\"";
    }
}


