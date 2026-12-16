package br.gov.rn.natal.cadpgmapi.manutencao.repository.specification;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.AndarCodigo;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class ChamadoManutencaoSpecification {

    private ChamadoManutencaoSpecification() {} // Classe utilitária - não estanciável

    /**
     * Regra obrigatória da Fila Geral:
     * (responsavel.id == usuarioLogadoId) OR (estado == ABERTO AND responsavel IS NULL).
     * Utiliza LEFT JOIN explícito para evitar que o Hibernate gere INNER JOIN na query de COUNT(*)
     * e elimine chamados abertos ainda sem responsável.
     */
    public static Specification<ChamadoManutencao> visivelParaUsuario(Integer usuarioLogadoId) {
        return (root, query, cb) -> {

            if (usuarioLogadoId == null) {
                throw new IllegalArgumentException("O ID do usuário autenticado é obrigatório para " +
                        "consultar a Fila Geral.");
            }

            Join<ChamadoManutencao, Usuario> responsavelJoin = root.join("responsavel", JoinType.LEFT);

            Predicate responsavelIgualLogado = cb.equal(responsavelJoin.get("id"), usuarioLogadoId);

            Predicate abertoSemResponsavel = cb.and(
                    cb.equal(root.get("estado"), EstadoChamado.ABERTO),
                    cb.isNull(root.get("responsavel"))
            );

            return cb.or(responsavelIgualLogado, abertoSemResponsavel);
        };
    }

    /**
     * Filtros opcionais já existentes na Fila Geral, combinados via AND.
     */
    public static Specification<ChamadoManutencao> comFiltros(
            EstadoChamado estado,
            Integer categoriaId,
            Integer tipoServicoId,
            AndarCodigo andar,
            Integer salaId,
            Integer responsavelId
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (estado != null) {
                predicates.add(cb.equal(root.get("estado"), estado));
            }
            if (categoriaId != null) {
                predicates.add(cb.equal(root.get("categoria").get("id"), categoriaId));
            }
            if (tipoServicoId != null) {
                predicates.add(cb.equal(root.get("tipoServico").get("id"), tipoServicoId));
            }
            if (andar != null) {
                predicates.add(cb.equal(root.get("andar"), andar));
            }
            if (salaId != null) {
                predicates.add(cb.equal(root.get("sala").get("id"), salaId));
            }
            if (responsavelId != null) {
                Join<ChamadoManutencao, Usuario> responsavelJoin = root.join("responsavel", JoinType.LEFT);
                predicates.add(cb.equal(responsavelJoin.get("id"), responsavelId));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * Compõe a consulta da Fila Geral considerando o nível de visibilidade do usuário autenticado:
     * - Se {@code visualizarTodos} for {@code true} (perfis 'admin' ou 'admin-daglc'), aplica somente
     *   os filtros opcionais, exibindo todos os chamados independentemente do estado.
     * - Caso contrário, impõe a regra de visibilidade por usuário: (visibilidade) AND (filtros).
     */
    public static Specification<ChamadoManutencao> filaGeral(
            Integer usuarioLogadoId,
            boolean visualizarTodos,
            EstadoChamado estado,
            Integer categoriaId,
            Integer tipoServicoId,
            AndarCodigo andar,
            Integer salaId,
            Integer responsavelId
    ) {
        Specification<ChamadoManutencao> filtrosSpec = comFiltros(
                estado, categoriaId, tipoServicoId, andar, salaId, responsavelId
        );

        if (visualizarTodos) { return filtrosSpec; }

        return Specification.allOf(
                visivelParaUsuario(usuarioLogadoId),
                filtrosSpec
        );
    }
}