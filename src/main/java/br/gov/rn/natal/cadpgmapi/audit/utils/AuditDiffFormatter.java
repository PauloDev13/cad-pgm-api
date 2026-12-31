package br.gov.rn.natal.cadpgmapi.audit.utils;

import java.util.Objects;

/**
 * Formatador compartilhado de diffs de auditoria ([campo: de 'X' para 'Y']).
 */
public final class AuditDiffFormatter {

    private AuditDiffFormatter() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    public static void appendDiff(StringBuilder sb, String campo, Object oldVal, Object newVal) {
        if (!Objects.equals(oldVal, newVal)) {
            sb.append("[")
                    .append(campo)
                    .append(": de '").append(formatarTexto(oldVal))
                    .append("' para '").append(formatarTexto(newVal))
                    .append("'] ");
        }
    }

    public static String finalizarDiff(StringBuilder diff) {
        return finalizarDiff("ATUALIZAÇÃO", diff);
    }

    public static String finalizarDiff(String prefixo, StringBuilder diff) {
        String resultado = diff.toString().trim();
        return resultado.isEmpty()
                ? prefixo + ": Nenhuma alteração detectada nos dados."
                : prefixo + ": " + resultado;
    }

    public static String formatarTexto(Object valor) {
        if (valor == null) return "Vazio";
        String texto = valor.toString().trim();
        return texto.isEmpty() ? "Vazio" : texto;
    }

    public static String formatarStatus(boolean ativo) {
        return ativo ? "Ativo" : "Inativo";
    }

    public static String formatarBooleano(boolean valor) {
        return valor ? "Sim" : "Não";
    }
}
