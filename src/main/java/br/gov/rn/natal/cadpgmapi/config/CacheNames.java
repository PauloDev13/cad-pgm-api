package br.gov.rn.natal.cadpgmapi.config;

/**
 * Centraliza os nomes das regiões de cache para eliminar magic strings
 * espalhadas entre Services, CacheConfig e GlobalCacheListener.
 */
public final class CacheNames {

    private CacheNames() {}

    // Segurança / Autenticação]:
    public static final String AUTH_USER_PRINCIPAL = "authUserPrincipalCache";

    // Tabelas auxiliares (alta leitura / baixíssima mutação)
    public static final String ALIASES = "aliasesCache";
    public static final String CARGOS = "cargosCache";
    public static final String SETORES = "setoresCache";
    public static final String SISTEMAS = "sistemasCache";
    public static final String STATUS = "statusCache";
    public static final String VINCULOS = "vinculosCache";
    public static final String PROCURADORES = "procuradoresCache";
    public static final String PROCURADORES_FULL = "procuradoresFullCache";
    public static final String FERIADOS = "feriadosCache";

    // Consultas, listagens e relatórios de Servidores
    public static final String SERVIDORES = "servidoresCache";
    public static final String DASHBOARD_RESUMO = "dashboardResumoCache";
    public static final String CERTIFICADOS_A_VENCER = "certificadosCache";
    public static final String ANIVERSARIANTES = "aniversariantesCache";
    public static final String FOLHA_PONTO = "folhaPontoCache";
    public static final String VINCULOS_PROCURADOR = "vinculosProcuradorCache";
    public static final String VINCULOS_SISTEMA = "vinculosSistemaCache";
    public static final String SERVIDORES_DISPONIVEIS_USUARIO = "servidoresDisponiveisUsuarioCache";

    // Servidores (listagens complementares, desligados e foto)
    public static final String SERVIDORES_SELECT = "servidoresSelectCache";
    public static final String SERVIDORES_EXCLUDED = "servidoresExcludedCache";
    public static final String SERVIDOR_EXCLUDED_BY_ID = "servidorExcludedByIdCache";
    public static final String SERVIDOR_PHOTO_PATH = "servidorPhotoPathCache";

    // Módulo Manutenção
    public static final String MANUTENCAO_CATEGORIAS_ATIVAS = "manutencaoCategoriasAtivasCache";
    public static final String MANUTENCAO_SUBCATEGORIAS_ATIVAS = "manutencaoSubcategoriasAtivasCache";
    public static final String MANUTENCAO_SUBCATEGORIAS_POR_CAT = "manutencaoSubcategoriasPorCatCache";
    public static final String MANUTENCAO_TIPOS_POR_SUB = "manutencaoTiposPorSubCache";
    public static final String MANUTENCAO_SALAS_POR_ANDAR = "manutencaoSalasPorAndarCache";
    public static final String MANUTENCAO_RESPONSAVEIS = "manutencaoResponsaveisCache";
    public static final String MANUTENCAO_DASHBOARD = "manutencaoDashboardCache";
    public static final String MANUTENCAO_CATALOGO_PAGINADO = "manutencaoCatalogoPaginadoCache";
    public static final String MANUTENCAO_SALAS_PAGINADAS = "manutencaoSalasPaginadasCache";

    // Módulo Inventário
    public static final String INVENTARIO_TIPOS_ATIVOS = "inventarioTiposAtivosCache";
    public static final String INVENTARIO_CARACTERISTICAS_POR_TIPO = "inventarioCaracteristicasPorTipoCache";
    public static final String INVENTARIO_AUXILIARES_PAGINADO = "inventarioAuxiliaresPaginadoCache";

    //Listagens paginadas de tabelas auxiliares:
    public static final String AUXILIARES_PAGINADAS = "auxiliaresPaginadasCache";

}
