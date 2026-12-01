package br.gov.rn.natal.cadpgmapi.inventario.domain.enums;

import lombok.Getter;

@Getter
public enum EstadoConservacao {
    BOM("Bom"),
    REGULAR("Regular"),
    PRECISA_REPARO("Precisa Reparo"),
    INSERVIVEL("Inservível");

    private final String rotulo;

    EstadoConservacao(String rotulo) {
        this.rotulo = rotulo;
    }
}
