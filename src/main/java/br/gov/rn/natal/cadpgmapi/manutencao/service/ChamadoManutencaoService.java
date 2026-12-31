package br.gov.rn.natal.cadpgmapi.manutencao.service;

import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ForbiddenException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.*;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.*;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.event.ChamadoResponsavelAlteradoEvent;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.request.*;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.*;
import br.gov.rn.natal.cadpgmapi.manutencao.listener.ChamadoNotificationListener;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.*;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.specification.ChamadoManutencaoSpecification;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.AuthenticatedUserPrincipal;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ChamadoManutencaoService {
    private static final Set<String> PERFIS_VISAO_IRRESTRITA_FILHA = Set.of(
            SecurityRoles.ADMIN,
            SecurityRoles.ADMIN_DAGLC
    );

    private final ChamadoManutencaoRepository chamadoRepository;
    private final HistoricoChamadoRepository historicoRepository;
    private final SalaRepository salaRepository;
    private final CategoriaRepository categoriaRepository;
    private final SubcategoriaRepository subcategoriaRepository;
    private final TipoServicoRepository tipoServicoRepository;
    private final UsuarioRepository usuarioRepository;
    private final RequisicaoEcidadeService requisicaoEcidadeService;
    private final ApplicationEventPublisher eventPublisher;
    private final ChamadoProtocoloGeneratorService protocoloGeneratorService;

    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO abrirChamado(AberturaChamadoRequestDTO dto) {

        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();

        Usuario solicitante = usuarioRepository.getReferenceById(principal.id());

        // 1. Validação de Localização (Sala / Outro Local)
        Sala sala = null;

        if (dto.salaId() != null) {
            sala = salaRepository.findById(dto.salaId())
                    .orElseThrow(() -> new ResourceNotFoundException("Sala selecionada não encontrada."));

            if (!sala.isAtivo()) {
                throw new BusinessException("A sala selecionada está inativa.");
            }

            if (sala.getAndar() != dto.andar()) {
                throw new BusinessException("A sala informada não pertence ao andar selecionado.");
            }

        } else {
            if (dto.localDescricao() == null || dto.localDescricao().trim().isBlank()) {
                throw new BusinessException("""
                        A descrição do local é obrigatória
                        quando a opção <strong>(Outro)</strong> for selecionada.
                        """);
            }
        }

        // 2. Validação da Hierarquia Tripla em Cascata
        // 2.1 Categoria
        CategoriaDemanda categoria = categoriaRepository.findById(dto.categoriaId())
                .orElseThrow(() -> new ResourceNotFoundException("Categoria informada não encontrada."));

        if (!categoria.isAtivo()) {
            throw new BusinessException("A categoria selecionada encontra-se inativa.");
        }

        // 2.2 Subcategoria
        Subcategoria subcategoria = subcategoriaRepository.findById(dto.subcategoriaId())
                .orElseThrow(() -> new ResourceNotFoundException("Subcategoria informada não encontrada."));

        if (!subcategoria.isAtivo()) {
            throw new BusinessException("A subcategoria selecionada encontra-se inativa.");
        }

        if (!subcategoria.getCategoria().getId().equals(categoria.getId())) {
            throw new BusinessException(String.format(
                    "A subcategoria '%s' (ID: %d) não pertence à categoria '%s' (ID: %d).",
                    subcategoria.getNome(), subcategoria.getId(), categoria.getNome(), categoria.getId()
            ));
        }

        // 2.3 Tipo de Serviço
        TipoServico tipoServico = tipoServicoRepository.findById(dto.tipoServicoId())
                .orElseThrow(() -> new ResourceNotFoundException("Tipo de serviço não encontrado."));

        if (!tipoServico.isAtivo()) {
            throw new BusinessException("O tipo de serviço selecionado encontra-se inativo.");
        }

        if (!tipoServico.getSubcategoria().getId().equals(subcategoria.getId())) {
            throw new BusinessException(String.format(
                    "O tipo de serviço '%s' (ID: %d) não pertence à subcategoria '%s' (ID: %d).",
                    tipoServico.getNome(), tipoServico.getId(), subcategoria.getNome(), subcategoria.getId()
            ));
        }

        // 3. Validação do Prazo de Conclusão (Data limite maior ou igual Data de Abertura)
        LocalDate hoje = LocalDate.now();
        if (dto.prazoConclusao() != null) {
            if (dto.prazoConclusao().isBefore(hoje)) {
                throw new BusinessException(String.format(
                        "O prazo de conclusão informado (%s) não pode ser anterior à data de abertura do chamado (%s).",
                        dto.prazoConclusao(), hoje
                ));
            }
        }

        // 4. Validação Condicional de Tombamento/Mobiliário
        if (subcategoria.isRequerTombamento() && (dto.movelRelacionado() == null || dto.movelRelacionado().trim().isBlank())) {
            throw new BusinessException(String.format(
                    "Para a subcategoria '%s', é obrigatório informar o número do tombo/patrimônio do móvel.",
                    subcategoria.getNome()
            ));
        }
        // 5. Persistência do Chamado com os novos campos
        // Gera protocolo atômico no MariaDB sem synchronized (sem Virtual Thread Pinning)
        String protocolo = protocoloGeneratorService.gerarProximoProtocolo();

        ChamadoManutencao chamado = ChamadoManutencao.builder()
                .protocolo(protocolo)
                .solicitante(solicitante)
                .andar(dto.andar())
                .sala(sala)
                .localDescricao(sala == null ? dto.localDescricao().trim() : null)
                .categoria(categoria)
                .subcategoria(subcategoria)
                .tipoServico(tipoServico)
                .descricao(dto.descricao().trim())
                .prioridade(dto.prioridade() != null ? dto.prioridade() : PrioridadeChamado.MEDIA)
                .prazoConclusao(dto.prazoConclusao())
                .movelRelacionado(dto.movelRelacionado() != null
                        && !dto.movelRelacionado().trim().isBlank()
                        ? dto.movelRelacionado().trim() : null
                )
                .estado(EstadoChamado.ABERTO)
                .build();

        chamado = chamadoRepository.save(chamado);

        // Registro Append-Only na Timeline
        HistoricoChamado historico = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(EventoHistoricoChamado.CRIACAO)
                .estadoAnterior(null)
                .estadoNovo(EstadoChamado.ABERTO)
                .ator(solicitante)
                .observacao(String.format(
                        "Abertura do chamado pelo solicitante. Prioridade: %s. Prazo estimado: %s.",
                        chamado.getPrioridade().getRotulo(),
                        chamado.getPrazoConclusao() != null ? chamado.getPrazoConclusao().format(
                                DateTimeFormatter.ofPattern("dd/MM/yyyy")
                        ) : "Não informado"
                ))
                .build();
        historicoRepository.save(historico);

        // REGISTRO NO FLUXO DE AUDITORIA GERAL (PGM)
        String localExibicao = (sala != null) ? sala.getNumeroIdentificacao() : dto.localDescricao().trim();
        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        AuditContextHolder.setLogDetalhes(String.format(
                "ABERTURA: Chamado aberto com protocolo %s. " +
                        "Demanda: '%s' - '%s'. " +
                        "Local: %s. " +
                        "Tipo de Serviço: %s. " +
                        "Prioridade: %s. " +
                        "Andar: %s. " +
                        "Solicitante: %s.",
                chamado.getProtocolo(),
                categoria.getNome(),
                subcategoria.getNome(),
                localExibicao,
                tipoServico.getNome(),
                chamado.getPrioridade().getRotulo(),
                chamado.getAndar().getRotulo(),
                principal.displayName()
        ));

        // Invalida cache de Chamado após o commit de criação de um novo chamado
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        return buscarDetalhes(chamado.getId());
    }

    @Transactional(readOnly = true)
    public Page<ChamadoResumoResponseDTO> listarMeusChamados(Pageable pageable) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();

        return chamadoRepository.findBySolicitanteId(principal.id(), pageable)
                .map(this::toResumoDTO);
    }

    @Transactional(readOnly = true)
    public Page<ChamadoResumoResponseDTO> listarFilaGeral(
            EstadoChamado estado,
            Integer categoriaId,
            Integer tipoServicoId,
            AndarCodigo andar,
            Integer salaId,
            Integer responsavelId,
            Pageable pageable
    ) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        /**
         * Identifica se o usuário autenticado possui o perfil 'admin' ou 'admin-daglc" para exibir todos
         * os registros independente do estado, mantendo a restrição para os demais perfis.
         */
        boolean visualizarTodos = possuiVisaoIrrrestritaFitla(principal);

        Specification<ChamadoManutencao> spec = ChamadoManutencaoSpecification.filaGeral(
                principal.id(),
                visualizarTodos,
                estado,
                categoriaId,
                tipoServicoId,
                andar,
                salaId,
                responsavelId
        );

        return chamadoRepository.findAll(spec, pageable).map(this::toResumoDTO);
    }


    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO atualizarDadosAdministrativos(Integer id, AtualizarDadosAdministrativosRequestDTO dto) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario ator = usuarioRepository.getReferenceById(principal.id());

        ChamadoManutencao chamado = chamadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado não encontrado: " + id));

        if (chamado.getEstado().isFinalizado()) {
            throw new BusinessException("""
                    Não é possível alterar dados administrativos de
                    um chamado que já se encontra %s.
                    """.formatted(chamado.getEstado().getRotulo()).strip()
            );
        }

        List<String> alteracoes = new ArrayList<>();

        // 1. Atualização de Prioridade
        if (dto.prioridade() != null && dto.prioridade() != chamado.getPrioridade()) {
            alteracoes.add(String.format("Prioridade alterada de '%s' para '%s'",
                    chamado.getPrioridade().getRotulo(), dto.prioridade().getRotulo()));
            chamado.setPrioridade(dto.prioridade());
        }

        // 2. Validação e atualização do Prazo de Conclusão (Não retroativo à abertura)
        if (dto.prazoConclusao() != null && !dto.prazoConclusao().equals(chamado.getPrazoConclusao())) {
            LocalDate dataCriacao = chamado.getCriadoEm().toLocalDate();

            if (dto.prazoConclusao().isBefore(dataCriacao)) {
                throw new BusinessException(String.format(
                        "O prazo de conclusão informado (%s) não pode ser anterior à data de abertura do chamado (%s).",
                        dto.prazoConclusao(), dataCriacao
                ));
            }
            alteracoes.add(String.format("Prazo de conclusão alterado para %s", dto.prazoConclusao()));
            chamado.setPrazoConclusao(dto.prazoConclusao());
        }

        // 3. Validação e atualização de Tombamento (Móvel Relacionado)
        if (dto.movelRelacionado() != null) {
            String tomboLimpo = dto.movelRelacionado().trim();

            if (chamado.getSubcategoria().isRequerTombamento() && tomboLimpo.isBlank()) {
                throw new BusinessException("""
                        Para a subcategoria <strong>(%s)</strong>, é obrigatório 
                        informar número do tombo/patrimônio do móvel."
                        """.formatted(chamado.getSubcategoria().getNome()).strip()

                );
            }

            String novoTombo = tomboLimpo.isBlank() ? null : tomboLimpo;

            if ((novoTombo != null && !novoTombo.equals(chamado.getMovelRelacionado())) ||
                    (novoTombo == null && chamado.getMovelRelacionado() != null)) {

                alteracoes.add(String.format("Móvel/Tombo atualizado para '%s'", novoTombo != null
                        ? novoTombo
                        : "Não informado")
                );

                chamado.setMovelRelacionado(novoTombo);
            }
        }

        // 4. Atualização de Requisições e-Cidade
        if (dto.numerosRequisicaoEcidade() != null && !dto.numerosRequisicaoEcidade().isEmpty()) {
            requisicaoEcidadeService.vincularRequisicoes(chamado.getId(), dto.numerosRequisicaoEcidade());
            alteracoes.add("Requisições e-Cidade vinculadas: " + String.join(", ", dto.numerosRequisicaoEcidade()));
        }

        // Se nenhum campo mudou, retorna o detalhe sem escrita redundante
        if (alteracoes.isEmpty()) {
            return buscarDetalhes(id);
        }

        chamadoRepository.save(chamado);

        String resumoAlteracoes = String.join("; ", alteracoes);

        // Registro na Timeline do Chamado (Histórico)
        HistoricoChamado historico = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(EventoHistoricoChamado.ATRIBUICAO)
                .estadoAnterior(chamado.getEstado())
                .estadoNovo(chamado.getEstado())
                .ator(ator)
                .observacao("Atualização administrativa: " + resumoAlteracoes)
                .build();
        historicoRepository.save(historico);

        // Registro de Auditoria Geral PGM
        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        AuditContextHolder.setLogDetalhes(String.format(
                "ATUALIZAÇÃO ADMINISTRATIVA: Chamado %s atualizado por %s. Detalhes: %s.",
                chamado.getProtocolo(),
                principal.displayName(),
                resumoAlteracoes
        ));

        // Invalida cache de Chamado após commit de atualização
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        return buscarDetalhes(id);
    }

    @Transactional(readOnly = true)
    public ChamadoDetalheResponseDTO buscarDetalhes(Integer id) {
        ChamadoManutencao chamado = chamadoRepository.findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado de manutenção não encontrado: " + id));

        List<HistoricoChamadoResponseDTO> historico = historicoRepository.findByChamadoIdOrderByDataHoraAsc(id)
                .stream()
                .map(this::toHistoricoDTO)
                .toList();

        return toDetalheDTO(chamado, historico);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO atribuirResponsavel(Integer id, AtribuicaoChamadoRequestDTO dto) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario ator = usuarioRepository.getReferenceById(principal.id());

        ChamadoManutencao chamado = chamadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado não encontrado: " + id));

        if (chamado.getEstado().isFinalizado()) {
            throw new BusinessException("""
                    Não é possível atribuir um chamado já finalizado (%s).
                    """.formatted(chamado.getEstado().getRotulo()).strip()
            );
        }

        validarReatribuicaoDeResponsavel(chamado, principal.id(), dto.responsavelId());

        Usuario novoResponsavel = usuarioRepository.findById(dto.responsavelId())
                .orElseThrow(() -> new ResourceNotFoundException("Responsável informado não encontrado."));

        if (!novoResponsavel.isEnabled()) {
            throw new BusinessException("O responsável selecionado está desativado no sistema.");
        }

        // Validação: Somente servidores com perfil 'almoxarifado' podem receber atribuição
        boolean isAlmoxarifado = novoResponsavel.getAuthorities().stream()
                .anyMatch(a -> Objects.requireNonNull(a.getAuthority()).equalsIgnoreCase(SecurityRoles.ALMOXARIFADO));

        if (!isAlmoxarifado) {
            throw new BusinessException("""
                    O usuário selecionado não possui o perfil
                    <strong>(Almoxarifado)</strong> para receber atribuição.
                    """);
        }

        Usuario responsavelAnterior = chamado.getResponsavel();
        EstadoChamado estadoAnterior = chamado.getEstado();

        Integer responsavelAnteriorId = (responsavelAnterior != null) ? responsavelAnterior.getId() : null;
        String responsavelAnteriorUserName = (responsavelAnterior != null) ? responsavelAnterior.getUsername() : null;

        boolean mudouResponsavel = !Objects.equals(responsavelAnteriorId, novoResponsavel.getId());
        boolean isReatribuicao = (estadoAnterior != EstadoChamado.ABERTO && responsavelAnterior != null);

        EventoHistoricoChamado evento = (estadoAnterior == EstadoChamado.ABERTO)
                ? EventoHistoricoChamado.ATRIBUICAO
                : EventoHistoricoChamado.REATRIBUICAO;

        chamado.setEstado(EstadoChamado.ATRIBUIDO);
        chamado.setResponsavel(novoResponsavel);

        if (chamado.getAtribuidoEm() == null) {
            chamado.setAtribuidoEm(LocalDateTime.now());
        }

        chamadoRepository.save(chamado);

        HistoricoChamado hist = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(evento)
                .estadoAnterior(estadoAnterior)
                .estadoNovo(EstadoChamado.ATRIBUIDO)
                .responsavelAnterior(responsavelAnterior)
                .responsavelNovo(novoResponsavel)
                .ator(ator)
                .observacao(dto.observacao())
                .build();
        historicoRepository.save(hist);

        // REGISTRO NO FLUXO DE AUDITORIA GERAL (PGM)
        String obsAuditoria = (dto.observacao() != null && !dto.observacao().isBlank())
                ? dto.observacao().trim()
                : "Sem observação";

        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        if (isReatribuicao) {
            AuditContextHolder.setLogDetalhes(String.format(
                    "REATRIBUIÇÃO: Chamado %s reatribuído de '%s' para '%s' pelo operador '%s'. Observação: %s.",
                    chamado.getProtocolo(),
                    responsavelAnterior.getName(),
                    novoResponsavel.getName(),
                    principal.displayName(),
                    obsAuditoria
            ));
        } else {
            AuditContextHolder.setLogDetalhes(String.format(
                    "ATRIBUIÇÃO: Chamado %s atribuído ao responsável '%s' pelo operador '%s'. Observação: %s.",
                    chamado.getProtocolo(),
                    novoResponsavel.getName(),
                    ator.getName(),
                    obsAuditoria
            ));
        }

        // Invalida cache de Chamado após commit de atribuição de responsável pelo chamado
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        // Dispara evento tipado somente quando há troca/atribuição real de responsável
        if (mudouResponsavel) {
            TipoNotificacaoResponsavel tipoNotificacao = (responsavelAnteriorId == null)
                    ? TipoNotificacaoResponsavel.ATRIBUICAO
                    : TipoNotificacaoResponsavel.REATRIBUICAO;

            eventPublisher.publishEvent(new ChamadoResponsavelAlteradoEvent(
                    chamado.getId(),
                    chamado.getProtocolo(),
                    tipoNotificacao,
                    responsavelAnteriorId,
                    responsavelAnteriorUserName,
                    novoResponsavel.getId(),
                    novoResponsavel.getUsername(),
                    novoResponsavel.getName(),
                    principal.id(),
                    principal.userName(),
                    principal.displayName(),
                    LocalDateTime.now()
            ));
        }

        return buscarDetalhes(id);
    }

    @Transactional(readOnly = true)
    @Cacheable(CacheNames.MANUTENCAO_RESPONSAVEIS)
    public List<ResponsavelComboResponseDTO> listarResponsaveisDisponiveis() {
        return usuarioRepository.findUsuariosAptosAtribuicaoManutencao();
    }

    @Transactional(readOnly = true)
    public ResumoChamadosResponsavelResponseDTO obterResumoChamadosResponsavel() {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        ResumoChamadosResponsavelResponseDTO resumo = chamadoRepository.contarResumoAtivosPorResponsavel(
                principal.id(),
                ChamadoNotificationListener.ESTADOS_ATIVOS_RESPONSAVEL
        );
        return resumo != null ? resumo : ResumoChamadosResponsavelResponseDTO.vazio(principal.id());
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO iniciarAtendimento(Integer id, IniciarAtendimentoRequestDTO dto) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario ator = usuarioRepository.getReferenceById(principal.id());

        ChamadoManutencao chamado = chamadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado não encontrado: " + id));

        if (!chamado.getEstado().podeTransicionarPara(EstadoChamado.EM_ATENDIMENTO)) {
            throw new BusinessException("""
                    Transição não permitida:
                    O chamado está <strong>(%s)</strong> e não pode ser iniciado.
                    """.formatted(chamado.getEstado().getRotulo()).strip());
        }

        // Validação de Regra de Negócio: Tipo de Executor obrigatório
        if (dto == null || dto.tipoExecutor() == null) {
            throw new BusinessException("O tipo de executor é obrigatório ao iniciar o atendimento.");
        }
        // Validação de Regra de Negócio: Campo obrigatório se OUTROS
        if (dto.tipoExecutor() == TipoExecutorChamado.OUTROS && (
                dto.outroExecutor() == null || dto.outroExecutor().trim().isBlank())
        ) {
            throw new BusinessException("""
                    Informe quem será o executor da demanda 
                    quando a opção selecionada for <strong>(Outros)</strong>.
                    """);
        }

        chamado.setEstado(EstadoChamado.EM_ATENDIMENTO);
        chamado.setIniciadoEm(LocalDateTime.now());
        chamado.setTipoExecutor(dto.tipoExecutor());
        chamado.setOutroExecutor(dto.tipoExecutor() == TipoExecutorChamado.OUTROS ? dto.outroExecutor().trim() : null);

        chamadoRepository.save(chamado);

        HistoricoChamado hist = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(EventoHistoricoChamado.INICIO_ATENDIMENTO)
                .estadoAnterior(EstadoChamado.ATRIBUIDO)
                .estadoNovo(EstadoChamado.EM_ATENDIMENTO)
                .responsavelAnterior(chamado.getResponsavel())
                .responsavelNovo(chamado.getResponsavel())
                .ator(ator)
                .observacao(dto.observacao())
                .build();
        historicoRepository.save(hist);

        // REGISTRO NO FLUXO DE AUDITORIA GERAL (PGM)
        String obsInicio = dto.observacao() != null && !dto.observacao().isBlank()
                ? dto.observacao().trim()
                : "Sem observação";
        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        AuditContextHolder.setLogDetalhes(String.format(
                "INÍCIO DE ATENDIMENTO: Execução dos serviços iniciada no chamado %s pelo operador '%s'. Observações iniciais: %s.",
                chamado.getProtocolo(),
                principal.displayName(),
                obsInicio
        ));

        // Invalida caches de Chamado após commit de inicio de atendimento
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        return buscarDetalhes(id);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO concluirAtendimento(Integer id, ConcluirChamadoRequestDTO dto) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario ator = usuarioRepository.getReferenceById(principal.id());

        ChamadoManutencao chamado = chamadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado não encontrado: " + id));

        if (!chamado.getEstado().podeTransicionarPara(EstadoChamado.CONCLUIDO)) {
            throw new BusinessException("""
                    Transição não permitida:
                    Apenas chamados em atendimento podem ser concluídos.
                """);
        }

        chamado.setEstado(EstadoChamado.CONCLUIDO);
        chamado.setConcluidoEm(LocalDateTime.now());

        // Vinculação de requisições e-Cidade no encerramento
        if (dto != null && dto.numerosRequisicaoEcidade() != null && !dto.numerosRequisicaoEcidade().isEmpty()) {
            requisicaoEcidadeService.vincularRequisicoes(chamado.getId(), dto.numerosRequisicaoEcidade());
        }

        chamadoRepository.save(chamado);

        HistoricoChamado hist = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(EventoHistoricoChamado.CONCLUSAO)
                .estadoAnterior(EstadoChamado.EM_ATENDIMENTO)
                .estadoNovo(EstadoChamado.CONCLUIDO)
                .responsavelAnterior(chamado.getResponsavel())
                .responsavelNovo(chamado.getResponsavel())
                .ator(ator)
                .observacao(dto != null ? dto.observacao() : null)
                .build();
        historicoRepository.save(hist);

        // REGISTRO NO FLUXO DE AUDITORIA GERAL (PGM)
        String laudoConclusao = (dto != null && dto.observacao() != null && !dto.observacao().isBlank())
                ? dto.observacao().trim()
                : "Sem laudo informado";

        List<RequisicaoEcidadeResponseDTO> reqs = requisicaoEcidadeService.listarPorChamado(chamado.getId());
        String infoEcidade = !reqs.isEmpty()
                ? " | Reqs. e-Cidade: " + reqs.stream().map(RequisicaoEcidadeResponseDTO::numeroRequisicao).collect(java.util.stream.Collectors.joining(", "))
                : "";

        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        AuditContextHolder.setLogDetalhes(String.format(
                "CONCLUSÃO: Serviços concluídos no chamado %s pelo operador '%s'. Laudo/Observação: %s. eCidade: %s.",
                chamado.getProtocolo(),
                principal.displayName(),
                laudoConclusao,
                infoEcidade
        ));

        // Invalida caches de Chamado após commit de conclusão de chamado
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        // Notifica responsável (silencioso) para decrementar o badge ao concluir
        Usuario responsavel = chamado.getResponsavel();

        if (responsavel != null) {
            eventPublisher.publishEvent(new ChamadoResponsavelAlteradoEvent(
                    chamado.getId(),
                    chamado.getProtocolo(),
                    TipoNotificacaoResponsavel.ATUALIZACAO_CARGA_CONCLUSAO,
                    responsavel.getId(),
                    responsavel.getUsername(),
                    null,
                    null,
                    null,
                    principal.id(),
                    principal.userName(),
                    principal.displayName(),
                    LocalDateTime.now()
            ));
        }

        return buscarDetalhes(id);
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Chamado de Manutenção")
    public ChamadoDetalheResponseDTO cancelarChamado(Integer id, CancelarChamadoRequestDTO dto) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario autenticado = usuarioRepository.getReferenceById(principal.id());

        ChamadoManutencao chamado = chamadoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Chamado com ID " + id + " não encontrado."));

        if (chamado.getEstado().isFinalizado()) {
            throw new BusinessException("""
                    Não é possível cancelar um chamado que já se encontra %s.
                    """.formatted(chamado.getEstado().getRotulo()).strip()
            );
        }

        boolean isSolicitante = chamado.getSolicitante().getId().equals(principal.id());


        boolean isTramitador = principal.authorities().stream()
                .anyMatch(a -> Objects.requireNonNull(a.getAuthority()).equalsIgnoreCase(SecurityRoles.TRAMITADOR));

        // Regra de Negócio de Cancelamento:
        // - Se ABERTO: Solicitante ou Tramitador podem cancelar.
        // - Se DIFERENTE DE ABERTO: SOMENTE Tramitador pode cancelar.
        if (chamado.getEstado() == EstadoChamado.ABERTO) {

            if (!isSolicitante && !isTramitador) {
                throw new ForbiddenException("""
                        Apenas o próprio solicitante ou um usuário
                        tramitador pode cancelar um chamado aberto.
                        """);
            }
        } else {

            if (!isTramitador) {
                throw new ForbiddenException("""
                        Apenas usuários com o perfil <strong>(tramitador)</strong> têm 
                        permissão para cancelar chamados em andamento.
                        """);
            }
        }

        String papelAtor = isSolicitante ? "Solicitante" : "Tramitador";

        EstadoChamado estadoAnt = chamado.getEstado();
        chamado.setEstado(EstadoChamado.CANCELADO);
        chamado.setCanceladoEm(LocalDateTime.now());
        chamado.setMotivoCancelamento(dto.motivo().trim());
        chamadoRepository.save(chamado);

        HistoricoChamado hist = HistoricoChamado.builder()
                .chamado(chamado)
                .evento(EventoHistoricoChamado.CANCELAMENTO)
                .estadoAnterior(estadoAnt)
                .estadoNovo(EstadoChamado.CANCELADO)
                .ator(autenticado)
                .observacao("Motivo: " + dto.motivo().trim())
                .build();
        historicoRepository.save(hist);

        // REGISTRO NO FLUXO DE AUDITORIA GERAL (PGM)
        AuditContextHolder.setFriendlyId(chamado.getProtocolo());
        AuditContextHolder.setLogDetalhes(String.format(
                "CANCELAMENTO: Chamado %s cancelado no estado '%s' por '%s' (%s). Motivo: %s.",
                chamado.getProtocolo(),
                estadoAnt.getRotulo(),
                principal.displayName(),
                papelAtor,
                dto.motivo().trim()
        ));

        // Invalida caches de Chamado após commit de cancelamento de chamado
        eventPublisher.publishEvent(new EntityChangeEvent(chamado));

        // Notifica responsável (silencioso) para decrementar o badge ao cancelar
        Usuario responsavel = chamado.getResponsavel();

        if (responsavel != null) {
            eventPublisher.publishEvent(new ChamadoResponsavelAlteradoEvent(
                    chamado.getId(),
                    chamado.getProtocolo(),
                    TipoNotificacaoResponsavel.ATUALIZACAO_CARGA_CANCELAMENTO,
                    responsavel.getId(),
                    responsavel.getUsername(),
                    null,
                    null,
                    null,
                    principal.id(),
                    principal.userName(),
                    principal.displayName(),
                    LocalDateTime.now()
            ));
        }

        return buscarDetalhes(id);
    }

    /**
     * MÉTODOS AUXILIARES PRIVADOS
     */

    // Busca o usuário autenticado
    private  AuthenticatedUserPrincipal getUsuarioAutenticado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth == null || !auth.isAuthenticated()) {
            throw new ForbiddenException("Usuário não autenticado no contexto de segurança.");
        }

        if (auth.getPrincipal() instanceof AuthenticatedUserPrincipal principal) {
            return principal;
        }

        if (auth.getPrincipal() instanceof Usuario usuario) {
            return AuthenticatedUserPrincipal.from(usuario);
        }

        throw new ForbiddenException("Usuário não autenticado no contexto de segurança.");
    }

    // Verifica se o usuário possui autoridade 'admin' ou 'admin-daglc'
    private boolean possuiVisaoIrrrestritaFitla(AuthenticatedUserPrincipal usuario) {
        if(usuario == null || usuario.getAuthorities() == null) return false;

        return usuario.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .map(authority -> authority.toLowerCase(Locale.ROOT))
                .anyMatch(PERFIS_VISAO_IRRESTRITA_FILHA::contains);
    }

    // Validas as permissões do usuário logado para acesso aos recursos
    private void validarPermissao(String authority) {
        AuthenticatedUserPrincipal principal = getUsuarioAutenticado();
        Usuario user = usuarioRepository.getReferenceById(principal.id());

        boolean hasAuth = principal.authorities().stream()
                .anyMatch(a -> Objects.requireNonNull(a.getAuthority()).equalsIgnoreCase(authority) || a.getAuthority().equalsIgnoreCase("admin"));

        if (!hasAuth) {
            throw new ForbiddenException("Acesso negado: Requer autoridade " + authority);
        }
    }

    // Gera um número único para o registro de protocolo
    /**
     * private synchronized String gerarProtocoloUnico() {
        LocalDateTime agora = LocalDateTime.now();
        String dataBase = agora.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        long sequencialDia = chamadoRepository.countChamadosCriadosApos(LocalDate.now().atStartOfDay()) + 1;
        return String.format("MAN-%s-%04d", dataBase, sequencialDia);
    }
     */

    /**
     * Valida as restrições de reatribuição de responsável (retorna HTTP 409 via BusinessException):
     * - Item 1: usuário que já é responsável não pode reatribuir o chamado para si mesmo.
     * - Item 2: quando o chamado ainda não possui responsável (ABERTO), a auto-atribuição inicial é permitida.
     * - Item 3: qualquer operador (mesmo terceiro) não pode reatribuir para quem já é o responsável atual,
     *           evitando regressão silenciosa de EM_ATENDIMENTO -> ATRIBUIDO e histórico/auditoria duplicados.
     */
    private void validarReatribuicaoDeResponsavel(
            ChamadoManutencao chamado,
            Integer usuarioLogadoId,
            Integer novoResponsavelId
    ) {
        // Chamado ainda sem responsável (estado ABERTO): permite atribuição inicial inclusive para si mesmo (item 2)
        if (chamado.getResponsavel() == null) {
            return;
        }

        // Item 1: auto-reatribuição pelo próprio responsável atual
        if (chamado.isResponsavelAtual(usuarioLogadoId)
                && Objects.equals(usuarioLogadoId, novoResponsavelId)) {
            throw new BusinessException("""
                    <strong>Operação não permitida:</strong>
                    Você já é o responsável pelo atual chamado
                    <strong>(%s)</strong>
                    e não pode redistribuí-lo para si mesmo.
                    Selecione outro usuário.
                    """.formatted(chamado.getProtocolo()).strip()
            );
        }

        // Item 3: terceiro operador tentando manter o mesmo responsável já vinculado
        if (chamado.isResponsavelAtual(novoResponsavelId)) {
            throw new BusinessException("""
                    <strong>Operação não permitida:</strong>
                    Você já é o responsável pelo atual chamado
                    <strong>(%s)</strong>
                    e não pode redistribuí-lo para si mesmo.
                    Selecione outro usuário.
                    """.formatted(chamado.getProtocolo()).strip()
            );
        }
    }

    private ChamadoResumoResponseDTO toResumoDTO(ChamadoManutencao c) {
        String local = (c.getSala() != null) ? c.getSala().getNumeroIdentificacao() : c.getLocalDescricao();
        String solicitanteNome = c.getSolicitante().getName();
        String responsavelNome = (c.getResponsavel() != null) ? c.getResponsavel().getName() : "Não atribuído";

        return new ChamadoResumoResponseDTO(
                c.getId(),
                c.getProtocolo(),
                c.getAndar(),
                c.getAndar().getRotulo(),
                local,
                c.getSala() != null ? c.getSala().getId() : null,
                c.getCategoria().getNome(),
                c.getTipoServico().getNome(),
                c.getEstado(),
                c.getEstado().getRotulo(),
                solicitanteNome,
                responsavelNome,
                c.getCriadoEm(),
                c.getAtribuidoEm(),
                c.getConcluidoEm()
        );
    }

    private ChamadoDetalheResponseDTO toDetalheDTO(ChamadoManutencao c, List<HistoricoChamadoResponseDTO> historico) {
        return new ChamadoDetalheResponseDTO(
                c.getId(),
                c.getProtocolo(),
                c.getAndar(),
                c.getAndar().getRotulo(),
                c.getSala() != null ? c.getSala().getId() : null,
                c.getSala() != null ? c.getSala().getNumeroIdentificacao() : null,
                c.getLocalDescricao(),
                c.getCategoria().getId(),
                c.getCategoria().getNome(),
                c.getSubcategoria().getId(),
                c.getSubcategoria().getNome(),
                c.getTipoServico().getId(),
                c.getTipoServico().getNome(),
                c.getDescricao(),
                c.getEstado(),
                c.getEstado().getRotulo(),
                c.getPrioridade(),
                c.getPrioridade().getRotulo(),
                c.getPrazoConclusao(),
                c.getMovelRelacionado(),
                (c.getRequisicoesEcidade() != null)
                        ? c.getRequisicoesEcidade().stream().map(requisicaoEcidadeService::toResponseDTO).toList()
                        : List.of(),
                c.getSolicitante().getId(),
                c.getSolicitante().getName(),
                c.getResponsavel() != null ? c.getResponsavel().getId() : null,
                c.getResponsavel() != null ? c.getResponsavel().getName() : null,
                c.getTipoExecutor(),
                c.getTipoExecutor() != null ? c.getTipoExecutor().getRotulo() : null,
                c.getOutroExecutor(),
                c.getCriadoEm(),
                c.getAtribuidoEm(),
                c.getIniciadoEm(),
                c.getConcluidoEm(),
                c.getCanceladoEm(),
                c.getMotivoCancelamento(),
                historico
        );
    }

    private HistoricoChamadoResponseDTO toHistoricoDTO(HistoricoChamado h) {
        return new HistoricoChamadoResponseDTO(
                h.getId(),
                h.getEvento(),
                h.getEvento().getDescricao(),
                h.getEstadoAnterior(),
                h.getEstadoNovo(),
                h.getResponsavelAnterior() != null ? h.getResponsavelAnterior().getName() : null,
                h.getResponsavelNovo() != null ? h.getResponsavelNovo().getName() : null,
                h.getAtor().getName(),
                h.getDataHora(),
                h.getObservacao()
        );
    }
}
