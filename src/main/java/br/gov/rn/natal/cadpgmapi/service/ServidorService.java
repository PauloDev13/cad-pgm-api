package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.audit.utils.AuditDiffUtil;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.ServidorRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.*;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.entity.Status;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.load_pdf.services.DocumentoStorageService;
import br.gov.rn.natal.cadpgmapi.mapper.ServidorMapper;
import br.gov.rn.natal.cadpgmapi.models.ServidorShadowProjection;
import br.gov.rn.natal.cadpgmapi.repository.*;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseGenericService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ServidorService extends BaseGenericService<
        Servidor, ServidorRequestDTO, ServidorResponseDTO, Integer> {
    // Variáveis
    // Logger e TransactionTemplate para isolar I/O do MinIO de transações JPA
    private static final Logger log = LoggerFactory.getLogger(ServidorService.class);

    private final ServidorRepository servidorRepository;
    private final SistemaRepository sistemaRepository;
    private final AliasRepository aliasRepository;
    private final ProcuradorRepository procuradorRepository;
    private final DocumentoStorageService storageService;
    private final SetorRepository setorRepository;
    private final StatusRepository statusRepository;
    private final EntityManager entityManager;
    private final UsuarioRepository usuarioRepository;
    private final TransactionTemplate transactionTemplate;

    // Construtor
    public ServidorService(
            ServidorRepository repository,
            ServidorMapper mapper,
            SistemaRepository sistemaRepository,
            AliasRepository aliasRepository,
            ProcuradorRepository procuradorRepository,
            DocumentoStorageService storageService,
            SetorRepository setorRepository,
            EntityManager entityManager,
            ApplicationEventPublisher eventPublisher,
            StatusRepository statusRepository,
            UsuarioRepository usuarioRepository,
            TransactionTemplate transactionTemplate
    ){
        super(repository, mapper, eventPublisher);
        this.servidorRepository = repository;
        this.sistemaRepository = sistemaRepository;
        this.aliasRepository = aliasRepository;
        this.procuradorRepository = procuradorRepository;
        this.setorRepository = setorRepository;
        this.statusRepository = statusRepository;
        this.entityManager = entityManager;
        this.storageService = storageService;
        this.usuarioRepository = usuarioRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /*================================================================
                        MÉTODOS SOBRESCRITOS
      ================================================================ */

    // Sobrescreve o método para ensinar a classe mãe a deletar sem limpar
    // as tabelas com relacionamento N:N (servidor_sistema, servidor_alias, etc)
    @Override
    protected void performDelete(Servidor entity) {
        // (Ajuste pós-refatoração): o soft delete volta a marcar o servidor com o status
        // 'Inativo' (comportamento original). O status é resolvido PELO NOME na consulta
        // nativa do repositório, sem magic numbers acoplados à ordem do seed (V05).
        servidorRepository.softDeleteByID(entity.getId(), Status.STATUS_INATIVO);

        // Bloqueia automaticamente a conta de usuário associada ao servidor inativado/excluído
        usuarioRepository.findByServidorId(entity.getId()).ifPresent(usuario -> {
            usuario.setActivated(false);
            usuarioRepository.save(usuario);
        });
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.SERVIDORES_SELECT)
    public List<ServidorResponseDTO> findAllSelect() {
        // Bloqueia os registros com excluded = false. Eles não vão na lista
        Specification<Servidor> spec = (root, query, cb) -> cb.isFalse(root.get("excluded"));
        return mapper.toDtoList(servidorRepository.findAll(spec));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.SERVIDORES,
            key = "{'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}"
    )
    public Page<ServidorResponseDTO> findAll(Pageable pageable) {
        // Envia uma instrução direta pro banco: "WHERE excluded = false"
        Specification<Servidor> spec = (root, query, cb) ->
                cb.isFalse(root.get("excluded"));
        return servidorRepository.findAll(spec, pageable).map(mapper::toDto);
    }

    /*==========================================
                    MÉTODOS GET
      ==========================================*/
    // Busca paginada com filtros dinâmicos para registros de Servidores ATIVOS.
    // DEFICIÊNCIA CORRIGIDA (cache): sem a 'key', o Spring usava a chave vazia (SimpleKey.EMPTY) e
    // TODAS as combinações de filtro/paginação retornavam o MESMO resultado da primeira chamada.
    // Agora cada combinação de parâmetros tem sua própria entrada no cache.
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.SERVIDORES,
            key = "{#cpf != null ? #cpf.trim() : '', " +
                    "#matricula != null ? #matricula.trim().toLowerCase() : '', " +
                    "#nome != null ? #nome.trim().toLowerCase() : '', " +
                    "#statusId, #cargoId, #setorId, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}"
    )
    public Page<ServidorResponseDTO> findByFilters(
            String cpf,
            String matricula,
            String nome,
            Integer statusId,
            Integer cargoId,
            Integer setorId,
            Pageable pageable
    ) {
        // BLOCO DA SPECIFICATION: Monta as regras (a "receita" do SQL)
        Specification<Servidor> spec = (root, query, cb) -> {
            // Começa neutro (1=1)
            Predicate predicate = cb.conjunction();

            // Bloqueia os registros com excluded = true. Eles não vão na lista
            predicate = cb.and(predicate, cb.isFalse(root.get("excluded")));

            // Se o CPF for imformado, monta o SQL de busca por CPF
            if (cpf != null && !cpf.trim().isEmpty()) {
                predicate = cb.and(predicate, cb.like(
                        root.get("cpf"), "%" + cpf.trim() + "%")
                );
            }

            // Se a Matrícula for imformada, monta o SQL de busca por matrícula
            if (matricula != null && !matricula.trim().isEmpty()) {
                predicate = cb.and(predicate, cb.like(
                        cb.lower(root.get("matricula")), "%" + matricula.trim().toLowerCase() + "%")
                );
            }

            if (nome!= null && !nome.trim().isEmpty()) {
                predicate = cb.and(
                        predicate, cb.like(
                        cb.lower(root.get("nome")), "%" + nome.trim().toLowerCase() + "%")
                );

            }

            // Se o ID de Status, Cargo e Setor forem imformados,
            // monta o SQL de busca pelo ID de cada um combinados
            if (statusId != null) {
                predicate = cb.and(predicate, cb.equal(root.get("status").get("id"), statusId));
            }

            if (cargoId != null) {
                predicate = cb.and(predicate, cb.equal(root.get("cargo").get("id"), cargoId));
            }

            if (setorId != null) {
                predicate = cb.and(predicate, cb.equal(root.get("setor").get("id"), setorId));
            }

            // Encerra a montagem das regras
            return predicate;
        };

        // BLOCO DE EXECUÇÃO: Vai no banco e converte para DTO
        // O retorno real que vai para o Controller
        return servidorRepository.findAll(spec, pageable)
                .map(mapper::toDto);
    }

    // Busca os Servidores ATIVOS e aniversariantes do mês atual do sistema
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.ANIVERSARIANTES, key = "#month") //Caches para consultas analíticas/relatórios de alta leitura e baixa mutação
    public List<AniversarianteResponseDTO> obterAniversariantesPorMes(Integer month) {
        return servidorRepository.findAniversariantesDoMes(month, Status.STATUS_ATIVO);
    }

    // Busca servidores Ativos para emissão da folha de ponto
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.FOLHA_PONTO,
            key = "#setorIds != null && !#setorIds.isEmpty() ? #setorIds.stream().sorted().toList() : 'todos'"
    )
    public List<FolhaPontoSetorResponseDTO> obterFolhaDePonto(List<Integer> setorIds) {
        // 1. Normaliza: se a lista vier nula ou vazia, converte para null (o banco busca todos)
        Collection<Integer> idsFiltrados = (setorIds != null && !setorIds.isEmpty()) ? setorIds : null;

        // 2. Executa a consulta otimizada no repositório
        List<FolhaPontoProjectionDTO> projecoes = servidorRepository.findAllDadosFolhaPonto(
                Status.STATUS_ATIVO,
                idsFiltrados
        );

        // 3. Agrupa por nome/id do setor preservando a ordem do SQL (LinkedHashMap)
        Map<String, List<FolhaPontoProjectionDTO>> agrupadoPorSetor = projecoes.stream()
                .collect(Collectors.groupingBy(
                        FolhaPontoProjectionDTO::nomeSetor,
                        LinkedHashMap::new, // Garante que a ordem não será bagunçada!
                        Collectors.toList()
                ));

        // 4. Mapeia para a estrutura hierárquica esperada pelo Frontend
        return agrupadoPorSetor.entrySet().stream()
                .map(entry -> {
                    List<FolhaPontoProjectionDTO> listaProj = entry.getValue();
                    Integer idSetor = listaProj.getFirst().idSetor();
                    String nomeSetor = entry.getKey();

                    List<FolhaPontoServidorDTO> servidores = listaProj.stream()
                            .map(p -> new FolhaPontoServidorDTO(
                                    p.nomeServidor(),
                                    p.vinculo(),
                                    p.tipoAtividade()
                            ))
                            .toList();

                    return new FolhaPontoSetorResponseDTO(
                            idSetor,
                            nomeSetor,
                            servidores.size(),
                            servidores
                    );
                })
                .toList();
    }

    // Busca todos os registros dos Servidores DESLIGADOS
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.SERVIDORES_EXCLUDED,
            key = "{'all', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}"
    )
    public Page<ServidorResponseDTO> listExcluded(Pageable pageable) {
        return servidorRepository.findAllExcluded(pageable).map(mapper::toDto);
    }

    // Retorna a String do caminho (ex: "fotos/perfil-9.png") ou nulo se não achar
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.SERVIDOR_PHOTO_PATH, key = "#id")
    public String getPhotoPathById(Integer id) {
        return servidorRepository.findPhotoPathByIdIgnoreStatus(id)
                .orElseThrow(() -> new ResourceNotFoundException("Não há Foto cadastrada para o ID " + id));
    }

    // Busca um Servidor DESLIGADO por ID
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.SERVIDOR_EXCLUDED_BY_ID, key = "#id")
    public ServidorResponseDTO getExcludedById(Integer id) {
        Servidor servidor = servidorRepository.getExcludedById(id).orElseThrow(
                () -> new ResourceNotFoundException("Servidor não encontrado para o ID informado."));
        return  mapper.toDto(servidor);
    }

    // Busca paginada com filtros dinâmicos para registros DESLIGADOS
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.SERVIDORES_EXCLUDED,
            key = "{#term != null ? #term.trim().toLowerCase() : '', #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}"
    )
    public Page<ServidorResponseDTO> searchExcluded(String term, Pageable pageable) {
        if (term == null || term.trim().isEmpty()) {
            return listExcluded(pageable);
        }
        return servidorRepository.searchExcluded(term.trim(), pageable).map(mapper::toDto);
    }

    /**
     * Retorna a lista de procuradores e seus servidores vinculados agrupados e ordenados.
     * Caso a lista de procuradores seja nula ou vazia, busca todos os procuradores.
     *
     * @param procuradores Lista opcional de nomes de procuradores para filtragem
     * @return Lista agrupada de procuradores e seus servidores (A-Z)
     */
    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.VINCULOS_PROCURADOR,
            keyGenerator = "normalizedCollectionKeyGenerator"

    )
    public List<ProcuradorVinculoResponseDTO> listarVinculosAgrupadosPorProcurador(List<String> procuradores) {
        // 1. Sanitização dos parâmetros de entrada
        List<String> nomesNormalizados = (procuradores == null)
                ? Collections.emptyList()
                : procuradores.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(nome -> !nome.isBlank())
                .map(String::toLowerCase)
                .distinct()
                .toList();
        boolean filtrar = !nomesNormalizados.isEmpty();
        // 2. Consulta otimizada com ordenação no banco (p.nome ASC, s.nome ASC)
        List<ProcuradorServidorFlatDTO> registros = servidorRepository.findVinculosProcuradores(
                filtrar ? nomesNormalizados : Collections.singletonList(""),
                filtrar
        );
        // 3. Agrupamento preservando a ordem alfabética (LinkedHashMap)
        Map<String, List<ServidorSetorDTO>> agrupado = registros.stream()
                .collect(Collectors.groupingBy(
                        ProcuradorServidorFlatDTO::nomeProcurador,
                        LinkedHashMap::new, // Mantém a ordem dos procuradores garantida pelo SQL
                        Collectors.mapping(
                                r -> new ServidorSetorDTO(r.nomeServidor(), r.nomeSetor()),
                                Collectors.toList() // Mantém a ordem dos servidores garantida pelo SQL
                        )
                ));
        // 4. Transformação final para o DTO de resposta
        return agrupado.entrySet().stream()
                .map(entry -> new ProcuradorVinculoResponseDTO(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * Retorna a lista de sistemas e servidores vinculados agrupados e ordenados.
     * Caso a lista de sistemas seja nula ou vazia, busca todos os sistemas.
     *
     * @param sistemas Lista opcional de nomes de sistemas para filtragem
     * @return Lista agrupada de sistemas e servidores vinculados(A-Z)
     */

    @Transactional(readOnly = true)
    @Cacheable(
            value = CacheNames.VINCULOS_SISTEMA,
            keyGenerator = "normalizedCollectionKeyGenerator"
    )
    public List<SistemaVinculoResponseDTO> listarVinculosAgrupadosPorSistema(List<String> sistemas) {
        // 1. Sanitização dos parâmetros de entrada
        List<String> nomesNormalizados = (sistemas == null)
                ? Collections.emptyList()
                : sistemas.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(nome -> !nome.isBlank())
                .map(String::toLowerCase)
                .distinct()
                .toList();

        boolean filtrar = !nomesNormalizados.isEmpty();
        // 2. Consulta otimizada com ordenação no banco (p.nome ASC, s.nome ASC)
        List<SistemaServidorFlatDTO> registros = servidorRepository.findVinculosSistema(
                nomesNormalizados.isEmpty()
                    ? Collections.singletonList("")
                    : nomesNormalizados,
                filtrar
        );
        // 3. Agrupamento preservando a ordem alfabética (LinkedHashMap)
        Map<String, List<String>> agrupado = registros.stream()
                .collect(Collectors.groupingBy(
                        SistemaServidorFlatDTO::nomeSistema,
                        TreeMap::new, // Mantém a ordem dos sistemas garantida pelo SQL
                        Collectors.mapping(
                                SistemaServidorFlatDTO::nomeServidor,
                                Collectors.collectingAndThen(
                                        Collectors.toCollection(TreeSet::new),
                                        ArrayList::new
                                ) // Mantém a ordem dos servidores garantida pelo SQL
                        )
                ));
        // 4. Transformação final para o DTO de resposta
        return agrupado.entrySet().stream()
                .map(entry -> new SistemaVinculoResponseDTO(
                        entry.getKey(), entry.getValue()
                ))
                .toList();
    }

    /* =====================================================
        MÉTODOS UPDATE
    * ======================================================*/

    // Méthodo que "reativa" registros de um Servidor DESLIGADO para ATIVO
    @Transactional
    // Ativa a auditoria na entidade Servidor
    @Auditable(action = AuditAction.UPDATE, entity = "Servidor")
    public ServidorResponseDTO reactivate(Integer id, ServidorRequestDTO dto) {
        // A. Primeiro usamos o "Raio-X" para garantir que o registro (excluído) existe
        Optional<ServidorShadowProjection> shadow = servidorRepository.checkCpfStatus(dto.cpf().trim());

        if (shadow.isEmpty() || !shadow.get().getExcluded()) {
            throw new ResourceNotFoundException("Servidor não encontrado na base de dados de excluídos");
        }


        // B. Carrega os dados do Servidor
        Servidor servidor = servidorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Falha ao recuperar servidor na reativação"));

        // Chama gancho e valida se o CPF, Matricula e Email estão duplicados. Se sim
        // lança a exceção, o @Transactional cancela a ressurreição no banco (Rollback)
        // e bloqueia a ação de reativação
        beforeUpdate(dto, servidor);

        // C. Desfaz o Soft Delete no banco via SQL Nativo (Limpa a flag 'excluded' e o atributo 'excludeDate)
        servidorRepository.reviveNativeServidor(id);

        // D. Hidratação para garantir que os nomes dos cargos/setores venham preenchidos
        entityManager.refresh(servidor);

        // E. Tira o SNAPSHOT antigo (Ele já não está 'excluído', mas Cargo/Setor/Email ainda são os antigos)
        ServidorResponseDTO oldSnapshot = mapper.toDto(servidor);

        // F. Aplica os novos dados vindos do Modal (Novo cargo, novo setor, etc.)
        mapper.updateEntityFromDTO(servidor, dto);
        associarRelacoesMuitosParaMuitos(servidor, dto);

        // Após a reativação, o servidor volta à base ATIVA com o status 'Pendente'
        // (aguardando a equipe de RH revisar os dados)
        Status statusPendente = statusRepository.findByDescricaoIgnoreCase(Status.STATUS_PENDENTE)
                .orElseThrow(() -> new BusinessException("Status 'Pendente' não encontrado"));
        servidor.setStatus(statusPendente);

        // Salva com o status 'Pendente' e recarrega os dados completos
        servidorRepository.saveAndFlush(servidor);
        entityManager.refresh(servidor);

        // G. Tira o SNAPSHOT novo com os dados atualizados
        ServidorResponseDTO newSnapshot = mapper.toDto(servidor);

        // H. Usa a nossa classe utilitária universal!
        String diff = AuditDiffUtil.generateDiff(oldSnapshot, newSnapshot);

        if (diff != null && !diff.trim().isEmpty()) {
            AuditContextHolder.setLogDetalhes("READMISSÃO: Alterações:" + diff);
        } else {
            AuditContextHolder.setLogDetalhes("READMISSÃO: Nenhuma alteração de dados detectada.");
        }

        // Invalida cache de Servidor após commit de evento de reativação de servidor
        this.eventPublisher.publishEvent(new EntityChangeEvent(servidor));

        return newSnapshot;

    }

    // Realiza o upload de foto para o cadastro do Servidor
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Servidor")
    public void uploadProfilePicture(
            Integer servidorId,
            MultipartFile file
    ) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        // 1. Valida Magic Numbers antes de abrir qualquer conexão com o banco
        String formatoImagem = detectImageFormat(file);

        // 2. Transação curta de leitura: valida existência e captura metadados (conexão liberada imediatamente)
        record ServidorFotoSnapshot(String nome, String fotoAnterior) {}

        ServidorFotoSnapshot snapshot = transactionTemplate.execute(status -> {
            status.setRollbackOnly();

            Servidor servidor = servidorRepository.findById(servidorId)
                    .orElseGet(() -> servidorRepository.getExcludedById(servidorId)
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "Servidor não encontrado para o ID informado."))
                    );
            return new ServidorFotoSnapshot(servidor.getNome(), servidor.getPhotoPath());
        });

        // 3. I/O de rede FORA da transação JPA (nome único evita sobrescrever a foto anterior antes do commit)
        String photoObjectName = "fotos/perfil-" + servidorId + "-"
                + UUID.randomUUID().toString().substring(0, 8) + "." + formatoImagem;
        // Salva no MinIO
        storageService.upload(file, photoObjectName);

        // 4. Transação curta de escrita no banco + compensação MinIO se falhar
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Servidor servidor = servidorRepository.findById(servidorId)
                        .orElseGet(() -> servidorRepository.getExcludedById(servidorId)
                                .orElseThrow(() -> new ResourceNotFoundException(
                                        "Servidor não encontrado para o ID informado."
                                )));
                // Salva o caminho da foto no banco de dados, na tabela do Servidor
                servidor.setPhotoPath(photoObjectName);
                servidorRepository.save(servidor);

                // Invalida cache de Chamado após commit upload de foto do servidor
                this.eventPublisher.publishEvent(new EntityChangeEvent(servidor));
            });
        } catch (RuntimeException ex) {
            try {
                storageService.remove(photoObjectName);
            } catch (Exception cleanupEx) {
                log.warn("Falha ao remover objeto órfão '{}' do MinIO após rollback da foto do servidor {}: {}",
                        photoObjectName, servidorId, cleanupEx.getMessage());
            }
            throw ex;
        }

        // 5. Remoção best-effort da foto antiga SOMENTE após commit garantido no banco (fora da transação)
        if (snapshot != null && snapshot.fotoAnterior() != null
                && !snapshot.fotoAnterior().isBlank()
                && !snapshot.fotoAnterior().equals(photoObjectName)) {
            try {
                storageService.remove(snapshot.fotoAnterior());
            } catch (Exception cleanupEx) {
                log.warn("Não foi possível remover foto anterior '{}' do servidor {} no MinIO: {}",
                        snapshot.fotoAnterior(), servidorId, cleanupEx.getMessage());
            }
        }

        // Isso garante que o log dirá exatamente de quem é a foto que foi alterada
        AuditContextHolder.setEntityName("Servidor");
        AuditContextHolder.setFriendlyId(snapshot != null
                ? snapshot.nome()
                : String.valueOf(servidorId)
        );
        AuditContextHolder.setLogDetalhes("Inclusão/Atualização da foto de perfil do servidor: " + (snapshot != null
                ? snapshot.nome()
                : servidorId)
        );
    }

    /* =====================================================
        MÉTODOS SOBRESCRITOS EXCLUSIVOS DE REGRA DE NEGÓCIO
    * ======================================================*/

    @Override
    protected void beforeCreate(ServidorRequestDTO dto) {
        // 1. Validação de CPF (Bloqueia se existir o mesmo CPF em ATIVO OU EXCLUÍDO)
        Optional<ServidorShadowProjection> shadowCpf = servidorRepository.checkCpfStatus(dto.cpf().trim());
        if (shadowCpf.isPresent()) {
            throw new BusinessException(
                    "Este CPF (<strong>" + cpfFormat(dto.cpf()) + "</strong>)<br/>já está em uso em outro cadastro."
            );
        }

        // 2. Validação da Matrícula (Bloqueia se existir a mesma Matrícula em ATIVO OU EXCLUÍDO)
        Optional<ServidorShadowProjection> shadowMatricula = servidorRepository.checkMatriculaStatus(dto.matricula().trim());
        if (shadowMatricula.isPresent()) {
            throw new BusinessException(
                    "Esta Matrícula (<strong>" + dto.matricula() + "</strong>)<br/>" +
                            "já está em uso em outro cadastro."
            );
        }

        // 3. Validação de E-mail Pessoal
        // DEFICIÊNCIA CORRIGIDA (NPE): o DTO permite emailPessoal nulo/em branco e a versão
        // anterior chamava dto.emailPessoal().trim() cegamente — NPE em tentativas inválidas.
        // Agora só consultamos o banco quando há um valor de fato informado.
        String emailPessoal = trimmedOrNull(dto.emailPessoal());
        if (emailPessoal != null) {
            servidorRepository.checkEmailPessoalStatus(emailPessoal)
                    .ifPresent(s -> {
                        throw new BusinessException("Este E-mail (<strong>" + emailPessoal + "</strong>)<br/>" +
                                "já está em uso em outro cadastro.");
                    });
        }

        // 4. Validação de E-mail Institucional (Só valida se for informado)
        if (dto.emailInstitucional() != null && !dto.emailInstitucional().isBlank()) {
            servidorRepository.checkEmailInstitucionalStatus(dto.emailInstitucional().trim())
                    .ifPresent(s -> {
                        throw new BusinessException("Este E-mail (<strong>" + dto.emailInstitucional() + "</strong>)<br/>" +
                                "já está em uso em outro cadastro.");
                    });
        }
    }

    @Override
    protected void beforeUpdate(ServidorRequestDTO dto, Servidor existingServidor) {
        // 1. Só valida se MUDOU o CPF na tela
        if (!existingServidor.getCpf().equalsIgnoreCase(dto.cpf().trim())) {
            Optional<ServidorShadowProjection> shadowCpf = servidorRepository.checkCpfStatus(dto.cpf().trim());

            if (shadowCpf.isPresent()) {
                throw new BusinessException(
                        "Este CPF (<strong>" + cpfFormat(dto.cpf()) + "</strong>)<br/>já está em uso em outro cadastro."
                );
            }
        }

        // 2. Só valida se MUDOU a Matrícula na tela
        if (!existingServidor.getMatricula().equalsIgnoreCase(dto.matricula().trim())) {
            Optional<ServidorShadowProjection> shadowMatricula = servidorRepository.checkMatriculaStatus(dto.matricula().trim());
            if (shadowMatricula.isPresent()) {
                throw new BusinessException(
                        "Esta Matrícula (<strong>" + dto.matricula() + "</strong>)<br/>já está em uso em outro cadastro."
                );
            }
        }

        // Validação de E-mail Pessoal
        // DEFICIÊNCIA CORRIGIDA (NPE): dto.emailPessoal() pode vir nulo; antes o .trim() lançava
        // NullPointerException. Agora, se não vier e-mail, a validação é simplesmente ignorada.
        String emailPessoalNovo = trimmedOrNull(dto.emailPessoal());
        if (emailPessoalNovo != null
                && !emailPessoalNovo.equalsIgnoreCase(existingServidor.getEmailPessoal())) {
            servidorRepository.checkEmailPessoalStatus(emailPessoalNovo)
                    .ifPresent(s -> {
                        throw new BusinessException("Este E-mail (<strong>" + emailPessoalNovo + "</strong>)<br/>" +
                                "já está em uso em outro cadastro."
                        );
                    });
        }

        // Validação de E-mail Institucional
        String newEmailInst = trimmedOrNull(dto.emailInstitucional());
        String oldEmailInst = existingServidor.getEmailInstitucional() != null
                ? existingServidor.getEmailInstitucional() : "";

        if (newEmailInst != null && !newEmailInst.equalsIgnoreCase(oldEmailInst)) {
            servidorRepository.checkEmailInstitucionalStatus(newEmailInst)
                    .ifPresent(s -> {
                        throw new BusinessException("Este E-mail (<strong>" + newEmailInst + "</strong>)<br/>" +
                                "já está em uso em outro cadastro.");
                    });
        }

        // (Ajuste pós-refatoração) O bloco que BLOQUEAVA o status 'Desligado' na atualização
        // foi removido: ele só fazia sentido enquanto o soft delete marcava o servidor como
        // 'Desligado'. Com o status do soft delete de volta para 'Inativo' (que é um status
        // comum do domínio, selecionável no formulário), não existe mais estado especial a proteger.

        // 5. Captura o snapshot (estado antigo) antes de aplicar as alterações
        ServidorResponseDTO oldSnapshot = mapper.toDto(existingServidor);

        // 6. Guarda o snapshot no contexto para o afterSave calcular o diff
        AuditContextHolder.setOldSnapshot(oldSnapshot);
    }

    @Override
    protected void afterSave(Servidor entity, ServidorRequestDTO dto) {

        // 3. Reassocia as coleções N:N
        associarRelacoesMuitosParaMuitos(entity,dto);

        // 4. Hidrata a entidade (traz nomes de Cargo, Setor, etc)
        entityManager.flush();
        entityManager.refresh(entity);

        // 5. Gera o Log de Comparação (Audit Diff)
        ServidorResponseDTO oldSnapshot = (ServidorResponseDTO) AuditContextHolder.getOldSnapshot();
        ServidorResponseDTO newSnapshot = mapper.toDto(entity);

        if (oldSnapshot != null) {
            String detailsLog = AuditDiffUtil.generateDiff(oldSnapshot, newSnapshot);
            AuditContextHolder.setLogDetalhes(detailsLog);
        }
    }

    @Override
    protected void beforeDelete(Servidor entity) {
        // CORREÇÃO DE BUG: antes era 'entity.getStatus().equals(null)':
        //  1) com status null, lançava NullPointerException em vez da regra de negócio;
        //  2) com status preenchido, '.equals(null)' sempre retorna false — a regra nunca disparava.
        // A forma correta de testar AUSÊNCIA de objeto é comparar a referência com '== null'.
        if (entity.getStatus() == null) {
            throw new BusinessException("Não é possível excluir um servidor sem status definido");
        }
    }

    /* ============================================
        MÉTODOS AUXILIARES PRIVADOS
    * =============================================*/
    /**
     * Recebe a entidade (já mapeada com os dados básicos pelo MapStruct)
     * e os IDs vindos do DTO para fazer a associação otimizada.
     * DEFICIÊNCIA DE LEGIBILIDADE (item 5.6): as três associações (Sistemas, Aliases e
     * Procuradores) repetiam o MESMO padrão "if null -> limpar -> forEach add". Extraímos
     * esse padrão para o helper genérico replaceCollectionAssociations e cada chamada abaixo
     * só informa qual repositório resolve o ID para a referência JPA.
     */
    private void associarRelacoesMuitosParaMuitos(Servidor entity, ServidorRequestDTO dto) {

        // Associa Sistemas
        replaceCollectionAssociations(
                entity.getSistemas(), dto.sistemaIds(), sistemaRepository::getReferenceById
        );

        // Associa Aliases de E-mail
        replaceCollectionAssociations(
                entity.getAliases(), dto.aliasIds(), aliasRepository::getReferenceById
        );

        // Associa Procuradores
        replaceCollectionAssociations(
                entity.getProcuradores(), dto.procuradorIds(), procuradorRepository::getReferenceById
        );
    }

    // Esvazia a coleção de referência e a repovoa a partir dos IDs do DTO.
    // O target nunca é nulo aqui: entidades gerenciadas pelo Hibernate inicializam as coleções
    // e as entidades recém-criadas usam o @Builder.Default da entidade Servidor.
    private <T> void replaceCollectionAssociations(
            Set<T> current, Set<Integer> ids, Function<Integer, T> referenceResolver
    ) {
        if (ids == null) {
            return;
        }
        current.clear();
        ids.forEach(id -> current.add(referenceResolver.apply(id)));
    }

    // Normaliza um texto vindo do DTO (ex.: e-mails opcionais), evitando NPE no .trim().
    private String trimmedOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    // Valida os Magic Numbers da imagem e devolve o formato real ("png" ou "jpg").
    // A versão anterior (validatePhotoFormat) apenas validava os bytes: a extensão usada no
    // caminho do MinIO continuava vinda do NOME do arquivo, o que causava
    // StringIndexOutOfBoundsException em arquivos sem extensão e aceitava extensões enganosas.
    private String detectImageFormat(MultipartFile file) throws IOException {
        byte[] header;
        try (InputStream is = file.getInputStream()) {
            header = is.readNBytes(4);
        }

        if (header.length < 3) {
            throw new BusinessException("Formato inválido. Envie apenas fotos JPG, JPEG ou PNG.");
        }

        // Assinatura do PNG: 89 50 4E 47
        boolean isPng = header.length >= 4
                && header[0] == (byte) 0x89 && header[1] == (byte) 0x50
                && header[2] == (byte) 0x4E && header[3] == (byte) 0x47;

        // Assinatura do JPEG/JPG: FF D8 FF
        boolean isJpeg = header[0] == (byte) 0xFF && header[1] == (byte) 0xD8
                && header[2] == (byte) 0xFF;

        if (isPng) {
            return "png";
        }
        if (isJpeg) {
            return "jpg";
        }

        throw new BusinessException("Formato inválido. Envie apenas fotos JPG, JPEG ou PNG.");
    }

    // Método para formatar o CPF como 000.000.000-00
    private String cpfFormat(String cpf) {
        if (cpf == null || cpf.isBlank()) {
            return "";
        }

        String digits = cpf.replaceAll("\\D", "");

        if (digits.length() != 11) {
            return cpf.trim();
        }
        return digits.substring(0, 3) + "." +
                digits.substring(3, 6) + "." +
                digits.substring(6, 9) + "-" +
                digits.substring(9, 11);
    }
}
