package br.gov.rn.natal.cadpgmapi.service;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.audit.utils.AuditDiffUtil;
import br.gov.rn.natal.cadpgmapi.auth.dto.response.AdminResetPasswordResponseDTO;
import br.gov.rn.natal.cadpgmapi.auth.mappers.RegisterUserMapper;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.UsuarioRegisterRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.request.UsuarioRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ServidorComboDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.UsuarioRegisterResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.UsuarioResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.update.UsuarioUpdateDTO;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ForbiddenException;
import br.gov.rn.natal.cadpgmapi.mapper.UsuarioMapper;
import br.gov.rn.natal.cadpgmapi.mapper.UsuarioUpdateMapper;
import br.gov.rn.natal.cadpgmapi.repository.PasswordResetTokenRepository;
import br.gov.rn.natal.cadpgmapi.repository.ServidorRepository;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import br.gov.rn.natal.cadpgmapi.service.generic.BaseGenericService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.GrantedAuthority;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UsuarioService extends BaseGenericService<Usuario, UsuarioRequestDTO, UsuarioResponseDTO, Integer> {
    public static final String ADMIN_USERNAME = "pgmnet";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*";

    private final UsuarioRepository usuarioRepository;
    private final ServidorRepository servidorRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetTokenRepository passwordResetTokenRepository;

    // Construtor
    public UsuarioService(
            UsuarioRepository repository,
            UsuarioMapper mapper,
            ServidorRepository servidorRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            PasswordResetTokenRepository passwordResetTokenRepository
    ) {
        super(repository, mapper, eventPublisher);
        this.usuarioRepository = repository;
        this.servidorRepository = servidorRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Usuário")
    public UsuarioResponseDTO updateProfile(Integer id, UsuarioUpdateDTO dto) {
        // Exige privilégio ADMIN na camada de serviço (defesa em profundidade)
        requireAdminAuthority();

        // Busca o usuário atual no banco
        Usuario existingUsuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

        // Impede reativação se o servidor estiver com status 'excluído'
        if (existingUsuario.getServidor() != null && existingUsuario.getServidor().isExcluded() && dto.activated()) {
            throw new BusinessException(
                    "O servidor vinculado encontra-se com cadastro <strong>excluído/desligado</strong>. " +
                            "Não é permitido reativar o seu perfil de acesso."
            );
        }

        // Não permite login duplicado
        if (!existingUsuario.getUsername().equalsIgnoreCase(dto.userName().trim())) {
            usuarioRepository.findByUserName(dto.userName().trim()).ifPresent(u -> {
                if (!u.getId().equals(id)) {
                    throw new BusinessException("Este login (<strong>" + dto.userName() + "</strong>) já está em uso.");
                }
            });
        }

        // Só o próprio Administrador Geral pode alterar os dados dele
        onlyAdminMakeChange(existingUsuario);

        // Tira o SNAPSHOT ANTIGO usando o mapper genérico do pai
        UsuarioResponseDTO oldSnapshot = mapper.toDto(existingUsuario);

        existingUsuario.setUserName(dto.userName().trim());
        existingUsuario.setActivated(dto.activated());

        // Somente o usuários administradores mudam permissões de outros usuários
        if (dto.permissions() != null) {
            if (!hasAdminAuthority()) {
                throw new ForbiddenException("Apenas administradores podem alterar permissões de usuário.");
            }
            existingUsuario.setPermissions(new HashSet<>(dto.permissions()));
        }

        existingUsuario.setForcePasswordChange(dto.forcePasswordChange());

        if (existingUsuario.isSystemAdmin()) {
            if (dto.systemName() != null && dto.systemEmail() != null) {
                existingUsuario.setSystemAccountData(dto.systemName().trim(), dto.systemEmail().trim());
            }
        }

        usuarioRepository.saveAndFlush(existingUsuario);
        entityManager.refresh(existingUsuario);

        // Invalida cache de Usuario após commit de atualização de perfil
        eventPublisher.publishEvent(new EntityChangeEvent(existingUsuario));

        // Tira o SNAPSHOT NOVO
        UsuarioResponseDTO newSnapshot = mapper.toDto(existingUsuario);

        // Gera o Diff e injeta no contexto
        String diffLog = AuditDiffUtil.generateDiff(oldSnapshot, newSnapshot);

        AuditContextHolder.setLogDetalhes(diffLog != null && !diffLog.isBlank()
                ? "ATUALIZAÇÃO: " + diffLog
                : "ATUALIZAÇÃO: Nenhuma alteração.");

        return newSnapshot;
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Usuário")
    public AdminResetPasswordResponseDTO resetPasswordByAdmin(Integer id) {
        // Exige privilégio ADMIN e protege o Super Admin 'pgmnet' contra reset por terceiros
        requireAdminAuthority();

        Usuario existingUsuario = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado"));

        // Só o próprio Administrador Geral resetar a própria senha
        onlyAdminMakeChange(existingUsuario);

        // Bloqueia geração de senha provisória para usuário cujo servidor foi desligado
        if (existingUsuario.getServidor() != null && existingUsuario.getServidor().isExcluded()) {
            throw new BusinessException(
                    "Não é permitido gerar senha temporária. O servidor vinculado a este usuário está " +
                            "<strong>excluído/desligado</strong>."
            );
        }

        // Snapshot Antigo
        UsuarioResponseDTO oldSnapshot = mapper.toDto(existingUsuario);

        String temporaryPassword = generateRandomPassword(8);

        existingUsuario.setPassword(passwordEncoder.encode(temporaryPassword));
        existingUsuario.setForcePasswordChange(true);

        repository.saveAndFlush(existingUsuario);
        entityManager.refresh(existingUsuario);

        // Revoga links de recuperação abertos para esta conta
        passwordResetTokenRepository.revokeAllActiveByUsuarioId(existingUsuario.getId(), Instant.now());

        // Invalida cache de Usuário após commit de reset de senha do administrador
        eventPublisher.publishEvent(new EntityChangeEvent(existingUsuario));

        // Snapshot Novo
        UsuarioResponseDTO newSnapshot = mapper.toDto(existingUsuario);

        // Auditoria
        String diffLog = AuditDiffUtil.generateDiff(oldSnapshot, newSnapshot);
        AuditContextHolder.setLogDetalhes("ATUALIZAÇÃO DE SENHA: " + diffLog);

        return new AdminResetPasswordResponseDTO(temporaryPassword);
    }

    @Transactional(readOnly = true)
    public Page<UsuarioResponseDTO> findByFilters(
            String name, String userName, String email, Pageable pageable
    ) {
        // BLOCO DA SPECIFICATION: Monta as regras (a "receita" do SQL)
        Specification<Usuario> spec = (root, query, cb) -> {
            // Começa neutro (1=1)
            Predicate predicate = cb.conjunction();

            Join<Usuario, Servidor> servidorJoin = root.join("servidor", JoinType.LEFT);

            // Se o Nome for informado, monta o SQL de busca por Nome
            if (name != null && !name.trim().isEmpty()) {
                String pattern = "%" + name.trim().toLowerCase() + "%";

                Predicate namePredicate = cb.or(
                        cb.like(cb.lower(servidorJoin.get("nome")), pattern),
                        cb.like(cb.lower(root.get("name")), pattern)
                );
                predicate = cb.and(predicate, namePredicate);
            }

            // Se o userName for informado, monta o SQL de busca por userName
            if (userName != null && !userName.trim().isEmpty()) {
                predicate = cb.and(predicate, cb.like(
                        cb.lower(root.get("userName")), "%" + userName.trim().toLowerCase() + "%")
                );
            }

            if (email != null && !email.trim().isEmpty()) {
                String pattern = "%" + email.trim().toLowerCase() + "%";

                Predicate emailPredicate = cb.or(
                        cb.like(cb.lower(servidorJoin.get("emailInstitucional")), pattern),
                        cb.like(cb.lower(servidorJoin.get("emailPessoal")), pattern),
                        cb.like(cb.lower(root.get("email")), pattern)
                );
                predicate = cb.and(predicate, emailPredicate);
            }

            // Encerra a montagem das regras
            return predicate;
        };
        // BLOCO DE EXECUÇÃO: Vai no banco e converte para DTO
        // O retorno real que vai para o Controller
        return usuarioRepository.findAll(spec, pageable)
                .map(mapper::toDto);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.SERVIDORES_DISPONIVEIS_USUARIO)
    public List<ServidorComboDTO> findServidoresDisponiveis() {
        return usuarioRepository.findServidoresSemUsuario();
    }

    /**
     * MÉTODOS EXCLUSIVOS DE REGRA DE NEGÓCIO
     */
    @Override
    protected void beforeCreate(UsuarioRequestDTO dto) {
        // Defesa em profundidade na criação de usuários
        requireAdminAuthority();

        if (ADMIN_USERNAME.equalsIgnoreCase(dto.userName())) {

            if (dto.servidorId() != null) {
                throw new BusinessException("A conta de Administrador Geral ('pgmnet') não pode ser vinculada a um servidor.");
            }

            if (dto.systemName() == null || dto.systemEmail() == null) {
                throw new BusinessException("Nome e E-mail institucionais são obrigatórios para a conta de sistema.");
            }
        } else {
            if (dto.servidorId() == null) {
                throw new BusinessException("Todo usuário do sistema deve estar vinculado a um Servidor da instituição.");
            }

            Servidor servidor = servidorRepository.findById(dto.servidorId())
                    .orElseThrow(() -> new BusinessException("Servidor informado não encontrado."));

            if (servidor.isExcluded()) {
                throw new BusinessException("Não é permitido criar usuário para servidor com cadastro excluído/desligado.");
            }

            if (usuarioRepository.existsByServidorId(dto.servidorId())) {
                throw new BusinessException("Este Servidor já possui uma conta de usuário cadastrada.");
            }
        }

        if (usuarioRepository.existsByUserName(dto.userName().trim())) {
            throw new BusinessException("Este login (<strong>" + dto.userName() + "</strong>) já está em uso.");
        }
    }

    @Override
    protected void beforeUpdate(UsuarioRequestDTO dto, Usuario entity) {
        // Defesa em profundidade na atualização completa (PUT) de usuários
        requireAdminAuthority();

        onlyAdminMakeChange(entity);

        // Só injeta a permissão "guest" se a lista estiver vazia (novo usuário sem permissões)
        if (entity.getPermissions() == null || entity.getPermissions().isEmpty()) {
            entity.setPermissions(new HashSet<>(Set.of(SecurityRoles.GUEST)));
        }

        // Impede reativação se o servidor estiver com status 'excluído'
        if (entity.getServidor() != null && entity.getServidor().isExcluded() && dto.activated()) {
            throw new BusinessException(
                    "O servidor vinculado encontra-se com cadastro <strong>excluído/desligado</strong>. " +
                            "Não é permitido reativar o seu perfil de acesso."
            );
        }
    }

    // Criptografa a senha e injeta a permissão padrão
    @Override
    protected void beforeSave(Usuario entity) {
        // Pega a senha enviada
        String pwd = entity.getPassword();

        // Verifica se a senha existe
        if (pwd != null) {
              // Um hash BCrypt válido SEMPRE tem 60 caracteres e começa com $2a$, $2b$ ou $2y$
            boolean isAlreadyHashed = pwd.length() == 60
                    && (pwd.startsWith("$2a$") || pwd.startsWith("$2b$") || pwd.startsWith("$2y$"));

            // Se NÃO for um hash, a senha é criptografada
            if (!isAlreadyHashed) {
                entity.setPassword(passwordEncoder.encode(pwd));
            }
        }
        // Só injeta a permissão "guest" se a lista estiver vazia (novo usuário sem permissões)
        if (entity.getPermissions() == null || entity.getPermissions().isEmpty()) {
            // Permissão guest adicionada
            entity.setPermissions(new HashSet<>(Set.of("guest")));
        }
    }

    @Override
    protected void beforeDelete(Usuario entity) {
        if (entity == null) return;

        // Defesa em profundidade na exclusão de usuários
        requireAdminAuthority();

        String loggedUser = getLoggedUser();
        String targetUser = entity.getUsername().trim();

        // Ninguém apaga o Administrador Geral
        if (ADMIN_USERNAME.equalsIgnoreCase(targetUser)) {
            throw new BusinessException("O (<strong>Administrador Geral</strong>) " +
                    "não pode ser removido."
            );
        }

        if (targetUser.equalsIgnoreCase(loggedUser)) {
            throw new BusinessException("Você não pode excluir o seu <strong>próprio perfil</strong>.");
        }

        // CORREÇÃO: Quebra o vínculo bidirecional em memória com o Servidor.
        // Isso impede que o Hibernate veja o Servidor apontando para o Usuário deletado no flush.
        if (entity.getServidor() != null) {
            entity.getServidor().setUsuario(null);
            entity.setServidor(null);
        }
    }

    /**
     * MÉTODOS AUXILIARES PRIVADOS
     */

    // Gera uma senha temporária randômica
    private String generateRandomPassword(int length) {
        return SECURE_RANDOM.ints(length, 0, TEMP_PASSWORD_CHARS.length())
                .mapToObj(TEMP_PASSWORD_CHARS::charAt)
                .map(Object::toString)
                .collect(Collectors.joining());
    }

    // Pega o login de quem fez a requisição
    private String getLoggedUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication != null && authentication.isAuthenticated() && !authentication.getPrincipal().equals("anonymousUser")) {
            // O getName() retorna o "subject" do token, que no nosso caso é o username (login)
            return authentication.getName();
        }
        return null;
    }

    // Impede outro usuário de alterar os dados do Administrador Geral
    private void onlyAdminMakeChange(Usuario existingUsuario) {
        String loggedUser = getLoggedUser();
        String targetUser = existingUsuario.getUsername().trim();

        if (ADMIN_USERNAME.equalsIgnoreCase(targetUser)) {
            if (!ADMIN_USERNAME.equalsIgnoreCase(loggedUser)) {
                throw new BusinessException("<strong>ACESSO NEGADO</strong>: Apenas o próprio " +
                        "Administrador Geral pode alterar os seus dados.");
            }
        }
    }

    // Restringe a operação somente para usuários administradores
    private void requireAdminAuthority() {
        if (!hasAdminAuthority()) {
            throw new ForbiddenException("Acesso negado: operação restrita a administradores do sistema.");
        }
    }

    // Verifica se o usuário logado tem poderes de administrador geral
    private boolean hasAdminAuthority() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(SecurityRoles.ADMIN::equalsIgnoreCase);
    }
}