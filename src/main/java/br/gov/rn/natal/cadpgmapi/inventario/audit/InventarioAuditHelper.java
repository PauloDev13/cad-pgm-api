package br.gov.rn.natal.cadpgmapi.inventario.audit;

import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.DescricaoCaracteristica;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.Inventario;
import br.gov.rn.natal.cadpgmapi.inventario.domain.entity.TipoMovel;

import java.util.Objects;

/**
 * Utilitário para padronização dos textos de auditoria (Cadastro e Diff de Atualização)
 * do módulo de Inventário do Mobiliário, seguindo o formato [campo: de 'X' para 'Y']
 * adotado pelo restante do sistema.
 */
public final class InventarioAuditHelper {

    private InventarioAuditHelper() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    // =========================================================
    // SNAPSHOTS IMUTÁVEIS (Capturados antes dos setters no Update)
    // =========================================================

    public record TipoMovelSnapshot(String nome, String descricao, boolean ativo) {
        public static TipoMovelSnapshot from(TipoMovel entity) {
            return new TipoMovelSnapshot(
                    entity.getNome(),
                    entity.getDescricao(),
                    entity.isAtivo()
            );
        }
    }

    public record CaracteristicaSnapshot(String tipoMovelNome, String descricao, boolean ativo) {
        public static CaracteristicaSnapshot from(DescricaoCaracteristica entity) {
            return new CaracteristicaSnapshot(
                    entity.getTipoMovel().getNome(),
                    entity.getDescricao(),
                    entity.isAtivo()
            );
        }
    }

    public record InventarioSnapshot(
            String numeroTombo,
            String tipoMovelNome,
            String descricaoCaracteristica,
            String andarRotulo,
            String salaNumero,
            String estadoConservacaoRotulo,
            String observacao,
            String fotoPath,
            boolean ativo
    ) {
        public static InventarioSnapshot from(Inventario entity) {
            return new InventarioSnapshot(
                    entity.getNumeroTombo(),
                    entity.getTipoMovel().getNome(),
                    entity.getDescricaoCaracteristica().getDescricao(),
                    entity.getAndar().getRotulo(),
                    entity.getSala().getNumeroIdentificacao(),
                    entity.getEstadoConservacao().getRotulo(),
                    entity.getObservacao(),
                    entity.getFotoPath(),
                    entity.isAtivo()
            );
        }
    }

    // =========================================================
    // FORMATADORES DE INCLUSÃO (INSERT)
    // =========================================================

    public static String formatarInclusaoTipoMovel(TipoMovel entity) {
        return String.format(
                "INCLUSÃO: Tipo de Móvel '%s' cadastrado (ID: %d). Descrição: %s. Ativo: %s.",
                entity.getNome(),
                entity.getId(),
                formatarTexto(entity.getDescricao()),
                formatarBooleano(entity.isAtivo())
        );
    }

    public static String formatarInclusaoCaracteristica(DescricaoCaracteristica entity) {
        return String.format(
                "INCLUSÃO: Característica '%s' cadastrada para o Tipo de Móvel '%s' (ID: %d). Ativo: %s.",
                entity.getDescricao(),
                entity.getTipoMovel().getNome(),
                entity.getId(),
                formatarBooleano(entity.isAtivo())
        );
    }

    public static String formatarInclusaoInventario(Inventario entity) {
        return String.format(
                "INCLUSÃO: Item de inventário tombado sob nº '%s' (ID: %d). Tipo: '%s'. " +
                        "Característica: '%s'. Localização: %s - Sala '%s'. Estado: '%s'. Observação: %s.",
                entity.getNumeroTombo(),
                entity.getId(),
                entity.getTipoMovel().getNome(),
                entity.getDescricaoCaracteristica().getDescricao(),
                entity.getAndar().getRotulo(),
                entity.getSala().getNumeroIdentificacao(),
                entity.getEstadoConservacao().getRotulo(),
                formatarTexto(entity.getObservacao())
        );
    }

    // =========================================================
    // FORMATADORES DE ATUALIZAÇÃO (UPDATE - DIFF)
    // =========================================================

    public static String formatarAtualizacaoTipoMovel(TipoMovelSnapshot antes, TipoMovelSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "nome", antes.nome(), depois.nome());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        appendDiff(diff, "ativo", formatarBooleano(antes.ativo()), formatarBooleano(depois.ativo()));
        return finalizarDiff(diff);
    }

    public static String formatarAtualizacaoCaracteristica(CaracteristicaSnapshot antes, CaracteristicaSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "tipoMovel", antes.tipoMovelNome(), depois.tipoMovelNome());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        appendDiff(diff, "ativo", formatarBooleano(antes.ativo()), formatarBooleano(depois.ativo()));
        return finalizarDiff(diff);
    }

    public static String formatarAtualizacaoInventario(InventarioSnapshot antes, InventarioSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "numeroTombo", antes.numeroTombo(), depois.numeroTombo());
        appendDiff(diff, "tipoMovel", antes.tipoMovelNome(), depois.tipoMovelNome());
        appendDiff(diff, "descricaoCaracteristica", antes.descricaoCaracteristica(), depois.descricaoCaracteristica());
        appendDiff(diff, "andar", antes.andarRotulo(), depois.andarRotulo());
        appendDiff(diff, "sala", antes.salaNumero(), depois.salaNumero());
        appendDiff(diff, "estadoConservacao", antes.estadoConservacaoRotulo(), depois.estadoConservacaoRotulo());
        appendDiff(diff, "observacao", antes.observacao(), depois.observacao());
        appendDiff(diff, "fotoPath", antes.fotoPath(), depois.fotoPath());
        appendDiff(diff, "ativo", formatarBooleano(antes.ativo()), formatarBooleano(depois.ativo()));
        return finalizarDiff(diff);
    }

    // =========================================================
    // AUXILIARES INTERNOS
    // =========================================================

    private static void appendDiff(StringBuilder sb, String campo, Object oldVal, Object newVal) {
        if (!Objects.equals(oldVal, newVal)) {
            sb.append("[")
                    .append(campo)
                    .append(": de '").append(formatarTexto(oldVal))
                    .append("' para '").append(formatarTexto(newVal))
                    .append("'] ");
        }
    }

    private static String finalizarDiff(StringBuilder diff) {
        String resultado = diff.toString().trim();
        return resultado.isEmpty()
                ? "ATUALIZAÇÃO: Nenhuma alteração detectada nos dados."
                : "ATUALIZAÇÃO: " + resultado;
    }

    private static String formatarTexto(Object valor) {
        if (valor == null) return "Vazio";
        String texto = valor.toString().trim();
        return texto.isEmpty() ? "Vazio" : texto;
    }

    private static String formatarBooleano(boolean ativo) {
        return ativo ? "Sim" : "Não";
    }
}
