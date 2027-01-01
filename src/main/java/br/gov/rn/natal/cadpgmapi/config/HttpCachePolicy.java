package br.gov.rn.natal.cadpgmapi.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fonte única de verdade para política seletiva de Cache HTTP (Cache-Control + ETag).
 * - Enums estáticos sem PII: private, max-age=86400 (servidos direto do cache local do navegador em 0ms).
 * - Catálogos/combos/dashboards sem PII: private, no-cache + ETag (revalidação If-None-Match -> 304 Not Modified).
 * - Demais rotas (PII: servidores, usuários, auditoria, auth, chamados, paginados): permanecem no-store e SEM ETag.
 */
public final class HttpCachePolicy {

    private static final Set<String> STATIC_ENUM_PATHS = Set.of(
            "/api/v1/manutencao/andares",
            "/api/v1/inventario/itens/estados-conservacao"
    );

    private static final Set<String> REVALIDATABLE_EXACT_PATHS = Set.of(
            "/api/v1/alias/select",
            "/api/v1/cargos/select",
            "/api/v1/setores/select",
            "/api/v1/sistemas/select",
            "/api/v1/status/select",
            "/api/v1/vinculos/select",
            "/api/v1/feriados/select",
            "/api/v1/feriados/ativos",
            "/api/v1/procuradores/select",
            "/api/v1/procuradores/select-combo",
            "/api/v1/manutencao/salas",
            "/api/v1/manutencao/categorias-ativas",
            "/api/v1/manutencao/subcategorias-ativas",
            "/api/v1/manutencao/chamados/responsaveis-disponiveis",
            "/api/v1/inventario/tipos-movel/ativos",
            "/api/v1/dashboards/servidores-resumo",
            "/api/v1/manutencao/relatorios/dashboard"
    );

    private static final List<Pattern> REVALIDATABLE_PATTERN_PATHS = List.of(
            Pattern.compile("^/api/v1/manutencao/categorias/\\d+/subcategorias-ativas$"),
            Pattern.compile("^/api/v1/manutencao/subcategorias/\\d+/tipos-servico-ativos$"),
            Pattern.compile("^/api/v1/inventario/caracteristicas/por-tipo/\\d+/ativas$")
    );

    private HttpCachePolicy() {}

    public static boolean isStaticEnumGet(HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) {
            return false;
        }
        return STATIC_ENUM_PATHS.contains(normalizePath(request));
    }

    public static boolean isRevalidatableCatalogGet(HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) {
            return false;
        }
        String path = normalizePath(request);
        if (REVALIDATABLE_EXACT_PATHS.contains(path)) {
            return true;
        }
        for (Pattern pattern : REVALIDATABLE_PATTERN_PATHS) {
            if (pattern.matcher(path).matches()) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldApplyShallowEtag(HttpServletRequest request) {
        return isStaticEnumGet(request) || isRevalidatableCatalogGet(request);
    }

    private static String normalizePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return "";
        }
        String contextPath = request.getContextPath();
        String path = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }
}
