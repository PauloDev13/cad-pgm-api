package br.gov.rn.natal.cadpgmapi.security;

public final class SecurityRoles {

    /** Login reservado da conta de Administrador Geral do sistema */
    public static final String SYSTEM_ADMIN_USERNAME = "pgmnet";

    private SecurityRoles() {
        // Classe utilitária - não instanciável
    }
    /** Administrador geral do sistema */
    public static final String ADMIN = "admin";
    /** Administrador do DAGLC (gestão completa de Manutenção e Inventário) */
    public static final String ADMIN_DAGLC = "admin-daglc";
    /** Equipe de Recursos Humanos (servidores, documentos, feriados e relatórios de RH) */
    public static final String RH = "rh";
    /** Equipe de Contabilidade (ponto eletrônico) */
    public static final String CONTAB = "contab";
    /** Perfil institucional de Gabinete */
    public static final String GABINETE = "gabinete";
    /** Perfil padrão inicial (somente leitura básica) */
    public static final String GUEST = "guest";
    /** Permite a abertura de chamados no módulo de manutenção */
    public static final String MANUTENCAO = "manutencao";
    /** Identifica servidores que fazem parte da equipe operacional do almoxarifado */
    public static final String ALMOXARIFADO = "almoxarifado";
    /** Identifica usuários com competência para tramitar, iniciar, concluir e cancelar chamados */
    public static final String TRAMITADOR = "tramitador";

    public static final String HAS_ADMIN = "hasAuthority('" + ADMIN + "')";
    public static final String HAS_MANUTENCAO = "hasAuthority('" + MANUTENCAO + "')";
    public static final String HAS_GUEST = "hasAuthority('" + GUEST + "')";
    public static final String HAS_CONTAB = "hasAuthority('" + CONTAB + "')";
    public static final String HAS_GABINETE = "hasAuthority('" + GABINETE + "')";
    public static final String HAS_ADMIN_OR_RH = "hasAnyAuthority('" + ADMIN + "', '" + RH + "')";
    public static final String HAS_ADMIN_OR_DAGLC = "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "')";
    public static final String HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO = "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "', '" + ALMOXARIFADO + "')";
    public static final String HAS_ALMOXARIFADO_AND_TRAMITADOR = "hasAnyAuthorities('" + ALMOXARIFADO + "', '" + TRAMITADOR + "')";
    public static final String HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO_OR_TRAMITADOR =
            "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "', '" + ALMOXARIFADO + "', '" + TRAMITADOR + "')";
    public static final String HAS_GESTAO_MANUTENCAO =
            "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "') or hasAllAuthorities('" + ALMOXARIFADO + "', '" + TRAMITADOR + "')";
    public static final String IS_AUTHENTICATED = "isAuthenticated()";
}
