package br.gov.rn.natal.cadpgmapi.load_pdf.mapper;

import br.gov.rn.natal.cadpgmapi.load_pdf.dtos.DocumentoResponseDTO;
import br.gov.rn.natal.cadpgmapi.load_pdf.entities.ServidorDocumento;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ServidorDocumentoMapper {

    default DocumentoResponseDTO toResponseDTO(ServidorDocumento doc) {
        if (doc == null) {
            return null;
        }
        return new DocumentoResponseDTO(
                doc.getId(),
                doc.getOriginalName(),
                doc.getBytesSize(),
                doc.getDataUpload()
        );
    }

    List<DocumentoResponseDTO> toResponseDTOList(List<ServidorDocumento> docs);
}
