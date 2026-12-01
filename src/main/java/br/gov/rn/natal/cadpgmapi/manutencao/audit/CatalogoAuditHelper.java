package br.gov.rn.natal.cadpgmapi.manutencao.audit;

import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Subcategoria;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.TipoServico;

import java.util.List;
import java.util.Objects;

/**
 * Utilitário para capturar snapshots e formatar mensagens padronizadas de auditoria
 * do Catálogo de Manutenção (Categoria, Subcategoria e Tipo de Serviço).
 */
public final class CatalogoAuditHelper {

    private CatalogoAuditHelper() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    // =========================================================
    // SNAPSHOTS IMUTÁVEIS (Capturados antes dos setters no Update)
    // =========================================================

    public record CategoriaSnapshot(String nome, String descricao, Integer ordemExibicao, boolean ativo) {
        public static CategoriaSnapshot from(CategoriaDemanda entity) {
            return new CategoriaSnapshot(
                    entity.getNome(),
                    entity.getDescricao(),
                    entity.getOrdemExibicao(),
                    entity.isAtivo()
            );
        }
    }

    public record SubcategoriaSnapshot(
            String categoriaNome,
            String nome,
            String descricao,
            Integer ordemExibicao,
            boolean ativo,
            Integer prazoEstimadoDias,
            boolean requerTombamento
    ) {
        public static SubcategoriaSnapshot from(Subcategoria entity) {
            return new SubcategoriaSnapshot(
                    entity.getCategoria().getNome(),
                    entity.getNome(),
                    entity.getDescricao(),
                    entity.getOrdemExibicao(),
                    entity.isAtivo(),
                    entity.getPrazoEstimadoDias(),
                    entity.isRequerTombamento()
            );
        }
    }

    public record TipoServicoSnapshot(
            String categoriaNome,
            String subcategoriaNome,
            String nome,
            String descricao,
            Integer ordemExibicao,
            boolean ativo
    ) {
        public static TipoServicoSnapshot from(TipoServico entity) {
            return new TipoServicoSnapshot(
                    entity.getCategoria() != null ? entity.getCategoria().getNome() : "Vazio",
                    entity.getSubcategoria().getNome(),
                    entity.getNome(),
                    entity.getDescricao(),
                    entity.getOrdemExibicao(),
                    entity.isAtivo()
            );
        }
    }

    public record CascataResumo(List<String> subcategoriasAfetadas, List<String> tiposAfetados) {
        public static CascataResumo vazio() {
            return new CascataResumo(List.of(), List.of());
        }

        public boolean possuiImpacto() {
            return !subcategoriasAfetadas.isEmpty() || !tiposAfetados.isEmpty();
        }
    }

    // =========================================================
    // FORMATADORES DE CRIAÇÃO (INSERT)
    // =========================================================

    public static String formatarInclusaoCategoria(CategoriaDemanda cat) {
        return String.format(
                "INCLUSÃO: Categoria '%s' cadastrada (ID: %d). Descrição: %s. Ordem: %d. Status: %s.",
                cat.getNome(),
                cat.getId(),
                formatarTexto(cat.getDescricao()),
                cat.getOrdemExibicao(),
                formatarStatus(cat.isAtivo())
        );
    }

    public static String formatarInclusaoSubcategoria(Subcategoria sub) {
        return String.format(
                "INCLUSÃO: Subcategoria '%s' cadastrada (ID: %d) vinculada à Categoria '%s'. " +
                        "Descrição: %s. Ordem: %d. Prazo estimado: %s dia(s). Requer tombamento: %s. Status: %s.",
                sub.getNome(),
                sub.getId(),
                sub.getCategoria().getNome(),
                formatarTexto(sub.getDescricao()),
                sub.getOrdemExibicao(),
                sub.getPrazoEstimadoDias() != null ? sub.getPrazoEstimadoDias() : "Não informado",
                formatarBooleano(sub.isRequerTombamento()),
                formatarStatus(sub.isAtivo())
        );
    }

    public static String formatarInclusaoTipoServico(TipoServico tipo) {
        return String.format(
                "INCLUSÃO: Tipo de Serviço '%s' cadastrado (ID: %d) vinculado à Subcategoria '%s' (Categoria '%s'). " +
                        "Descrição: %s. Ordem: %d. Status: %s.",
                tipo.getNome(),
                tipo.getId(),
                tipo.getSubcategoria().getNome(),
                tipo.getCategoria() != null ? tipo.getCategoria().getNome() : "Vazio",
                formatarTexto(tipo.getDescricao()),
                tipo.getOrdemExibicao(),
                formatarStatus(tipo.isAtivo())
        );
    }

    // =========================================================
    // FORMATADORES DE ATUALIZAÇÃO CADASTRAL (UPDATE)
    // =========================================================

    public static String formatarAtualizacaoCategoria(
            CategoriaSnapshot antes,
            CategoriaSnapshot depois,
            CascataResumo cascata
    ) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "nome", antes.nome(), depois.nome());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        appendDiff(diff, "ordemExibicao", antes.ordemExibicao(), depois.ordemExibicao());
        if (antes.ativo() != depois.ativo()) {
            appendDiff(diff, "ativo", formatarStatus(antes.ativo()), formatarStatus(depois.ativo()));
        }

        String resultado = finalizarDiff("ATUALIZAÇÃO", diff);
        if (cascata != null && cascata.possuiImpacto()) {
            resultado += formatarSufixoCascataCategoria(depois.ativo(), cascata);
        }
        return resultado;
    }

    public static String formatarAtualizacaoSubcategoria(SubcategoriaSnapshot antes, SubcategoriaSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "categoria", antes.categoriaNome(), depois.categoriaNome());
        appendDiff(diff, "nome", antes.nome(), depois.nome());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        appendDiff(diff, "ordemExibicao", antes.ordemExibicao(), depois.ordemExibicao());
        appendDiff(diff, "prazoEstimadoDias", antes.prazoEstimadoDias(), depois.prazoEstimadoDias());
        appendDiff(diff, "requerTombamento",
                formatarBooleano(antes.requerTombamento()), formatarBooleano(depois.requerTombamento()));
        if (antes.ativo() != depois.ativo()) {
            appendDiff(diff, "ativo", formatarStatus(antes.ativo()), formatarStatus(depois.ativo()));
        }
        return finalizarDiff("ATUALIZAÇÃO", diff);
    }

    public static String formatarAtualizacaoTipoServico(TipoServicoSnapshot antes, TipoServicoSnapshot depois) {
        StringBuilder diff = new StringBuilder();
        appendDiff(diff, "categoria", antes.categoriaNome(), depois.categoriaNome());
        appendDiff(diff, "subcategoria", antes.subcategoriaNome(), depois.subcategoriaNome());
        appendDiff(diff, "nome", antes.nome(), depois.nome());
        appendDiff(diff, "descricao", antes.descricao(), depois.descricao());
        appendDiff(diff, "ordemExibicao", antes.ordemExibicao(), depois.ordemExibicao());
        if (antes.ativo() != depois.ativo()) {
            appendDiff(diff, "ativo", formatarStatus(antes.ativo()), formatarStatus(depois.ativo()));
        }
        return finalizarDiff("ATUALIZAÇÃO", diff);
    }

    // =========================================================
    // FORMATADORES DE ALTERAÇÃO DE STATUS (UPDATE)
    // =========================================================

    public static String formatarStatusCategoria(
            String nomeCategoria,
            boolean statusAnterior,
            boolean novoStatus,
            CascataResumo cascata
    ) {
        if (statusAnterior == novoStatus) {
            return String.format(
                    "ATUALIZAÇÃO DE STATUS: Nenhuma alteração para a Categoria '%s' (status mantido como '%s').",
                    nomeCategoria, formatarStatus(novoStatus)
            );
        }
        String base = String.format(
                "ATUALIZAÇÃO DE STATUS: Categoria '%s' alterada [ativo: de '%s' para '%s'].",
                nomeCategoria, formatarStatus(statusAnterior), formatarStatus(novoStatus)
        );
        return (cascata != null && cascata.possuiImpacto())
                ? base + formatarSufixoCascataCategoria(novoStatus, cascata)
                : base;
    }

    public static String formatarStatusSubcategoria(
            String nomeSubcategoria,
            boolean statusAnterior,
            boolean novoStatus,
            List<String> tiposAfetados
    ) {
        if (statusAnterior == novoStatus) {
            return String.format(
                    "ATUALIZAÇÃO DE STATUS: Nenhuma alteração para a Subcategoria '%s' (status mantido como '%s').",
                    nomeSubcategoria, formatarStatus(novoStatus)
            );
        }
        String base = String.format(
                "ATUALIZAÇÃO DE STATUS: Subcategoria '%s' alterada [ativo: de '%s' para '%s'].",
                nomeSubcategoria, formatarStatus(statusAnterior), formatarStatus(novoStatus)
        );
        if (tiposAfetados != null && !tiposAfetados.isEmpty()) {
            String acao = novoStatus ? "restaurado(s)" : "inativado(s)";
            return base + String.format(" | Cascata: %d tipo(s) de serviço %s: [%s].",
                    tiposAfetados.size(), acao, String.join(", ", tiposAfetados));
        }
        return base;
    }

    public static String formatarStatusTipoServico(
            String nomeTipo,
            boolean statusAnterior,
            boolean novoStatus
    ) {
        if (statusAnterior == novoStatus) {
            return String.format(
                    "ATUALIZAÇÃO DE STATUS: Nenhuma alteração para o Tipo de Serviço '%s' (status mantido como '%s').",
                    nomeTipo, formatarStatus(novoStatus)
            );
        }
        return String.format(
                "ATUALIZAÇÃO DE STATUS: Tipo de Serviço '%s' alterado [ativo: de '%s' para '%s'].",
                nomeTipo, formatarStatus(statusAnterior), formatarStatus(novoStatus)
        );
    }

    // =========================================================
    // AUXILIARES INTERNOS
    // =========================================================

    private static String formatarSufixoCascataCategoria(boolean novoStatus, CascataResumo cascata) {
        String acao = novoStatus ? "restaurado(s)" : "inativado(s)";
        return String.format(
                " | Cascata: %d subcategoria(s) [%s] e %d tipo(s) de serviço [%s] %s.",
                cascata.subcategoriasAfetadas().size(),
                cascata.subcategoriasAfetadas().isEmpty() ? "Nenhuma" : String.join(", ", cascata.subcategoriasAfetadas()),
                cascata.tiposAfetados().size(),
                cascata.tiposAfetados().isEmpty() ? "Nenhum" : String.join(", ", cascata.tiposAfetados()),
                acao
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

    private static String finalizarDiff(String prefixo, StringBuilder diff) {
        String resultado = diff.toString().trim();
        return resultado.isEmpty()
                ? prefixo + ": Nenhuma alteração detectada nos dados."
                : prefixo + ": " + resultado;
    }

    private static String formatarTexto(Object valor) {
        if (valor == null) return "Vazio";
        String texto = valor.toString().trim();
        return texto.isEmpty() ? "Vazio" : texto;
    }

    private static String formatarStatus(boolean ativo) {
        return ativo ? "Ativo" : "Inativo";
    }

    private static String formatarBooleano(boolean valor) {
        return valor ? "Sim" : "Não";
    }
}
