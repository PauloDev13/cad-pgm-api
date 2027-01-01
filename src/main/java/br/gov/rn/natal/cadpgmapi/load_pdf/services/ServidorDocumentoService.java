package br.gov.rn.natal.cadpgmapi.load_pdf.services;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.load_pdf.dtos.DocumentoResponseDTO;
import br.gov.rn.natal.cadpgmapi.load_pdf.entities.ServidorDocumento;
import br.gov.rn.natal.cadpgmapi.load_pdf.mapper.ServidorDocumentoMapper;
import br.gov.rn.natal.cadpgmapi.load_pdf.repositories.ServidorDocumentoRepository;
import br.gov.rn.natal.cadpgmapi.repository.ServidorRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ServidorDocumentoService {

    private final ServidorDocumentoRepository documentoRepository;
    private final ServidorRepository servidorRepository;
    private final DocumentoStorageService storageService;
    private final TransactionTemplate transactionTemplate;
    private final ServidorDocumentoMapper documentoMapper;

    // Construtor
    public ServidorDocumentoService(
            ServidorDocumentoRepository documentoRepository,
            ServidorRepository servidorRepository,
            DocumentoStorageService storageService,
            TransactionTemplate transactionTemplate,
            ServidorDocumentoMapper documentoMapper)
    {
        this.documentoRepository = documentoRepository;
        this.servidorRepository = servidorRepository;
        this.storageService = storageService;
        this.transactionTemplate = transactionTemplate;
        this.documentoMapper = documentoMapper;
    }

    @Auditable(action = AuditAction.INSERT, entity = "Documento Servidor")
    public void attachDocument(Integer servidorId, MultipartFile file, String clearName) throws IOException {
        // 1. Transação curta de leitura: valida existência do servidor e captura nome para auditoria
        String servidorNome = transactionTemplate.execute(status -> {
            status.setRollbackOnly();

            Servidor servidor = servidorRepository.findById(servidorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado"));
            return servidor.getNome();
        });

        // 2. Upload no MinIO FORA de transação JPA
        String objectName = servidorId + "/" + UUID.randomUUID() + "-" + clearName;
        storageService.upload(file, objectName);

        // 3. Transação curta de escrita no banco + compensação MinIO em caso de rollback
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Servidor servidorRef = servidorRepository.getReferenceById(servidorId);
                ServidorDocumento document = ServidorDocumento.builder()
                        .servidor(servidorRef)
                        .originalName(clearName)
                        .objectName(objectName)
                        .contentType(file.getContentType())
                        .bytesSize(file.getSize())
                        .build();
                documentoRepository.save(document);
            });
        } catch (RuntimeException ex) {
            try {
                storageService.remove(objectName);
            } catch (Exception cleanupEx) {
                log.warn("Falha ao remover documento órfão '{}' do MinIO após rollback para servidor {}: {}",
                        objectName, servidorId, cleanupEx.getMessage());
            }
            throw ex;
        }

        // 4. Alimenta contexto de auditoria (@AfterReturning)
        AuditContextHolder.setEntityName("Documento");
        AuditContextHolder.setFriendlyId(servidorNome);
        AuditContextHolder.setLogDetalhes("DOCUMENTO ANEXADO: " + clearName);

    }

    @Transactional(readOnly = true)
    public List<DocumentoResponseDTO> listDocuments(Integer servidorId) {
        return documentoMapper.toResponseDTOList(
                documentoRepository.findByServidorId(servidorId)
        );
    }

    @Auditable(action = AuditAction.DELETE, entity = "Documento Servidor")
    public void deleteDocument(Integer documentId) throws IOException {
        record DocumentoExcluidoSnapshot(String servidorNome, String originalName, String objectName) {}

        DocumentoExcluidoSnapshot snapshot = transactionTemplate.execute(status -> {
            ServidorDocumento documento = documentoRepository.findById(documentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));
            DocumentoExcluidoSnapshot info = new DocumentoExcluidoSnapshot(
                    documento.getServidor().getNome(),
                    documento.getOriginalName(),
                    documento.getObjectName()
            );
            documentoRepository.delete(documento);
            return info;
        });

        // Remove arquivo físico do MinIO FORA da transação JPA
        try {
            storageService.remove(snapshot.objectName());
        } catch (Exception ex) {
            log.error("Registro do documento {} removido do banco, mas falhou exclusão do objeto '{}' no MinIO: {}",
                    documentId, snapshot.objectName(), ex.getMessage(), ex);
        }

        // Prepara o log da auditoria antes de excluir
        AuditContextHolder.setEntityName("Documento");
        AuditContextHolder.setFriendlyId(snapshot.servidorNome());
        AuditContextHolder.setLogDetalhes("DOCUMENTO EXCLUÍDO: " + snapshot.originalName());
    }

    // Link
    @Transactional(readOnly = true)
    public String generateAccessLink(Integer documentId) throws IOException {
        ServidorDocumento documento = documentoRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));

        // Retorna o link pré-assinado do MinIO (com duração de 15 min)
        return storageService.getDownloadUrl(documento.getObjectName());
    }
}
