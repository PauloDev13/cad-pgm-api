package br.gov.rn.natal.cadpgmapi.inventario.dto.response;

import java.time.LocalDateTime;

public record TipoMovelResponseDTO(
        Integer id,
        String nome,
        String descricao,
        boolean ativo,
        LocalDateTime dataCriacao,
        LocalDateTime dataAtualizacao
) {}