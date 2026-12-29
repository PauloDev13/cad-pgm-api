package br.gov.rn.natal.cadpgmapi.manutencao.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.manutencao.audit.CatalogoAuditHelper;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Subcategoria;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.TipoServico;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.CategoriaDemandaRequestDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.SubcategoriaRequestDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.TipoServicoRequestDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.CategoriaDemandaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.SubcategoriaResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.TipoServicoResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.CategoriaRepository;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.SubcategoriaRepository;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.TipoServicoRepository;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CatalogoManutencaoService {

    private final CategoriaRepository categoriaRepository;
    private final TipoServicoRepository tipoServicoRepository;
    private final SubcategoriaRepository subcategoriaRepository;
    private final ApplicationEventPublisher eventPublisher;

                    // ==============================
                    //          TABELAS
                    // ==============================

    /*
     * LISTA TODAS AS CATEGORIAS (ATIVAS/INATIVAS) COM PAGINAÇÃO (ADMINISTRATIVO)
     */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_CATALOGO_PAGINADO,
            key = "{ 'categorias', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString() }"
    )
    public Page<CategoriaDemandaResponseDTO> listarCategoriasPaginada(Pageable pageable) {
        return categoriaRepository.findAll(pageable)
                .map(this::toCategoriaDTO);
    }

    /*
     * LISTA TODAS AS SUBCATEGORIAS (ATIVAS/INATIVAS) COM FILTROS OPCIONAIS E PAGINAÇÃO (ADMINISTRATIVO)
     */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_CATALOGO_PAGINADO,
            key = "{ 'subcategorias', #categoriaId, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString() }"
    )
    public Page<SubcategoriaResponseDTO> listarSubcategoriasPaginada(
            Integer categoriaId,
            Pageable pageable) {

        Page<Subcategoria> page;

        if (categoriaId != null) {
            page = subcategoriaRepository.findByCategoriaId(categoriaId, pageable);
        } else {
            page = subcategoriaRepository.findAll(pageable);
        }

        return page.map(this::toSubcategoriaDTO);
    }

    /**
    * LISTA TIPOS DE SERVIÇOS (ATIVOS E INATIVOS) COM FILTROS OPCIONAIS E PAGINAÇÃO (ADMINISTRATIVO)
   */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_CATALOGO_PAGINADO,
            key = "{ 'tiposServico', #subcategoriaId, #pageable.pageNumber, " +
                    "#pageable.pageSize, #pageable.sort.toString() }"
    )
    public Page<TipoServicoResponseDTO> listarTiposServicosPaginada(
            Integer subcategoriaId,
            Pageable pageable) {

        Page<TipoServico> page;

        if (subcategoriaId != null) {
            page = tipoServicoRepository.findBySubcategoriaId(subcategoriaId, pageable);
        } else {
            page = tipoServicoRepository.findAll(pageable);
        }
        return page.map(this::toTipoDTO);
    }

                        // ==============================
                        //          DROPDOWNS
                        // ==============================

    /*
     LISTA TODAS AS CATEGORIAS ATIVAS (DROPDOWN EM CASCATA - NÍVEL 1)
     */
    @Transactional(readOnly = true)
    @Cacheable(CacheNames.MANUTENCAO_CATEGORIAS_ATIVAS)
    public List<CategoriaDemandaResponseDTO> listarCategoriasAtivas() {
        return categoriaRepository.findByAtivoTrueOrderByOrdemExibicaoAscNomeAsc()
                .stream()
                .map(this::toCategoriaDTO)
                .toList();
    }

    /*
     * LISTA TODAS AS SUBCATEGORIAS ATIVAS POR CATEGORIA (DROPDOWN EM CASCATA - NÍVEL 2)
     */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_SUBCATEGORIAS_POR_CAT, key = "#categoriaId")
    public List<SubcategoriaResponseDTO> listarSubcategoriasAtivasPorCategoria(Integer categoriaId) {
        return subcategoriaRepository.findByCategoriaIdAndAtivoTrueOrderByOrdemExibicaoAscNomeAsc(categoriaId)
                .stream()
                .map(this::toSubcategoriaDTO)
                .toList();
    }

    /*
     * LISTA TODAS AS SUBCATEGORIAS ATIVAS POR CATEGORIA (DROPDOWN EM CASCATA - NÍVEL 2)
     */
    @Transactional(readOnly = true)
    @Cacheable(CacheNames.MANUTENCAO_SUBCATEGORIAS_ATIVAS)
    public List<SubcategoriaResponseDTO> listarSubcategoriasAtivas() {
        return subcategoriaRepository.findByAtivoTrueOrderByOrdemExibicaoAscNomeAsc()
                .stream()
                .map(this::toSubcategoriaDTO)
                .toList();
    }

    /**
    * LISTA TOS TIPOS DE SERVIÇOS ATIVOS POR SUBCATEGORIA (DROPDOWN EM CASCATA - NÍVEL 3)
   */
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.MANUTENCAO_TIPOS_POR_SUB, key = "#subcategoriaId")
    public List<TipoServicoResponseDTO> listarTiposAtivosPorSubcategoria(Integer subcategoriaId) {
        return tipoServicoRepository.findBySubcategoriaIdAndAtivoTrueOrderByOrdemExibicaoAscNomeAsc(subcategoriaId)
                .stream()
                .map(this::toTipoDTO)
                .toList();
    }

    // ==============================
    //              CREATE
    // ==============================

    /**
    * CRIAR UMA NOVA CATEGORIA
    */
    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Categoria de Demanda")
    public CategoriaDemandaResponseDTO criarCategoria(CategoriaDemandaRequestDTO dto) {
        if (categoriaRepository.existsByNomeIgnoreCase(dto.nome().trim())) {
            throw new BusinessException("Já existe uma categoria cadastrada com o nome '" + dto.nome().trim() + "'.");
        }

        CategoriaDemanda cat = CategoriaDemanda.builder()
                .nome(dto.nome().trim())
                .descricao(dto.descricao())
                .ordemExibicao(dto.ordemExibicao() != null ? dto.ordemExibicao() : 0)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build();

        CategoriaDemanda salva = categoriaRepository.save(cat);

        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarInclusaoCategoria(salva));

        // Invalida caches de Categoria após commit de inserção
        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toCategoriaDTO(salva);
    }

    /**
    * CRIAR UMA NOVA SUBCATEGORIA
    */
    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Subcategoria de Manutenção")
    public SubcategoriaResponseDTO criarSubcategoria(SubcategoriaRequestDTO dto) {
        CategoriaDemanda categoria = categoriaRepository.findById(dto.categoriaId())
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " +
                        dto.categoriaId())
                );

            // Bloqueia a criação de uma 'Categoria' vinculada a um 'Grupo de demanda' Inativo
            if (!categoria.isAtivo()) {
                throw new BusinessException("Não foi possível criar a Categoria '<strong>" + dto.nome().toUpperCase() +
                        "</strong>'.\n Ative o Grupo '<strong>" + categoria.getNome().toUpperCase() +
                        "</strong>' e tente novamente.");
            }

        if (subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCase(dto.categoriaId(), dto.nome().trim())) {
            throw new BusinessException("Já existe uma Categoria cadastrada com o nome '" + dto.nome().trim() +
                    "' nesta categoria."
            );
        }

        Subcategoria sub = Subcategoria.builder()
                .categoria(categoria)
                .nome(dto.nome().trim())
                .descricao(dto.descricao())
                .ordemExibicao(dto.ordemExibicao() != null ? dto.ordemExibicao() : 0)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .prazoEstimadoDias(dto.prazoEstimadoDias())
                .requerTombamento(dto.requerTombamento() != null ? dto.requerTombamento() : false)
                .build();

        Subcategoria salva = subcategoriaRepository.save(sub);

        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarInclusaoSubcategoria(salva));

        // Invalida caches de Subcategoria após commit inserção
        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toSubcategoriaDTO(salva);
    }

    /**
    * CRIA UM NOVO TIPO DE SERVIÇO
    */
    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Tipo de Serviço")
    public TipoServicoResponseDTO criarTipoServico(TipoServicoRequestDTO dto) {
        Subcategoria subcategoria = subcategoriaRepository.findById(dto.subcategoriaId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Subcategoria não encontrada com o ID: " + dto.subcategoriaId())
                );

        // Bloqueia a criação de uma 'Subcategoria' vinculada a uma 'Categoria' Inativa
        if (!subcategoria.isAtivo()) {
            throw new BusinessException("Não foi possível criar a Subcategoria '<strong>" + dto.nome().toUpperCase() +
                    "</strong>'.\n Ative a Categoria '<strong>" + subcategoria.getNome().toUpperCase() +
                    "</strong>' e tente novamente.");
        }

        if (tipoServicoRepository.existsBySubcategoriaIdAndNomeIgnoreCase(
                dto.subcategoriaId(),
                dto.nome().trim()
        )) {
            throw new BusinessException(
                    "Já existe uma Subcategoria com o nome '" + dto.nome().trim() + "' neste grupo de demanda.");
        }

        TipoServico tipo = TipoServico.builder()
                .subcategoria(subcategoria)
                .categoria(subcategoria.getCategoria())
                .nome(dto.nome().trim())
                .descricao(dto.descricao())
                .ordemExibicao(dto.ordemExibicao() != null ? dto.ordemExibicao() : 0)
                .ativo(dto.ativo() != null ? dto.ativo() : true)
                .build();

        TipoServico salvo = tipoServicoRepository.save(tipo);

        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarInclusaoTipoServico(salvo));

        // Invalida caches de TipoServico após commit de inserção
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));

        return toTipoDTO(salvo);
    }

    // ==============================
    //              UPDATES
    // ==============================

    /*
    * ATUALIZAR UMA CATEGORIA
    */
    @Transactional
    public CategoriaDemandaResponseDTO atualizarCategoria(Integer id, CategoriaDemandaRequestDTO dto) {
        CategoriaDemanda cat = categoriaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " + id));

        if (categoriaRepository.existsByNomeIgnoreCaseAndIdNot(dto.nome().trim(), id)) {
            throw new BusinessException("Já existe outra categoria com o nome '" + dto.nome().trim() + "'.");
        }

        // 1. Snapshot anterior de qualquer setter
        CatalogoAuditHelper.CategoriaSnapshot antes = CatalogoAuditHelper.CategoriaSnapshot.from(cat);

        // 2. Aplicação dos dados cadastrais
        cat.setNome(dto.nome().trim());
        cat.setDescricao(dto.descricao());

        if (dto.ordemExibicao() != null) cat.setOrdemExibicao(dto.ordemExibicao());

        // 3. Se houve mudança de status no formulário, propaga cascata via helper interno (evita self-invocation AOP)
        CatalogoAuditHelper.CascataResumo cascata = CatalogoAuditHelper.CascataResumo.vazio();
        if (dto.ativo() != null && dto.ativo() != cat.isAtivo()) {
            cascata = aplicarStatusCategoriaComCascata(cat, dto.ativo());
        } else {
            cat = categoriaRepository.save(cat);
        }

        // 4. Snapshot posterior e gravação no contexto de auditoria
        CatalogoAuditHelper.CategoriaSnapshot depois = CatalogoAuditHelper.CategoriaSnapshot.from(cat);
        AuditContextHolder.setFriendlyId(String.valueOf(cat.getId()));
        AuditContextHolder.setLogDetalhes(
                CatalogoAuditHelper.formatarAtualizacaoCategoria(antes, depois, cascata)
        );

        // Invalida caches de Categoria após commit de atualização
        eventPublisher.publishEvent(new EntityChangeEvent(cat));

        return toCategoriaDTO(cat);
    }

    /*
    * ATUALIZAR UMA SUBCATEGORIA
    */
    @Transactional
    public SubcategoriaResponseDTO atualizarSubcategoria(Integer id, SubcategoriaRequestDTO dto) {
        Subcategoria sub = subcategoriaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " + id));

        // Bloqueia a edição de uma 'Categoria' quando o Grupo pai está Inativo
        if (!sub.getCategoria().isAtivo()) {
            throw new BusinessException("Não é possível atualizar a Categoria <strong>'"
                    + sub.getNome().toUpperCase() + "'</strong> pois o Grupo <strong>'"
                    + sub.getCategoria().getNome().toUpperCase() + "</strong>' ao qual ela pertence está desabilitado.");
        }

        CategoriaDemanda categoriaPai = sub.getCategoria();
        CategoriaDemanda novaCategoriaPai = categoriaPai;

        if (dto.categoriaId() != null && !dto.categoriaId().equals(categoriaPai.getId())) {
            categoriaPai = categoriaRepository.findById(dto.categoriaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " +
                            dto.categoriaId())
                    );

            sub.setCategoria(categoriaPai);
        }

        if (subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCaseAndIdNot(
                categoriaPai.getId(), dto.nome().trim(), id)
        ) {
            throw new BusinessException("Já existe outra subcategoria nesta categoria com o nome '" +
                    dto.nome().trim() + "'."
            );
        }

        // 1. Captura snapshot ANTES de mutar qualquer campo (inclui categoriaNome anterior)
        CatalogoAuditHelper.SubcategoriaSnapshot antes = CatalogoAuditHelper.SubcategoriaSnapshot.from(sub);

        // 2. Aplica alterações
        sub.setCategoria(novaCategoriaPai);
        sub.setNome(dto.nome().trim());
        sub.setDescricao(dto.descricao());

        if (dto.ordemExibicao() != null) sub.setOrdemExibicao(dto.ordemExibicao());
        if (dto.ativo() != null) sub.setAtivo(dto.ativo());
        if (dto.prazoEstimadoDias() != null) sub.setPrazoEstimadoDias(dto.prazoEstimadoDias());
        if (dto.requerTombamento() != null) sub.setRequerTombamento(dto.requerTombamento());

        Subcategoria salva = subcategoriaRepository.save(sub);

        // 3. Captura snapshot posterior e registra diff
        CatalogoAuditHelper.SubcategoriaSnapshot depois = CatalogoAuditHelper.SubcategoriaSnapshot.from(salva);
        AuditContextHolder.setFriendlyId(String.valueOf(salva.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarAtualizacaoSubcategoria(antes, depois));

        // Invalida caches de Subcategoria após commit atualização
        eventPublisher.publishEvent(new EntityChangeEvent(salva));

        return toSubcategoriaDTO(salva);
    }

    /**
     * ATUALIZAR UM TIPO DE SERVIÇO
    */
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Tipo de Serviço")
    public TipoServicoResponseDTO atualizarTipoServico(Integer id, TipoServicoRequestDTO dto) {
        TipoServico tipo = tipoServicoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de serviço não encontrado com o ID: " + id));

        // Bloqueia a edição de uma 'Subcategoria' quando a categoria pai está Inativa
        if (!tipo.getSubcategoria().isAtivo()) {
            throw new BusinessException("Não é possível atualizar a Subcategoria <strong>'"
                    + tipo.getNome().toUpperCase() + "'</strong> pois a Categoria <strong>'"
                    + tipo.getSubcategoria().getNome().toUpperCase() + "'</strong> a qual ela pertence está desabilitada.");
        }

        Subcategoria subcategoria = subcategoriaRepository.findById(dto.subcategoriaId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Subcategoria não encontrada com o ID: " + dto.subcategoriaId())
                );


        if (tipoServicoRepository.existsBySubcategoriaIdAndNomeIgnoreCaseAndIdNot(
                dto.subcategoriaId(), dto.nome().trim(), id)) {
            throw new BusinessException(
                    "Já existe outro serviço nesta categoria com o nome '" + dto.nome().trim() + "'.");
        }

        // 1. Captura snapshot ANTES das mutações (inclui subcategoria e categoria anteriores)
        CatalogoAuditHelper.TipoServicoSnapshot antes = CatalogoAuditHelper.TipoServicoSnapshot.from(tipo);

        // 2. Aplica alterações
        tipo.setSubcategoria(subcategoria);
        tipo.setCategoria(subcategoria.getCategoria());
        tipo.setNome(dto.nome().trim());
        tipo.setDescricao(dto.descricao());

        if (dto.ordemExibicao() != null) tipo.setOrdemExibicao(dto.ordemExibicao());

        if (dto.ativo() != null) tipo.setAtivo(dto.ativo());

        TipoServico salvo = tipoServicoRepository.save(tipo);

        // 3. Captura snapshot posterior e registra diff
        CatalogoAuditHelper.TipoServicoSnapshot depois = CatalogoAuditHelper.TipoServicoSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarAtualizacaoTipoServico(antes, depois));

        // Invalida cache de TipoServico após commit de atualização
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));

        return toTipoDTO(salvo);
    }

    // =================================================
    //              UPDATE ADMINISTRATIVOS
    // =================================================

    /**
     *  ALTERAR STATUS DE CATEGORIA COM PROPAGAÇÃO TRANSACIONAL EM CASCATA
     */
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Categoria de Demanda")
    public void alterarStatusCategoria(Integer categoriaId, boolean ativo) {
        CategoriaDemanda categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " + categoriaId));

        boolean statusAnterior = categoria.isAtivo();

        if (categoria.isAtivo() == ativo) {
            AuditContextHolder.setFriendlyId(String.valueOf(categoria.getId()));
            AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarStatusCategoria(
                    categoria.getNome(), statusAnterior, ativo, CatalogoAuditHelper.CascataResumo.vazio()
            ));

            return;
        }


        CatalogoAuditHelper.CascataResumo cascata = aplicarStatusCategoriaComCascata(categoria, ativo);

        AuditContextHolder.setFriendlyId(String.valueOf(categoria.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarStatusCategoria(
                categoria.getNome(), statusAnterior, ativo, cascata
        ));

        // Invalida caches de Categoria após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(categoria));
    }

    /**
     * ALTERAR O STATUS (ATIVO/INATIVO) DE UMA SUBCATEGORIA
    */
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Subcategoria de Manutenção")
    public void alterarStatusSubcategoria(Integer id, boolean ativo) {
        Subcategoria sub = subcategoriaRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com o ID: " + id));

        if (ativo && !sub.getCategoria().isAtivo()) {
            throw new BusinessException("Não é possível habilitar a Categoria <strong>'"
                    + sub.getNome().toUpperCase() + "'</strong> pois o Grupo <strong>'"
                    + sub.getCategoria().getNome().toUpperCase() + "</strong>' ao qual ela pertence está desabilitado.");
        }

        boolean statusAnterior = sub.isAtivo();

        if (sub.isAtivo() == ativo) {
            AuditContextHolder.setFriendlyId(String.valueOf(sub.getId()));
            AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarStatusSubcategoria(
                    sub.getNome(), statusAnterior, ativo, List.of()
            ));
            return;
        }

        sub.setAtivo(ativo);
        sub.setInativadoPorCascata(false); // Ação explícita do administrador limpa flag de cascata

        subcategoriaRepository.save(sub);

        List<String> tiposAfetados = new ArrayList<>();

        if (!ativo) {
            // Desabilitar tipos ativos vinculados
            List<TipoServico> tiposAtivos = tipoServicoRepository.findBySubcategoriaIdAndAtivoTrue(id);
            for (TipoServico tipo : tiposAtivos) {
                tipo.setAtivo(false);
                tipo.setInativadoPorCascata(true);
                tipoServicoRepository.save(tipo);
                tiposAfetados.add(tipo.getNome());
            }
        } else {
            // Reabilitar apenas tipos inativados por cascata
            List<TipoServico> tiposParaRestaurar =
                    tipoServicoRepository.findBySubcategoriaIdAndInativadoPorCascataTrue(id);
            for (TipoServico tipo : tiposParaRestaurar) {
                tipo.setAtivo(true);
                tipo.setInativadoPorCascata(false);
                tipoServicoRepository.save(tipo);
                tiposAfetados.add(tipo.getNome());
            }
        }

        AuditContextHolder.setFriendlyId(String.valueOf(sub.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarStatusSubcategoria(
                sub.getNome(), statusAnterior, ativo, tiposAfetados
        ));

        // Invalida caches de Subcategoria após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(sub));
    }

    /**
     * ALTERAR O STATUS (ATIVO/INATIVO) DE UM TIPO DE SERVIÇO
    */
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Tipo de Serviço")
    public void alterarStatusTipoServico(Integer id, boolean ativo) {
        TipoServico tipo = tipoServicoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de serviço não encontrado com o ID: " + id));

        if (ativo) {
            if (!tipo.getSubcategoria().isAtivo()) {
                throw new BusinessException("Não é possível habilitar a Subcategoria <strong>'"
                        + tipo.getNome().toUpperCase() + "'</strong> pois a Categoria <strong>'"
                        + tipo.getSubcategoria().getNome().toUpperCase() + "'</strong> a qual ela pertence está desabilitada.");
            }
            if (!tipo.getCategoria().isAtivo()) {
                throw new BusinessException("Não é possível habilitar a Subcategoria <strong>'"
                        + tipo.getNome().toUpperCase() + "'</strong> pois a Categoria <strong>'"
                        + tipo.getSubcategoria().getNome().toUpperCase() + "'</strong> a qual ela pertence está desabilitada.");
            }
        }

        boolean statusAnterior = tipo.isAtivo();
        tipo.setAtivo(ativo);
        tipo.setInativadoPorCascata(false); // Ação manual explícit

        tipoServicoRepository.save(tipo);

        AuditContextHolder.setFriendlyId(String.valueOf(tipo.getId()));
        AuditContextHolder.setLogDetalhes(CatalogoAuditHelper.formatarStatusTipoServico(
                tipo.getNome(), statusAnterior, ativo
        ));

        // Invalida caches de TipoServico após commit do toggle de status
        eventPublisher.publishEvent(new EntityChangeEvent(tipo));
    }

    /**
     * MÉTODOS PRIVADOS
     */

    // Mapeia a entidade Categoria o Record CategoriaDemandaResponseDTO
    private CategoriaDemandaResponseDTO toCategoriaDTO(CategoriaDemanda cat) {
        return new CategoriaDemandaResponseDTO(
                cat.getId(),
                cat.getNome(),
                cat.getDescricao(),
                cat.isAtivo(),
                cat.getOrdemExibicao()
        );
    }

    /**
     * Mapeia a entidade Tipo Servico para o Record TipoServicoResponseDTO,
     * navegando pelo relacionamento com Subcategoria de forma segura.
     */
    private TipoServicoResponseDTO toTipoDTO(TipoServico tipo) {
        return new TipoServicoResponseDTO(
                tipo.getId(),
                tipo.getCategoria().getId(),
                tipo.getCategoria().getNome(),
                tipo.getSubcategoria().getId(),
                tipo.getSubcategoria().getNome(),
                tipo.getNome(),
                tipo.getDescricao(),
                tipo.isAtivo(),
                tipo.getOrdemExibicao()
        );
    }

    /**
     * Mapeia a entidade Subcategoria para o Record SubcategoriaResponseDTO,
     * navegando pelo relacionamento com Categoria de forma segura.
     */
    private SubcategoriaResponseDTO toSubcategoriaDTO(Subcategoria sub) {
        return new SubcategoriaResponseDTO(
                sub.getId(),
                sub.getCategoria().getId(),
                sub.getCategoria().getNome(),
                sub.getNome(),
                sub.getDescricao(),
                sub.isAtivo(),
                sub.getOrdemExibicao(),
                sub.getPrazoEstimadoDias(),
                sub.isRequerTombamento()
        );
    }

    /**
     * Helper privado compartilhado entre atualizarCategoria e alterarStatusCategoria
     * para evitar self-invocation em méthod @Auditable e retornar os itens afetados em cascata.
     */
    private CatalogoAuditHelper.CascataResumo aplicarStatusCategoriaComCascata(CategoriaDemanda categoria, boolean ativo) {
        categoria.setAtivo(ativo);
        categoriaRepository.save(categoria);

        List<String> subcategoriasAfetadas = new ArrayList<>();
        List<String> tiposAfetados = new ArrayList<>();

        if (!ativo) {
            List<Subcategoria> subcategoriasAtivas = subcategoriaRepository.findByCategoriaIdAndAtivoTrue(categoria.getId());
            for (Subcategoria sub : subcategoriasAtivas) {
                sub.setAtivo(false);
                sub.setInativadoPorCascata(true);
                subcategoriaRepository.save(sub);
                subcategoriasAfetadas.add(sub.getNome());

                List<TipoServico> tiposAtivos = tipoServicoRepository.findBySubcategoriaIdAndAtivoTrue(sub.getId());
                for (TipoServico tipo : tiposAtivos) {
                    tipo.setAtivo(false);
                    tipo.setInativadoPorCascata(true);
                    tipoServicoRepository.save(tipo);
                    tiposAfetados.add(tipo.getNome());
                }
            }
        } else {
            List<Subcategoria> subcategoriasParaRestaurar =
                    subcategoriaRepository.findByCategoriaIdAndInativadoPorCascataTrue(categoria.getId());
            for (Subcategoria sub : subcategoriasParaRestaurar) {
                sub.setAtivo(true);
                sub.setInativadoPorCascata(false);
                subcategoriaRepository.save(sub);
                subcategoriasAfetadas.add(sub.getNome());

                List<TipoServico> tiposParaRestaurar =
                        tipoServicoRepository.findBySubcategoriaIdAndInativadoPorCascataTrue(sub.getId());
                for (TipoServico tipo : tiposParaRestaurar) {
                    tipo.setAtivo(true);
                    tipo.setInativadoPorCascata(false);
                    tipoServicoRepository.save(tipo);
                    tiposAfetados.add(tipo.getNome());
                }
            }
        }

        return new CatalogoAuditHelper.CascataResumo(subcategoriasAfetadas, tiposAfetados);
    }

}
