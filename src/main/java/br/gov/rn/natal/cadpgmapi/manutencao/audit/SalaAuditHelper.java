package br.gov.rn.natal.cadpgmapi.manutencao.audit;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;

import java.util.Objects;

/**
 * Utilitário para capturar snapshots e formatar mensagens padronizadas de auditoria
 * para o CRUD de Salas, seguindo o formato [campo: de 'X' para 'Y'] adotado pelo sistema.
 */
public final class SalaAuditHelper {

    private SalaAuditHelper() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    public record SalaSnapshot(
            String numeroIdentificacao,
            String andarRotulo,
            String descricao,
            boolean ativo
    ) {
        public static SalaSnapshot from(Sala entity) {
            return new SalaSnapshot(
                    entity.getNumeroIdentificacao(),
                    entity.getAndar().getRotulo(),
                    entity.getDescricao(),
                    entity.isAtivo()
            );
        }
    }

    public static String formatarInclusao(Sala sala) {
        return String.format(
                "INCLUSÃO: Sala '%s' cadastrada (ID: %d). Andar: %s. Descrição: %s. Status: %s.",
                sala.getNumeroIdentificacao(),
                sala.getId(),
                sala.getAndar().getRotulo(),
                formatarTexto(sala.getDescricao()),
                formatarStatus(sala.isAtivo())
        );
    }

    public static String formatarAtualizacao(SalaSnapshot antes, SalaSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "numeroIdentificacao", antes.numeroIdentificacao(), depois.numeroIdentificacao());
        appendDiff(diff, "andar", antes.andarRotulo(), depois.andarRotulo());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        if (antes.ativo() != depois.ativo()) {
            appendDiff(diff, "ativo", formatarStatus(antes.ativo()), formatarStatus(depois.ativo()));
        }
        String resultado = diff.toString().trim();
        return resultado.isEmpty()
                ? "ATUALIZAÇÃO: Nenhuma alteração detectada nos dados."
                : "ATUALIZAÇÃO: " + resultado;
    }

    public static String formatarAlteracaoStatus(Sala sala, boolean statusAnterior, boolean novoStatus) {
        if (statusAnterior == novoStatus) {
            return String.format(
                    "ATUALIZAÇÃO DE STATUS: Nenhuma alteração para a Sala '%s' (%s) [status mantido como '%s'].",
                    sala.getNumeroIdentificacao(),
                    sala.getAndar().getRotulo(),
                    formatarStatus(novoStatus)
            );
        }
        return String.format(
                "ATUALIZAÇÃO DE STATUS: Sala '%s' (%s) alterada [ativo: de '%s' para '%s'].",
                sala.getNumeroIdentificacao(),
                sala.getAndar().getRotulo(),
                formatarStatus(statusAnterior),
                formatarStatus(novoStatus)
        );
    }

    public static String formatarExclusao(Sala sala) {
        return String.format(
                "EXCLUSÃO: Sala '%s' (ID: %d) do andar '%s' excluída permanentemente.",
                sala.getNumeroIdentificacao(),
                sala.getId(),
                sala.getAndar().getRotulo()
        );
    }

    private static void appendDiff(StringBuilder sb, String campo, Object oldVal, Object newVal) {
        if (!Objects.equals(oldVal, newVal)) {
            sb.append("[")
                    .append(campo)
                    .append(": de '").append(formatarTexto(oldVal))
                    .append("' para '").append(formatarTexto(newVal))
                    .append("'] ");
        }
    }

    private static String formatarTexto(Object valor) {
        if (valor == null) return "Vazio";
        String texto = valor.toString().trim();
        return texto.isEmpty() ? "Vazio" : texto;
    }

    private static String formatarStatus(boolean ativo) {
        return ativo ? "Ativo" : "Inativo";
    }
}
