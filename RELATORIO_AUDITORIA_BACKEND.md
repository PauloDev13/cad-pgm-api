# Relatório de Auditoria Técnica e AppSec — `cad-pgm-api`

> **Escopo:** Auditoria Arquitetural, de Qualidade de Código e de Segurança da Informação (Read-Only)  
> **Repositório:** `cad-pgm-api` (`br.gov.rn.natal.cadpgmapi`)  
> **Stack Identificada:** Java 21 · Spring Boot `4.1.0` · Spring Security · Spring Data JPA (Hibernate) · MariaDB · Flyway (23 migrações) · Caffeine Cache · Auth0 `java-jwt 4.6.0` · MinIO `9.0.3` · MapStruct `1.6.3` · SpringDoc OpenAPI `3.1.1`  
> **Inventário do Código:** 248 arquivos `.java` em `src/main/java` · 3 arquivos `.java` em `src/test/java` · 80 DTOs (100% Java `record`) · 34 regiões de cache Caffeine  
> **Data da Auditoria:** 28/12/2026

---

## 1. Resumo Executivo & Score Geral de Saúde da Aplicação

O backend `cad-pgm-api` demonstra uma base moderna em evolução ativa — com adoção exemplar de **Java 21 `record`s em 100% dos DTOs (80/80)**, **Virtual Threads habilitadas**, **Spring Boot 4.1.0**, `open-in-view: false`, migrações versionadas com **Flyway**, projeções JPQL com `QueryHint(readOnly)` e um histórico visível de correções pontuais de qualidade.

Contudo, a auditoria revelou **vulnerabilidades críticas de AppSec (OWASP A01, A02, A04 e A07)**, **bugs silenciosos de cache em tempo de execução** e **dívidas estruturais relevantes** resultantes do crescimento incremental do sistema (coexistência de módulos legados em *Package by Layer* com módulos novos em *Package by Feature*).

### Painel Consolidado de Saúde (Scorecard)

| Eixo Avaliado | Nota (0–10) | Status | Principais Destaques / Riscos |
| :--- | :---: | :---: | :--- |
| **1. Java 21+ & Spring Boot** | **6,2 / 10** | 🟡 Atenção | 100% Records e Virtual Threads ligadas, mas há *pinning* em `synchronized` com I/O de banco, `AsyncConfig` sobrescrevendo Virtual Threads, `show-sql: true` em prod, sintaxe `${VAR:-...}` incorreta no YAML, ausência de RFC 7807 (`ProblemDetail`) e cobertura de testes ~1% (3 arquivos para 248 classes). |
| **2. Segurança & Autenticação JWT** | **2,8 / 10** | 🔴 Crítico | **Escalamento de privilégio total** em 13 controllers sem `@PreAuthorize` (qualquer autenticado reseta senha do Super Admin `pgmnet` e recebe a senha em texto plano), *Origin Header Injection* no reset de senha, hash BCrypt vazado no payload do JWT de recuperação, *token confusion*, segredo real de dev comentado no código-fonte, `/actuator/threaddump` e `/metrics` públicos e bypass server-side de `isForcePasswordChange`. |
| **3. Estrutura de Diretórios & Camadas** | **5,2 / 10** | 🟡 Atenção | Híbrido inconsistente (*Package by Layer* na raiz + *Package by Feature* em módulos), `AuditLogListener` solto na raiz, `ResetPasswordRequestDTO` dentro de `dto/response/`, pacote `load_pdf` em `snake_case`, mistura de plural/singular e vazamento de Entidades JPA em 10 controllers via `BaseController<E, ...>`. |
| **4. Princípio DRY** | **5,0 / 10** | 🟡 Atenção | Duplicação severa em 8 services auxiliares (inclusive comentário copiado "MUDAR o e-mail" e tag HTML quebrada), 3 helpers de auditoria repetindo diff manual, mapeamentos `toResponseDTO` manuais ignorando MapStruct em `manutencao`/`inventario`, validação de *Magic Numbers* e streaming de fotos duplicados, além de abstração rígida em `BaseController`/`BaseGenericService`. |
| **5. Estratégia de Cache** | **5,5 / 10** | 🟡 Atenção | Escolha de **Caffeine** é adequada ao porte atual (monólito intranet), mas há **over-engineering** (34 caches + cache de buscas paginadas dinâmicas) aliado a bugs severos: erro de SpEL (`toLowerCase` sem `()`) causando HTTP 500, `TipoMovelService` sem invalidação (12h de *stale data*), `ChamadoManutencao` ignorado no `GlobalCacheListener`, `Alias` sem invalidar `AUXILIARES_PAGINADAS` e `cache.clear()` global no `AUTH_USER_PRINCIPAL`. |
| **SCORE GERAL PONDERADO** | **4,9 / 10** | 🔴 **Alto Risco** | **Ação imediata requerida em AppSec (Eixo 2) e Bugs de Cache/Produção (Eixos 1 e 5) antes de novas features.** |

> [!CAUTION]
> **Risco Crítico Imediato (Exploit em 1 Requisição):** Um usuário autenticado de baixo privilégio (ex.: perfil `manutencao` ou `guest`) pode hoje assumir controle total da conta de Administrador Geral (`pgmnet`) invocando `POST /api/v1/usuarios/{idAdmin}/reset-password` (recebendo a nova senha temporária no JSON de resposta) ou atribuir a si mesmo a autoridade `admin` via `PATCH /api/v1/usuarios/{proprioId}`. Além disso, qualquer usuário não autenticado pode envenenar links de recuperação de senha via header `Origin` e obter o hash BCrypt da vítima embutido no JWT da URL.

```mermaid
flowchart LR
    A["Auditoria cad-pgm-api (28 Falhas)"] --> B["Nível 1: Simples (Quick Wins)\n12 falhas (F-01 a F-12)"]
    A --> C["Nível 2: Moderada (Médio Esforço)\n10 falhas (F-13 a F-22)"]
    A --> D["Nível 3: Complexa (Estrutural)\n6 falhas (F-23 a F-28)"]
    B --> E["Impacto Imediato:\nFecha brechas críticas e bugs 500"]
    C --> F["Estabilização:\nRBAC, Cache, DRY, RFC 7807"]
    D --> G["Evolução Sustentável:\nRefresh Token, Modularização, Testes"]
```

---

## 2. Diagnóstico Detalhado por Tópico

### 2.1. Aderência aos Padrões Atuais de Java 21+ e Spring Boot

#### Pontos Positivos Identificados
- **Records em 100% dos DTOs:** Todos os 80 DTOs encontrados no repositório utilizam `public record`, garantindo imutabilidade e eliminação de boilerplate.
- **Stack atualizada:** Java 21, Spring Boot `4.1.0` (`spring-boot-starter-webmvc`, Jackson 3 em `tools.jackson.databind` via `JacksonConfig`), `@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)`, `spring.jpa.open-in-view: false` e Flyway ativo (`ddl-auto: validate`).
- **Uso pontual de Java 21:** `spring.threads.virtual.enabled: true` em `application.yml`, Text Blocks em JPQL (`ServidorRepository`), `SequencedCollection.getFirst()` em `ServidorService.java:230`, `switch` expressions em `AuditAspect.java:168`, `EstadoChamado.java:27` e `ChamadoNotificationListener.java:41`, e Pattern Matching em `instanceof` em `AuditAspect.java:94` e `NotificationController.java:38`.
- **Injeção via construtor:** Zero usos de `@Autowired` em campos nas classes de negócio.

#### Deficiências e Desvios Identificados
1. **Virtual Threads anuladas no `@Async` e *Pinning* com banco de dados:**
   - `config/AsyncConfig.java:27-36` registra um `ThreadPoolTaskExecutor` com threads de plataforma fixas (`core=2, max=10, queue=500`), fazendo `@Async("asyncExecutor")` em `AuditLogListener` e `ChamadoNotificationListener` ignorar as Virtual Threads configuradas em `application.yml:6-8` (e sem `setWaitForTasksToCompleteOnShutdown(true)`).
   - `manutencao/service/ChamadoManutencaoService.java:803-808` declara `private synchronized String gerarProtocoloUnico()` executando query JDBC (`chamadoRepository.countChamadosCriadosApos(...)`) dentro do monitor `synchronized`. No Java 21 (antes da JEP 491 no Java 24), I/O bloqueante dentro de `synchronized` causa **Virtual Thread Pinning** na *carrier thread*, além de sofrer *race condition* transacional sob concorrência ou múltiplas réplicas.
2. **Ausência de Pattern Matching `switch` e `Sealed` Types onde há grande ganho:**
   - `config/GlobalCacheListener.java:36-184` mantém uma cadeia de 150 linhas com 14 `if / else if (entity instanceof ...)`.
   - `utils/EntityChangeEvent.java` encapsula `Object` genérico sem tipagem selada (`sealed interface`).
3. **Configurações críticas incorretas em Produção e YAML:**
   - `src/main/resources/application-prod.yml:14` mantém `spring.jpa.show-sql: true`, combinado com `application.yml:13` (`hibernate.format_sql: true`), imprimindo todo SQL formatado em `stdout` em produção.
   - `application-prod.yml:37` e `application-dev.yml:33` utilizam sintaxe Bash `${FRONTEND_URLS:-http://localhost:8080,...}` em vez da sintaxe de placeholder do Spring (`${FRONTEND_URLS:...}`). Quando `FRONTEND_URLS` não está definida, o Spring injeta o valor literal `-http://localhost:8080` (com hífen inicial!), quebrando a origem CORS; além disso, `application-prod.yml` contém fallback com `localhost` e IP LAN hardcoded (`192.168.1.9`).
4. **Injeção de `@Value` em campos e I/O bloqueante no startup:**
   - `MinioConfig.java:14-18`, `TokenService.java:31-32`, `SecurityConfig.java:98-99` e `EmailService.java:22-29` usam `@Value` em campos mutáveis em vez de `@ConfigurationProperties` com `record` imutável e `@Validated`.
   - `MinioConfig.java:28-44` executa `bucketExists` / `makeBucket` (rede síncrona) dentro do método `@Bean minioClient()`, impedindo a subida da aplicação/testes se o MinIO estiver momentaneamente indisponível.
5. **Tratamento de exceções fora do padrão RFC 7807 (`ProblemDetail`) e lacunas de cobertura:**
   - `exception/GlobalExceptionHandler.java` usa `StandardError` customizado em vez de `ProblemDetail` nativo do Spring; não possui handler para `Exception.class` (catch-all), `AccessDeniedException`/`AuthorizationDeniedException`, `HttpMessageNotReadableException` nem `MethodArgumentTypeMismatchException`; retorna `errors.toString()` (formato Java `Map.toString()`) na validação; lança `NoSuchElementException` se o set de violações estiver vazio em `handleConstraintViolation` (linha 129); mapeia toda `BusinessException` para HTTP `409 Conflict`; e hardcoda `"1.5 MB"` na mensagem de `MaxUploadSizeExceededException` (linha 114).
6. **Validação de entrada e paginação incompletas:**
   - Falta `@Valid` em `ServidorController.java:225` (`reactivate`) e `ServidorDocumentoController.java:112` (`deleteDocumentsInBatch`).
   - Falta `@Size` em `ForceChangePasswordRequestDTO.java:6` (aceita senha de 1 caractere).
   - Não existe `spring.data.web.pageable.max-page-size` em `application.yml`; `BaseController.java:64` aceita `size` até `1000`, e `BaseNameController.findByNome` e demais controllers customizados não aplicam nenhuma trava de tamanho máximo de página.
7. **Transações retendo conexões durante I/O externo, vazamento de streams e bugs funcionais:**
   - `@Transactional` envolve chamada SMTP síncrona em `PasswordResetService.java:29-47` e uploads MinIO em `ServidorService.java:459-494`, `InventarioService.java:189-232` e `ServidorDocumentoService.java:39-62`, prendendo conexões do pool HikariCP (20 conexões em prod).
   - `InventarioService.java:203-218` remove a foto antiga do MinIO **antes** de subir a nova (risco de perda permanente de dados em caso de falha de upload/commit).
   - `DocumentoStorageService.java:45` e `DocumentoOrquestradorService.java:90` abrem `file.getInputStream()` sem `try-with-resources`.
   - `DashboardManutencaoService.java:46-48` carrega **todos** os `ChamadoManutencao` do período em memória apenas para calcular duas médias aritméticas.
   - Bug de formatação em `ChamadoManutencaoService.java:263-267` (`.formatted(...)` sem `%s` na string) e bug de ação de auditoria em `TipoMovelService.java:77` (`@Auditable(action = AuditAction.INSERT)` no método `atualizar`).
   - `CatalogoManutencaoService.java:109-115` e `133-139`: `listarCategoriasAtivas()` e `listarSubcategoriasAtivas()` invocam `findAllByOrderByOrdemExibicaoAscNomeAsc()`, retornando registros inativos apesar do nome do método e do cache.
8. **Resquícios legados, `Dockerfile` e cobertura de testes:**
   - `TokenService.java:88` usa `new Date()`, `AuthService.java:16` usa `jakarta.transaction.Transactional`, `ServidorDocumentoService.java:73` usa `Collectors.toList()`, `pom.xml` contém dependência morta `org.javers:javers-core:7.11.7` (0 usos) e `okhttp:4.12.0` manual, e há inconsistência entre `org.jetbrains.annotations.NotNull` e `org.jspecify.annotations.NonNull`.
   - `Dockerfile:12-17` executa o container como `root`, usa `ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]` sem `exec` (JVM não recebe `SIGTERM` para *graceful shutdown*) e não define `HEALTHCHECK`.
   - Apenas **3 classes de teste** (`CadPgmApiApplicationTests`, `TipoCertificadoTest`, `ProcuradorMapperTest`) cobrem 248 classes de produção (~1%).

---

### 2.2. Segurança e Implementação de Autenticação com JWT

#### Análise do Ciclo de Vida e Criptografia do Token (`TokenService.java`)
- **Algoritmo e Chave:** Usa `HMAC256` (HS256) da biblioteca `com.auth0:java-jwt:4.6.0` (que valida explicitamente o algoritmo esperado via `JWT.require(algorithm)`, protegendo contra ataques de `alg: none` — ponto positivo). Porém:
  - **Vazamento de segredo em código-fonte (`TokenService.java:42`):** O Javadoc expõe literalmente um segredo real de desenvolvimento: `"P@uloP@tN@nda131105"`.
  - **Mascaramento de baixa entropia (`TokenService.java:63-71`):** Aplicar `SHA-256` sobre uma `String` curta apenas preenche 256 bits de tamanho de saída, mas **não adiciona entropia** — uma senha fraca como `"123456"` passa silenciosamente em produção em vez de falhar no startup (*fail-fast*).
- **Bug de Expiração por Fuso Horário (`TokenService.java:113-118, 130`):**
  - `LocalDateTime.now().plusHours(4).toInstant(ZoneOffset.of("-03:00"))` assume que a JVM roda em `-03:00`. No container `eclipse-temurin:21-jre-alpine` (UTC por padrão), `LocalDateTime.now()` já está em UTC; ao associar `-03:00`, o sistema **soma 3 horas extras indevidas**, estendendo tokens de acesso para **7 horas** e tokens de recuperação para **3h30min**!
- **Vulnerabilidade de *Token Confusion* (`TokenService.java:101-111` vs `121-149`):**
  - Ambos os tokens (acesso e recuperação de senha) usam a mesma chave HMAC e o mesmo `iss` (`"API Cad PGM"`). `validateToken()` não exige `withClaim("type", "access")` nem valida `aud` (`audience`). Caso um `email` coincida com um `userName`, um token de `reset_password` pode autenticar requisições na API.
- **Exposição do Hash BCrypt no Payload do JWT e na URL (`TokenService.java:128`, `AuthController.java:106`):**
  - `generatePasswordRecoveryToken` grava `.withClaim("hash", usuario.getPassword())` dentro do JWT (codificado apenas em Base64URL, **não criptografado**!) e o envia em query string (`/auth/redefinir-senha?token=...` e `GET /api/v1/auth/validate-reset-token?token=...`). O hash BCrypt fica exposto em logs de proxy, histórico de navegador, provedores de e-mail e cabeçalhos `Referer`.
- **Ausência de Refresh Token, `jti` e Revogação (`AuthController.java:45-60`):**
  - O endpoint `/api/v1/auth/logout` apenas grava log de auditoria e delega ao frontend apagar o token. Tokens roubados ou encerrados continuam válidos por até 4–7 horas. Não há *Refresh Token* com rotação nem *denylist*/versionamento de sessão (`tokenVersion`).

#### Análise da Configuração do Spring Security & Endpoints (`SecurityConfig.java`, `SecurityFilter.java`, `AuthService.java`, `PasswordResetService.java`)
- **CRÍTICO — Broken Access Control / Escalamento de Privilégio (OWASP A01):**
  - `SecurityConfig.java:69` exige apenas `.anyRequest().authenticated()`. Enquanto `manutencao/` e `inventario/` utilizam `@PreAuthorize` granular, **13 controllers centrais** (`UsuarioController`, `AuditController`, `ServidorController`, `ServidorDocumentoController`, `ProcuradorController`, `CargoController`, `SetorController`, `FeriadoController`, `SistemaController`, `StatusController`, `VinculoController`, `AliasController`, `DashboardController`) possuem **zero** `@PreAuthorize`.
  - Em `UsuarioService.resetPasswordByAdmin(id)` (`UsuarioService.java:129-162`), não existe sequer a checagem `onlyAdminMakeChange`, permitindo que **qualquer usuário autenticado** resete a senha do Super Admin `pgmnet` e receba a nova senha em texto plano no retorno HTTP.
  - Em `UsuarioService.updateProfile(id, dto)` (`UsuarioService.java:100`), qualquer usuário pode alterar o campo `permissions` de sua própria conta para `["admin"]`.
- **CRÍTICO — Origin Header Injection / Password Reset Poisoning (`AuthController.java:75`, `PasswordResetService.java:51-56`):**
  - O header HTTP `Origin` (controlado pelo atacante) é concatenado sem validação de *allowlist* na URL do e-mail de recuperação (`origin + "/auth/redefinir-senha?token=" + token`), permitindo roubo direto do token de redefinição e do hash BCrypt.
- **ALTO — Exposição Pública do Actuator (`SecurityConfig.java:59-66`, `application.yml:34`):**
  - `/actuator/threaddump`, `/actuator/metrics` e `/actuator/metrics/**` estão com `.permitAll()`, expondo estado interno de threads, nomes de classes, métricas de negócio/JVM e vetor de DoS via *safepoints* repetidos. Em `application.yml:34`, `health.show-details` está `always` como base.
- **ALTO — Bypass Server-Side de `isForcePasswordChange` (`AuthService.java:61`, `SecurityFilter.java`):**
  - O login emite um JWT com todas as roles mesmo quando `forcePasswordChange = true`, e o `SecurityFilter` nunca bloqueia o acesso às demais rotas, deixando a restrição apenas no frontend.
- **ALTO — Enumeração de E-mails no `/forgot-password` (`PasswordResetService.java:32-34`):**
  - Contrariando o próprio comentário/Swagger do `AuthController` ("Retorna sempre 200 OK"), o service lança `ResourceNotFoundException` (HTTP 404) quando o e-mail não existe.
- **MÉDIO — Falhas no `SecurityFilter`, Erros 401/403, CORS, Cache-Control e Senhas:**
  - `SecurityFilter.java:47` não trata `UnauthorizedException` de `UserAuthCacheService` (retorna HTTP 500 se o usuário do token foi removido).
  - `SecurityConfig` não configura `AuthenticationEntryPoint` nem `AccessDeniedHandler` customizados; desliga globalmente `headers.cacheControl()` (linha 73); e `InventarioController.java:131` define `.cachePublic()` em endpoint restrito.
  - Mensagens de erro da API contêm HTML (`<strong>`, `<br/>`), incentivando `innerHTML` inseguro no frontend; `EmailService` concatena `link` e `p.nome()` em HTML sem *escaping*.
  - `BCryptPasswordEncoder` usa força padrão (10) e `ResetPasswordRequestDTO` permite até 255 caracteres (BCrypt trunca silenciosamente após 72 bytes); `ForceChangePasswordRequestDTO` não valida tamanho mínimo; inexiste *rate limiting* em `/login` e `/forgot-password`.
  - Roles sem padronização (`admin-daglc` usada como *magic string* nos controllers e ausente de `SecurityRoles.java`).

---

### 2.3. Árvore de Diretórios, Pastas e Organização de Arquivos

#### Diagnóstico do Modelo de Empacotamento
O projeto apresenta um **híbrido desalinhado** de dois paradigmas na mesma raiz (`br.gov.rn.natal.cadpgmapi`):
- **Núcleo legado (*Package by Layer*):** `controller/`, `service/`, `repository/`, `entity/`, `dto/`, `mapper/`, `enums/`, `models/`.
- **Módulos mais recentes (*Package by Feature*):** `audit/`, `auth/`, `dashboard/`, `inventario/`, `load_pdf/`, `manutencao/`, `notifications/`.

#### Inconsistências Estruturais e Vazamentos Identificados
| Categoria | Evidência Real no Repositório | Impacto |
| :--- | :--- | :--- |
| **Classe órfã na raiz** | `br.gov.rn.natal.cadpgmapi.AuditLogListener` fora de `audit/` | Quebra coesão do módulo de auditoria e dificulta descoberta. |
| **DTO no pacote errado** | `dto/response/email/ResetPasswordRequestDTO.java` (um *Request* dentro de `response/`!) | Confusão semântica grave para manutenção e leitura. |
| **Convenção Java violada** | Pacote `load_pdf/` (`snake_case` + nome de ação técnica) | Viola JLS/convenções Java (`documento` ou `storage`) e já atende também fotos de `Servidor` e `Inventario`, não apenas PDFs. |
| **Plural vs. Singular** | `audit/controllers`, `load_pdf/controllers` (plural) vs `auth/controller` (singular) + `auth/mappers` (plural!) vs `inventario/domain/entity` | Falta de padrão único de nomenclatura entre módulos. |
| **Pacotes "gaveta" de 1 arquivo** | `models/ServidorShadowProjection.java` e `utils/EntityChangeEvent.java` | Fragmentação artificial; `EntityChangeEvent` é um evento de domínio/infra, não utilitário. |
| **Vazamento JPA -> Controller** | `BaseController<E, Req, Res, ID>` força 10 controllers (`UsuarioController`, `ServidorController`, `CargoController`, etc.) a importarem `entity.*` | Acopla a camada HTTP ao modelo de persistência sem necessidade real. |
| **Orquestração de Storage no Controller** | `ServidorController.java:49,246` e `InventarioController.java:40,127` injetam e chamam `DocumentoStorageService` diretamente | Quebra isolamento de camadas (Controller acessando infraestrutura MinIO diretamente). |
| **Versionamento inconsistente de rota** | `NotificationController.java:15` usa `/api/notifications` enquanto todos os outros 25 controllers usam `/api/v1/...` | Quebra padrão de API e regras de roteamento de proxy/gateway. |
| **Código morto/órfão** | `RegisterUserMapper`, `UsuarioRegisterRequestDTO`, `UsuarioRegisterResponseDTO`, `UsuarioUpdateMapper`, `AuditLogRequestDTO` (sem uso ativo) | Ruído cognitivo e manutenção de classes nunca executadas. |

---

### 2.4. Aplicação do Princípio DRY (*Don't Repeat Yourself*)

#### Duplicações Relevantes (Falta de Abstração)
1. **Boilerplate replicado em 8 Services Auxiliares** (`AliasService`, `CargoService`, `SetorService`, `SistemaService`, `VinculoService`, `ProcuradorService`, `FeriadoService`, `StatusService`):
   - Todos sobrescrevem `findAll(Pageable)`, `findByFilterName(String, Pageable)` e `findAllSelect()` com anotações `@Cacheable` quase idênticas e implementam `beforeCreate`/`beforeUpdate` copiados literalmente — prova irrefutável: o comentário `// Só valida duplicidade se o usuário estiver de fato tentando MUDAR o e-mail` foi copiado de `AliasService` para `CargoService:78`, `SetorService:77`, `ProcuradorService:107`, `SistemaService:79`, `VinculoService:78` e `StatusService:65`, além da tag HTML quebrada `<strong>)` em `CargoService:82`.
2. **Três Helpers de Auditoria duplicando a mesma engine de Diff:**
   - `InventarioAuditHelper`, `CatalogoAuditHelper` e `SalaAuditHelper` duplicam os mesmos métodos privados (`appendDiff`, `finalizarDiff`, `formatarTexto`, `formatarStatus`, `formatarBooleano`), coexistindo com `AuditDiffUtil` (reflection) e a dependência não utilizada `javers-core`.
3. **Mapeamento DTO manual duplicado nos módulos novos:**
   - Embora **MapStruct 1.6.3** esteja configurado no `pom.xml` e usado nos 12 mappers da raiz, os módulos `inventario/`, `manutencao/` e `load_pdf/` ignoram MapStruct e escrevem métodos manuais `toResponseDTO(...)` em 8 services (`TipoMovelService`, `DescricaoCaracteristicaService`, `InventarioService`, `SalaService`, `CatalogoManutencaoService`, `ChamadoManutencaoService`, `RequisicaoEcidadeService`, `ServidorDocumentoService`).
4. **Validação de imagens (*Magic Numbers*) e streaming de fotos duplicados:**
   - `ServidorService.detectImageFormat` (`ServidorService.java:689-712`) e `InventarioService.detectarFormatoImagem` (`InventarioService.java:298-314`) são cópias idênticas; o mesmo ocorre com o streaming de foto em `ServidorController.exibirFotoPerfil` (`233-258`) e `InventarioController.obterFoto` (`121-134`).
5. **Extração do usuário autenticado duplicada:**
   - `NotificationController.extrairPrincipal` (`34-45`), `ChamadoManutencaoService.getUsuarioAutenticado` (`758-774`) e `UsuarioService.getLoggedUser` (`334-342`) repetem a leitura manual do `SecurityContextHolder`.
6. **Normalização de strings/coleções e validações internas:**
   - Normalização de listas de strings repetida 3 vezes (`ServidorService:306-314`, `ServidorService:352-360`, `NormalizedCollectionKeyGenerator:22-30`).
   - Validações de unicidade de CPF, Matrícula, E-mail Pessoal e Institucional duplicadas entre `ServidorService.beforeCreate` (`501-540`) e `beforeUpdate` (`543-591`).
   - `trimmedOrNull` (`ServidorService:678`) duplicado como `normalizarTextoOpcional` (`SalaService:216`).
   - Blocos idênticos de `datasource`, `mail`, `api.security`, `app.mail` e `minio` repetidos entre `application-dev.yml` e `application-prod.yml`.
   - Montagem de HTML + imagem inline `logo.png` duplicada em `EmailService.java` (`35-85` vs `87-171`).
   - Constantes de domínio/segurança duplicadas: `"pgmnet"` em `Usuario.java:108` e `UsuarioService.java:49`; `"admin-daglc"` espalhada em controllers sem constar em `SecurityRoles.java`.

#### Avaliação Crítica: Abstração Prematura / Acoplamento Indevido
- **`BaseController<E, Req, Res, ID>` e `BaseGenericService<E, Req, Res, ID>`:** Representam um caso clássico de **herança excessivamente genérica** que gera mais acoplamento do que benefício em entidades ricas como `Servidor` e `Usuario`:
  - Expõe automaticamente `POST`, `PUT`, `DELETE`, `GET /select` sem permitir `@PreAuthorize` específico por recurso sem sobrescrever métodos.
  - Obriga o uso de `entityManager.refresh(existingEntity)` em **todo** `update` (`BaseGenericService.java:115`), gerando `SELECT` extra desnecessário até para tabelas simples (`Cargo`, `Status`).
  - Levou `ServidorService` a ter 723 linhas com *hooks* frágeis (`beforeCreate`, `beforeUpdate`, `afterSave`, `performDelete`), *field shadowing* de `EntityManager` (`ServidorService.java:49`) e mistura de responsabilidades.
  - Em contrapartida, `ChamadoManutencaoService` (933 linhas) e `CatalogoManutencaoService` (662 linhas) sofrem do problema oposto: acumulam múltiplas responsabilidades em *God Services* que deveriam ser decompostos por caso de uso/subdomínio.

---

### 2.5. Estratégia e Adequação do Uso de Cache

#### Adequação ao Porte Atual
A adoção de **Spring Cache + Caffeine (in-memory local)** com `recordStats()`, `maximumSize` e `expireAfterWrite` explícitos em `CacheConfig.java` é **tecnicamente coerente** para o porte atual da aplicação (sistema administrativo/intranet municipal rodando em instância única). Introduzir **Redis** neste estágio seria *over-engineering* (latência de rede, custo operacional e serialização desnecessários) — **desde que** a arquitetura permaneça em instância única. Caso haja escalonamento horizontal (2+ réplicas no Docker/Kubernetes), o cache local + SSE em memória gerarão inconsistência entre nós, exigindo migração para Redis (cache + Pub/Sub).

#### Problemas Críticos, Bugs de Invalidação e *Over-Engineering*
1. **Bug de SpEL que derruba o endpoint com HTTP 500 (`DescricaoCaracteristicaService.java:59-62`):**
   - `key = "... #descricao.trim().toLowerCase : null ..."` — falta `()` em `toLowerCase()`. Qualquer busca textual não vazia lança `SpelEvaluationException` em runtime.
2. **Dados Obsoletos (*Stale Data*) por 12 horas em `TipoMovelService`:**
   - `TipoMovelService` usa `@Cacheable` em `INVENTARIO_AUXILIARES_PAGINADO` (TTL 6h) e `INVENTARIO_TIPOS_ATIVOS` (TTL 12h), mas **não injeta `ApplicationEventPublisher` nem publica `EntityChangeEvent`** em `criar`, `atualizar` ou `alterarStatus`.
3. **Eventos mortos e Dashboard de Manutenção nunca invalidado:**
   - `ChamadoManutencaoService` publica `EntityChangeEvent(chamado)` em 6 pontos (`208, 355, 468, 573, 635, 732`), mas `GlobalCacheListener` **não possui ramo para `ChamadoManutencao`** — `MANUTENCAO_DASHBOARD` nunca é invalidado após alterações de chamados.
4. **Invalidação incompleta e duplicada para `Alias` (`GlobalCacheListener.java:67-74`):**
   - `CacheNames.SERVIDORES` é passado **duas vezes** (`70-71`), enquanto `CacheNames.AUXILIARES_PAGINADAS` foi **esquecido**, deixando listagens paginadas de aliases obsoletas por até 6 horas.
5. **Chaves de cache incompletas / colisão de ordenação:**
   - `CatalogoManutencaoService.java:86` omite `#pageable.sort.toString()` na chave de `listarTiposServicosPaginada`, retornando páginas com ordenação errada.
   - `TipoMovelService.java:31` compartilha `INVENTARIO_AUXILIARES_PAGINADO` sem prefixo de entidade (`'tipoMovel'`) e sem `.trim().toLowerCase()`.
   - `NormalizedCollectionKeyGenerator.java:18` só considera `params[0]`; se aplicado a métodos com 2+ parâmetros, causará colisões silenciosas.
   - `ProcuradorService.java:84` usa `T(java.time.LocalDate).now()` sem `ZoneId.of("America/Sao_Paulo")`, criando divergência de chave entre 21h e 23h59 BRT em containers UTC.
6. **Invalidação excessivamente agressiva no `AUTH_USER_PRINCIPAL` (`GlobalCacheListener.java:44,57`):**
   - Qualquer alteração em um único `Usuario` ou `Servidor` executa `cache.clear()` em **todo** o `AUTH_USER_PRINCIPAL`, forçando recarga no MariaDB para todos os usuários logados simultaneamente, em vez de `cache.evict(username)`.
7. ***Over-engineering* na proliferação de 34 caches + cache de paginação com filtros livres:**
   - Cachear listagens paginadas dinâmicas (`SERVIDORES`, `AUXILIARES_PAGINADAS`, `MANUTENCAO_CATALOGO_PAGINADO`, `MANUTENCAO_SALAS_PAGINADAS`, `INVENTARIO_AUXILIARES_PAGINADO`) com 6+ filtros combináveis e `cache.clear()` a cada escrita resulta em baixa taxa de acerto (*hit ratio*), alto *churn* de memória heap (especialmente `Page<ServidorResponseDTO>` com até 500 páginas em RAM) e manutenção frágil no `GlobalCacheListener`.
   - `CacheConfig.java:20` define `allowNullValues(false)`, mas nenhum `@Cacheable` declara `unless = "#result == null"`, criando risco de `IllegalArgumentException` caso algum método retorne `null`.
   - `ServidorService.java:286` faz *self-invocation* (`searchExcluded` -> `listExcluded`), duplicando a mesma página sob duas chaves diferentes (`'all'` e `''`).
8. **Cache HTTP / ETag inadequado:**
   - `EtagConfig.java:17` exclui apenas `/api/notifications/stream`, fazendo `ShallowEtagHeaderFilter` bufferizar em memória heap o binário completo das fotos em `/{id}/photo` e `/{id}/foto`.
   - `SecurityConfig.java:73` desativa `Cache-Control` globalmente para toda a API (em vez de habilitar apenas nos recursos desejados), expondo payloads autenticados sensíveis a cache indevido.

---

## 3. Backlog Ordenado de Falhas e Plano de Refatoração

> Todas as 28 falhas abaixo estão ordenadas **estritamente da mais simples (Nível 1) para a mais complexa (Nível 3)**, aplicando invariavelmente a **Regra de Ouro (4 Pilares)**.

---

### Nível 1 — Simples (Quick Wins / Baixo Esforço)

#### F-01 — Vazamento de segredo real de desenvolvimento em comentário de código-fonte
- **Eixo:** Segurança & JWT
- **Evidência:** `src/main/java/br/gov/rn/natal/cadpgmapi/security/TokenService.java:42`
- **Diagnóstico:** O Javadoc contém literalmente a string do segredo do `.env` (`"P@uloP@tN@nda131105"`), violando práticas básicas de gestão de segredos e permitindo descoberta em repositórios/histórico Git.
- **Recomendação Prática:** Remover imediatamente o segredo do comentário, rotacionar qualquer ambiente que o utilize e varrer o histórico Git se o repositório for compartilhado.

```java
// Como está (TokenService.java:41-42)
 * DEFICIÊNCIA CORRIGIDA (JWT com segredo curto):
 * O segredo do .env de desenvolvimento ("P@uloP@tN@nda131105") tem 20 caracteres = 160 bits.

// Como deve ficar
 * Valida que o segredo JWT configurado possua entropia mínima de 256 bits (32 bytes).
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Elimina vazamento de credencial em código-fonte e reduz risco de forjamento de JWT em ambientes que reutilizam o segredo de dev.
  - **Escalabilidade:** Facilita adoção segura de pipelines CI/CD e *secret scanners* automatizados sem falsos/verdadeiros positivos.
  - **Manutenção:** Mantém documentação técnica livre de dados específicos de máquina local.
  - **Performance:** Sem impacto negativo (neutro).

---

#### F-02 — Erro de sintaxe SpEL (`toLowerCase` sem parênteses) causando HTTP 500 em runtime
- **Eixo:** Cache
- **Evidência:** `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/DescricaoCaracteristicaService.java:59-62`
- **Diagnóstico:** A expressão `#descricao.trim().toLowerCase` omite os parênteses `()`, causando `SpelEvaluationException` sempre que o filtro textual `descricao` é informado.
- **Recomendação Prática:** Corrigir a invocação do método SpEL para `#descricao.trim().toLowerCase()`.

```java
// Como está (DescricaoCaracteristicaService.java:59-62)
@Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
        key = "{'caracteristicas', #tipoMovelId, #descricao != null && !#descricao.isBlank() ? " +
                "#descricao.trim().toLowerCase : null, #ativo, #pageable.pageNumber, " +
                "#pageable.pageSize, #pageable.sort.toString()}")

// Como deve ficar
@Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
        key = "{'caracteristicas', #tipoMovelId, #descricao != null && !#descricao.isBlank() ? " +
                "#descricao.trim().toLowerCase() : '', #ativo, #pageable.pageNumber, " +
                "#pageable.pageSize, #pageable.sort.toString()}")
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Evita erro 500 não tratado com possível exposição de detalhes internos de SpEL.
  - **Escalabilidade:** Normaliza a chave de cache para minúsculas, impedindo fragmentação de entradas por caixa alta/baixa.
  - **Manutenção:** Corrige defeito latente de fácil detecção por testes unitários.
  - **Performance:** Garante aproveitamento efetivo do cache em consultas filtradas sem custo de exceção.

---

#### F-03 — SQL logging habilitado em produção (`show-sql: true` + `format_sql: true`)
- **Eixo:** Java 21+ & Spring Boot
- **Evidência:** `src/main/resources/application-prod.yml:14` e `src/main/resources/application.yml:13`
- **Diagnóstico:** O Hibernate imprime toda query SQL formatada diretamente em `System.out` em ambiente de produção.
- **Recomendação Prática:** Definir `show-sql: false` em `application-prod.yml` e mover `hibernate.format_sql: true` exclusivamente para `application-dev.yml`.

```yaml
# Como está (application-prod.yml:11-14)
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: true

# Como deve ficar (application-prod.yml)
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Evita exposição da estrutura do banco de dados e padrões de consultas em coletores de log de produção.
  - **Escalabilidade:** Reduz drasticamente o volume de logs em disco/container sob carga elevada.
  - **Manutenção:** Mantém logs de produção limpos e focados em eventos de negócio e erros reais.
  - **Performance:** Elimina I/O síncrono bloqueante em `System.out` (que utiliza `PrintStream` sincronizado, causando *pinning* em Virtual Threads!) e formatação de strings a cada query.

---

#### F-04 — Sintaxe Bash incorreta (`:-`) em placeholder Spring do `FRONTEND_URLS` e IPs locais em produção
- **Eixo:** Java 21+ & Spring Boot / Segurança (CORS)
- **Evidência:** `src/main/resources/application-prod.yml:37` e `src/main/resources/application-dev.yml:33`
- **Diagnóstico:** Spring usa `${VAR:default}` (dois-pontos), não `${VAR:-default}` (Bash). Sem `FRONTEND_URLS`, o Spring configura `-http://localhost:8080` como origem permitida. Além disso, `application-prod.yml` nunca deve ter fallback para `localhost` ou IP privado hardcoded (`192.168.1.9`).
- **Recomendação Prática:** Exigir `FRONTEND_URLS` obrigatoriamente em `application-prod.yml` (`${FRONTEND_URLS}`) e corrigir o separador em `application-dev.yml` para `:`.

```yaml
# Como está (application-prod.yml:35-37)
app:
  frontend:
    urls: ${FRONTEND_URLS:-http://localhost:8080,http://192.168.1.9:8080}

# Como deve ficar (application-prod.yml)
app:
  frontend:
    urls: ${FRONTEND_URLS} # Fail-fast se variável não for definida em produção

# E em application-dev.yml:
app:
  frontend:
    urls: ${FRONTEND_URLS:http://localhost:8081,http://localhost:4200}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Impede que origens `localhost` ou IPs de rede interna sejam aceitas em CORS de produção com `allowCredentials(true)`.
  - **Escalabilidade:** Garante previsibilidade de deploy entre múltiplos ambientes via 12-Factor App (*fail-fast*).
  - **Manutenção:** Elimina bugs sutis de CORS difíceis de diagnosticar causados pelo caractere `-` na URL.
  - **Performance:** Neutro (avaliação feita apenas no boot).

---

#### F-05 — Exposição pública de `/actuator/threaddump`, `/actuator/metrics/**` e detalhes de `health`
- **Eixo:** Segurança & Spring Boot
- **Evidência:** `src/main/java/br/gov/rn/natal/cadpgmapi/config/SecurityConfig.java:59-66` e `src/main/resources/application.yml:31-34`
- **Diagnóstico:** Endpoints sensíveis do Spring Boot Actuator estão liberados com `.permitAll()`, e `application.yml` define `show-details: always` por padrão.
- **Recomendação Prática:** Permitir publicamente apenas `/actuator/health/liveness` e `/actuator/health/readiness` (ou `/actuator/health` sem detalhes), restringindo demais rotas do Actuator a `hasAuthority('admin')` e ajustando `application.yml` para `show-details: when_authorized`.

```java
// Como está (SecurityConfig.java:59-66)
.requestMatchers(HttpMethod.GET,
        "/actuator/info",
        "/actuator/threaddump",
        "/actuator/metrics",
        "/actuator/metrics/**",
        "/actuator/health/**"
).permitAll()

// Como deve ficar
.requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
.requestMatchers("/actuator/**").hasAuthority(SecurityRoles.ADMIN)
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Bloqueia vazamento de stack traces/threads, bibliotecas e métricas internas, além de mitigar DoS por disparo contínuo de *threaddumps* (JVM safepoints).
  - **Escalabilidade:** Mantém *probes* de liveness/readiness funcionais para Docker/Kubernetes sem expor telemetria sensível.
  - **Manutenção:** Centraliza governança de observabilidade com política de privilégio mínimo.
  - **Performance:** Evita pausas de JVM (*Stop-The-World* safepoint) provocadas por requisições não autorizadas em `/actuator/threaddump`.

---

#### F-06 — Validações ausentes em endpoints e DTOs (`@Valid`, tamanho de senha e limite de paginação)
- **Eixo:** Java 21+ & Spring Boot / Segurança
- **Evidência:** `ServidorController.java:225`, `ServidorDocumentoController.java:112`, `ForceChangePasswordRequestDTO.java:6`, `ResetPasswordRequestDTO.java:11`, `application.yml`
- **Diagnóstico:** `reactivate` não possui `@Valid`; `ForceChangePasswordRequestDTO` aceita senha de 1 caractere; `ResetPasswordRequestDTO` permite até 255 caracteres (BCrypt trunca após 72 bytes); e falta limite global `max-page-size` no Spring Data Web.
- **Recomendação Prática:** Adicionar `@Valid` nos endpoints, impor `@Size(min = 8, max = 72)` em todos os DTOs de senha e configurar `spring.data.web.pageable.max-page-size: 100` em `application.yml`.

```java
// Como está (ForceChangePasswordRequestDTO.java:5-7)
public record ForceChangePasswordRequestDTO(
        @NotBlank(message = "A Senha é obrigatória") String newPassword
) {}

// Como deve ficar
public record ForceChangePasswordRequestDTO(
        @NotBlank(message = "A Senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        String newPassword
) {}
```

```yaml
# Adicionar em application.yml
spring:
  data:
    web:
      pageable:
        default-page-size: 20
        max-page-size: 100
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Impede senhas triviais, elimina truncamento silencioso do BCrypt (>72 bytes) e previne ataques de exaustão de memória/banco via `?size=100000`.
  - **Escalabilidade:** Protege o pool de conexões e heap da JVM contra queries gigantes sem paginação limitada.
  - **Manutenção:** Elimina validações manuais espalhadas em controllers ao adotar configuração nativa do Spring Data.
  - **Performance:** Reduz drasticamente o tamanho de respostas serializadas e o uso de RAM/CPU no MariaDB e na JVM.

---

#### F-07 — Bugs pontuais de auditoria, formatação, filtro ativo e geração de `SecureRandom`
- **Eixo:** Java 21+ & Spring Boot
- **Evidência:** `TipoMovelService.java:77`, `ChamadoManutencaoService.java:263-267`, `CatalogoManutencaoService.java:109-139`, `UsuarioService.java:325`, `ServidorService.java:693,718`
- **Diagnóstico:**
  1. `TipoMovelService.atualizar` registra `AuditAction.INSERT` em vez de `AuditAction.UPDATE`.
  2. `ChamadoManutencaoService:263` chama `.formatted(chamado.getEstado().getRotulo())` sem `%s` no texto.
  3. `CatalogoManutencaoService.listarCategoriasAtivas()` e `listarSubcategoriasAtivas()` não filtram `ativo = true` no repositório.
  4. `UsuarioService.generateRandomPassword` instancia `new SecureRandom()` a cada chamada em vez de reutilizar constante `private static final SecureRandom`.
  5. `ServidorService.cpfFormat` faz `substring(9, 11)` sem validar comprimento.
- **Recomendação Prática:** Corrigir as anotações, placeholder `%s`, queries `findByAtivoTrueOrderByOrdemExibicaoAscNomeAsc()`, reusar `SecureRandom` estático e sanitizar o CPF antes de formatar.

```java
// Como está (TipoMovelService.java:77)
@Auditable(action = AuditAction.INSERT, entity = "Tipo de Móvel")
public TipoMovelResponseDTO atualizar(Integer id, TipoMovelRequestDTO dto)

// Como deve ficar
@Auditable(action = AuditAction.UPDATE, entity = "Tipo de Móvel")
public TipoMovelResponseDTO atualizar(Integer id, TipoMovelRequestDTO dto)

// Como está (ChamadoManutencaoService.java:263-266)
throw new BusinessException("""
        Não é possível alterar dados administrativos de
        um chamado que já se encontra
        """.formatted(chamado.getEstado().getRotulo()).strip());

// Como deve ficar
throw new BusinessException(
        "Não é possível alterar dados administrativos de um chamado que já se encontra %s."
                .formatted(chamado.getEstado().getRotulo()));
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Garante integridade da trilha de auditoria forense (`UPDATE` vs `INSERT`) e impede vazamento de registros inativos em dropdowns operacionais.
  - **Escalabilidade:** Reutilizar instância única de `SecureRandom` evita contenção de entropia do SO sob alta concorrência.
  - **Manutenção:** Corrige contratos enganosos de métodos e mensagens quebradas ao usuário.
  - **Performance:** Reduz alocações desnecessárias e evita retornar registros inativos nos caches de catálogo.

---

#### F-08 — Bugs de invalidação e chaves de cache (`TipoMovelService`, `GlobalCacheListener`, `CatalogoManutencaoService`, `ProcuradorService`)
- **Eixo:** Cache
- **Evidência:** `TipoMovelService.java:31,55-117`, `GlobalCacheListener.java:67-74,156-184`, `CatalogoManutencaoService.java:86`, `ProcuradorService.java:84`
- **Diagnóstico:**
  - `TipoMovelService` não publica `EntityChangeEvent` -> *stale data* de 12 horas.
  - `GlobalCacheListener` não trata `ChamadoManutencao` (6 eventos ignorados, `MANUTENCAO_DASHBOARD` nunca invalidado) e no ramo `Alias` duplica `SERVIDORES` esquecendo `AUXILIARES_PAGINADAS`.
  - `CatalogoManutencaoService.listarTiposServicosPaginada` omite `#pageable.sort.toString()` na chave.
  - `TipoMovelService.listarPaginado` omite prefixo `'tipoMovel'` e `.trim().toLowerCase()`.
  - `ProcuradorService.listarCertificadosProximosDoVencimento` usa `LocalDate.now()` sem `ZoneId.of("America/Sao_Paulo")`.
- **Recomendação Prática:** Publicar `EntityChangeEvent` em `TipoMovelService`, corrigir o ramo de `Alias` e adicionar `ChamadoManutencao` no `GlobalCacheListener`, incluir `sort` e prefixo normalizado nas chaves SpEL e fixar fuso horário na chave de certificados.

```java
// Como está (CatalogoManutencaoService.java:85-86)
@Cacheable(value = CacheNames.MANUTENCAO_CATALOGO_PAGINADO,
        key = "{ 'tiposServico', #subcategoriaId, #pageable.pageNumber, #pageable.pageSize }")

// Como deve ficar
@Cacheable(value = CacheNames.MANUTENCAO_CATALOGO_PAGINADO,
        key = "{ 'tiposServico', #subcategoriaId, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString() }")
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Evita que itens desativados (como tipos de móveis ou chamados) continuem visíveis como ativos por horas.
  - **Escalabilidade:** Elimina colisões de chaves entre diferentes ordenações e módulos que compartilham regiões de cache.
  - **Manutenção:** Remove eventos "mortos" e alinha o comportamento real do cache com a intenção documentada.
  - **Performance:** Mantém precisão do cache evitando inconsistência funcional que obrigaria usuários a recarregar repetidamente ou reiniciar o servidor.

---

#### F-09 — Vazamento de `InputStream` no MinIO e remoção prematura de foto antes do upload
- **Eixo:** Java 21+ & Spring Boot
- **Evidência:** `load_pdf/services/DocumentoStorageService.java:45`, `load_pdf/services/DocumentoOrquestradorService.java:90`, `inventario/service/InventarioService.java:203-218`
- **Diagnóstico:** `file.getInputStream()` não é fechado com `try-with-resources` ao ler *magic numbers* e ao enviar para o MinIO. Em `InventarioService.uploadFoto`, o objeto antigo é excluído antes de o novo upload ser concluído.
- **Recomendação Prática:** Envolver todo `InputStream` em `try-with-resources` (usando `readNBytes(4)`) e inverter a ordem no `InventarioService`: subir a nova foto -> persistir no banco -> remover a foto antiga somente após sucesso (idealmente em `TransactionPhase.AFTER_COMMIT`).

```java
// Como está (DocumentoStorageService.java:40-48)
minioClient.putObject(PutObjectArgs.builder()
        .bucket(minioConfig.getBucketName())
        .object(path)
        .stream(file.getInputStream(), file.getSize(), -1L)
        .contentType(file.getContentType())
        .build());

// Como deve ficar
try (InputStream is = file.getInputStream()) {
    minioClient.putObject(PutObjectArgs.builder()
            .bucket(minioConfig.getBucketName())
            .object(path)
            .stream(is, file.getSize(), -1L)
            .contentType(file.getContentType())
            .build());
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Previne exaustão de *file descriptors* do SO (DoS) e evita perda irreversível de evidências patrimoniais em falhas parciais.
  - **Escalabilidade:** Libera recursos nativos imediatamente sob uploads concorrentes em lote.
  - **Manutenção:** Adota padrão idiomático Java de gestão determinística de recursos (`AutoCloseable`).
  - **Performance:** Reduz pressão sobre o *Garbage Collector* e limites de descritores abertos do container Alpine.

---

#### F-10 — Bug de fuso horário na expiração dos JWTs e uso de API legada `new Date()`
- **Eixo:** Segurança & JWT / Java 21+
- **Evidência:** `src/main/java/br/gov/rn/natal/cadpgmapi/security/TokenService.java:88,113-118,130`
- **Diagnóstico:** `LocalDateTime.now().plusHours(4).toInstant(ZoneOffset.of("-03:00"))` soma 3h extras quando o container roda em UTC (7h de sessão e 3h30min de reset!). Além disso, linha 88 usa `new Date()`.
- **Recomendação Prática:** Usar exclusivamente `Instant.now()` + `Duration`/`ChronoUnit` (independente do fuso do servidor/container).

```java
// Como está (TokenService.java:88, 113-118)
.withIssuedAt(new Date())
.withExpiresAt(generateExpirationDate());
...
private Instant generateExpirationDate() {
    return LocalDateTime.now().plusHours(4).toInstant(ZoneOffset.of("-03:00"));
}

// Como deve ficar
Instant now = Instant.now();
...
.withIssuedAt(now)
.withNotBefore(now)
.withExpiresAt(now.plus(accessTokenTtl)); // ex.: Duration.ofMinutes(15) com refresh token
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Elimina a janela de exposição indevida de +3 horas em tokens de acesso e recuperação dentro de containers Docker em UTC.
  - **Escalabilidade:** Garante comportamento determinístico em qualquer região/timezone de infraestrutura cloud ou on-premise.
  - **Manutenção:** Remove API legada `java.util.Date` e fragilidade de *offset* fixo (`-03:00`).
  - **Performance:** `Instant.now()` evita conversões redundantes de calendário local.

---

#### F-11 — `Dockerfile` rodando como `root`, sem `exec` no `ENTRYPOINT` e sem `HEALTHCHECK`
- **Eixo:** Java 21+ & Spring Boot / Segurança
- **Evidência:** `Dockerfile:11-17`
- **Diagnóstico:** O container executa a JVM como usuário `root` e usa `sh -c "java ..."` sem `exec`, fazendo o shell ser PID 1 e impedindo a JVM de receber `SIGTERM` (*graceful shutdown* quebrado).
- **Recomendação Prática:** Criar usuário não-root, adicionar `exec` no `ENTRYPOINT`, ativar `server.shutdown: graceful` e configurar `HEALTHCHECK` apontando para `/actuator/health/readiness`.

```dockerfile
# Como está (Dockerfile:12-17)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=builder /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]

# Como deve ficar
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=builder --chown=appuser:appgroup /app/target/*.jar app.jar
USER appuser
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 $JAVA_OPTS -jar app.jar"]
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Reduz severamente o impacto de uma eventual exploração RCE ao rodar sem privilégios de `root` (princípio do menor privilégio em containers).
  - **Escalabilidade:** `exec` + `graceful shutdown` permitem drenagem limpa de requisições ativas e conexões SSE durante *rolling updates*.
  - **Manutenção:** Facilita orquestração automatizada com detecção real de prontidão via `HEALTHCHECK`.
  - **Performance:** `-XX:MaxRAMPercentage=75.0` alinha o heap da JVM aos limites de cgroup do container, evitando *OOMKilled*.

---

#### F-12 — Limpeza de dependências mortas, classes não utilizadas, `AsyncConfig` vs Virtual Threads e inconsistências menores
- **Eixo:** Java 21+ & Spring Boot / DRY
- **Evidência:** `pom.xml:127-140`, `AsyncConfig.java:27-36`, `AuthService.java:16`, `ServidorDocumentoService.java:73`, `RegisterUserMapper.java`, `UsuarioUpdateMapper.java`, `AuditLogRequestDTO.java`, `UsuarioRegisterRequestDTO.java`, `UsuarioRegisterResponseDTO.java`
- **Diagnóstico:** `javers-core` nunca é importado; 5 classes mortas permanecem no projeto; `AsyncConfig` cria threads de plataforma bloqueando Virtual Threads no `@Async`; `AuthService` importa `jakarta.transaction.Transactional`; `ServidorDocumentoService` usa `Collectors.toList()`; e `org.jetbrains.annotations.NotNull` mistura-se com `org.jspecify.annotations.NonNull`.
- **Recomendação Prática:** Remover `javers-core` e classes órfãs; usar `SimpleAsyncTaskExecutor` com `setVirtualThreads(true)` (ou o executor auto-configurado pelo Spring Boot com `spring.threads.virtual.enabled: true`) com `TaskDecorator` se necessário; padronizar `org.springframework.transaction.annotation.Transactional`, `.toList()` e `org.jspecify.annotations.NonNull`.

```java
// Como está (AsyncConfig.java:27-36)
@Bean(name = "asyncExecutor")
public TaskExecutor asyncExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(2);
    executor.setMaxPoolSize(10);
    executor.setQueueCapacity(500);
    executor.setThreadNamePrefix("async-");
    executor.initialize();
    return executor;
}

// Como deve ficar (aproveitando Virtual Threads do Java 21)
@Bean(name = "asyncExecutor")
public TaskExecutor asyncExecutor() {
    SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("async-vt-");
    executor.setVirtualThreads(true);
    executor.setConcurrencyLimit(100); // evita exaustão do pool HikariCP (20 conexões)
    return executor;
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Remove bibliotecas de terceiros não utilizadas (`javers-core`), encolhendo a superfície de ataque (CVEs transitivos).
  - **Escalabilidade:** Alinha `@Async` às Virtual Threads sem saturar o pool do banco graças ao `concurrencyLimit`.
  - **Manutenção:** Elimina código morto e uniformiza convenções de transações e nulabilidade em todo o projeto.
  - **Performance:** Reduz tempo de build, tamanho do artefato JAR e consumo de memória de stacks de threads de plataforma.

---

### Nível 2 — Moderada (Médio Esforço)

#### F-13 — CRÍTICO: Ausência de controle de acesso (`@PreAuthorize`) em 13 controllers centrais (Escalamento de Privilégio Total)
- **Eixo:** Segurança & JWT (OWASP A01: Broken Access Control)
- **Evidência:** `UsuarioController.java`, `UsuarioService.java:69-162`, `AuditController.java`, `ServidorController.java`, `ServidorDocumentoController.java`, `ProcuradorController.java`, `CargoController.java`, `SetorController.java`, `FeriadoController.java`, `SistemaController.java`, `StatusController.java`, `VinculoController.java`, `AliasController.java`, `DashboardController.java`, `SecurityRoles.java`
- **Diagnóstico:** Qualquer usuário autenticado (mesmo `guest` ou `manutencao`) pode acessar rotas administrativas críticas, resetar a senha do Super Admin `pgmnet` obtendo a senha em texto plano (`POST /api/v1/usuarios/{id}/reset-password`), conceder a si mesmo a role `admin` (`PATCH /api/v1/usuarios/{id}`), ler logs de auditoria e excluir documentos de RH.
- **Recomendação Prática:**
  1. Centralizar todas as constantes de roles em `SecurityRoles` (incluindo `ADMIN_DAGLC`, `RH`, etc.).
  2. Aplicar `@PreAuthorize` explícito em **todos** os controllers (ou por padrão `deny-by-default` em `SecurityConfig` por prefixo de rota + `@PreAuthorize` granular).
  3. Blindar `UsuarioService.resetPasswordByAdmin` exigindo `ADMIN` e chamando `onlyAdminMakeChange(existingUsuario)`, além de nunca permitir que um não-admin manipule `permissions`.

```java
// Como está (UsuarioController.java:64-70)
@PostMapping("/{id}/reset-password")
public ResponseEntity<AdminResetPasswordResponseDTO> resetSenhaAdmin(@PathVariable Integer id) {
    return ResponseEntity.ok(usuarioService.resetPasswordByAdmin(id));
}

// Como deve ficar
@PostMapping("/{id}/reset-password")
@PreAuthorize("hasAuthority(T(br.gov.rn.natal.cadpgmapi.security.SecurityRoles).ADMIN)")
public ResponseEntity<AdminResetPasswordResponseDTO> resetSenhaAdmin(@PathVariable Integer id) {
    return ResponseEntity.ok(usuarioService.resetPasswordByAdmin(id));
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Fecha a vulnerabilidade mais crítica do sistema (Account Takeover de Super Admin e vazamento de dados pessoais/LGPD de servidores e auditoria).
  - **Escalabilidade:** Permite adicionar novos perfis de acesso sem expor inadvertidamente módulos sensíveis.
  - **Manutenção:** Documenta de forma declarativa e auditável quem pode executar cada operação.
  - **Performance:** Avaliação de `@PreAuthorize` ocorre em memória sobre o `AuthenticatedUserPrincipal` já em cache (custo de nanossegundos).

---

#### F-14 — CRÍTICO: Origin Header Injection (Password Reset Poisoning) e Enumeração de E-mails
- **Eixo:** Segurança & JWT
- **Evidência:** `auth/controller/AuthController.java:70-81`, `service/email/PasswordResetService.java:29-56`, `service/email/EmailService.java:56,139`
- **Diagnóstico:** `PasswordResetService.buildRecoveryUrl` concatena o header não confiável `Origin` diretamente no link enviado por e-mail; e `requestEmailRecovery` lança `404 Not Found` quando o e-mail não existe, revelando contas válidas. Além disso, `EmailService` injeta texto diretamente em HTML sem *escaping*.
- **Recomendação Prática:**
  1. Validar `origin` estritamente contra a *allowlist* configurada em `app.frontend.urls` (ou usar sempre uma propriedade dedicada `app.frontend.primary-url`).
  2. Quando `findByEmail` retornar vazio, retornar silenciosamente (sem lançar exceção) devolvendo sempre `200 OK`.
  3. Remover `@Transactional` do método que envia e-mail SMTP (executar consulta em transação curta e disparar envio fora da transação ou de forma `@Async`).
  4. Escapar conteúdo dinâmico com `HtmlUtils.htmlEscape(...)` no `EmailService`.

```java
// Como está (PasswordResetService.java:31-56)
Usuario user = usuarioRepository.findByEmail(email.trim())
        .orElseThrow(() -> new ResourceNotFoundException("E-mail não cadastrado..."));
...
private static String buildRecoveryUrl(String token, String origin) {
    String originRequestUser = (origin == null || origin.isBlank()) ? "http://localhost:4200" : origin;
    return originRequestUser + "/auth/redefinir-senha?token=" + token;
}

// Como deve ficar
Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());
if (userOpt.isEmpty()) {
    return; // Resposta idêntica (200 OK) evita enumeração de contas
}
String safeOrigin = allowedOrigins.stream()
        .filter(allowed -> allowed.equalsIgnoreCase(origin))
        .findFirst()
        .orElse(primaryFrontendUrl);
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Elimina phishing de reset de senha via *Origin spoofing*, bloqueia enumeração de e-mails corporativos e previne *HTML Injection* em e-mails institucionais.
  - **Escalabilidade:** Liberar a transação JPA antes da chamada SMTP impede saturação do pool HikariCP em picos de recuperação de senha.
  - **Manutenção:** Alinha o código real ao contrato já documentado no Swagger do `AuthController`.
  - **Performance:** Reduz tempo de retenção de conexões de banco (de ~2s de SMTP para <5ms de leitura).

---

#### F-15 — CRÍTICO: Exposição do Hash BCrypt no JWT de recuperação, *Token Confusion* e validação fraca da chave JWT
- **Eixo:** Segurança & JWT
- **Evidência:** `security/TokenService.java:31-149`, `auth/controller/AuthController.java:103-115`, `service/email/PasswordResetService.java:75-92`
- **Diagnóstico:**
  1. `generatePasswordRecoveryToken` expõe `usuario.getPassword()` (hash BCrypt) em claim legível em Base64URL e o envia na query string de `GET /validate-reset-token?token=...`.
  2. `validateToken` não verifica `withClaim("type", "access")` nem `aud`, permitindo confusão entre token de reset e token de acesso.
  3. `TokenService` mascara segredos fracos com SHA-256 em vez de rejeitar chaves < 256 bits no startup, e usa *double-checked locking* com `@Value` em campo em vez de inicialização imutável no construtor.
- **Recomendação Prática:**
  1. Injetar propriedades JWT via `@ConfigurationProperties` (`record JwtProperties`) no construtor, validando no boot que a chave decodificada tenha `>= 32 bytes` (256 bits).
  2. Adicionar claims obrigatórias `type` (`"access"` vs `"reset_password"`), `aud` (`"cad-pgm-front"`) e `jti` (`UUID.randomUUID()`). Validar `withClaim("type", "access")` em `validateToken()`.
  3. **Remover `.withClaim("hash", usuario.getPassword())`!** Para invalidação *one-time-use* do token de recuperação, usar token opaco aleatório (256 bits via `SecureRandom`) armazenado como **SHA-256 no banco/tabela dedicada** (ou assinar com chave derivada + `nonce`/hash truncado de uma `passwordUpdatedAt` sem nunca expor o hash BCrypt) e trocar `GET /validate-reset-token?token=...` por `POST` com token no body.

```java
// Como está (TokenService.java:101-131)
public DecodedJWT validateToken(String token) {
    return JWT.require(getHmacAlgorithm()).withIssuer(ISSUER).build().verify(token);
}
...
.withClaim("type", "reset_password")
.withClaim("hash", usuario.getPassword()) // VAZAMENTO DE HASH BCRYPT!

// Como deve ficar (inicialização fail-fast + validação estrita de claims)
public TokenService(JwtProperties props) {
    byte[] secretBytes = props.secret().getBytes(StandardCharsets.UTF_8);
    if (secretBytes.length < 32) {
        throw new IllegalStateException("JWT_SECRET deve possuir no mínimo 32 bytes (256 bits).");
    }
    this.accessAlgorithm = Algorithm.HMAC256(secretBytes);
    this.accessVerifier = JWT.require(accessAlgorithm)
            .withIssuer(ISSUER)
            .withAudience(AUDIENCE)
            .withClaim("type", "access")
            .build();
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Elimina exposição de hashes de senha, impede *token confusion*, previne segredos fracos em produção e retira segredos de URLs/logs de acesso.
  - **Escalabilidade:** `JWTVerifier` pré-construído e imutável é 100% *thread-safe* sob altíssima concorrência sem bloqueios `synchronized`.
  - **Manutenção:** Remove *double-checked locking* artesanal e concentra validação de configuração no startup (*fail-fast*).
  - **Performance:** Elimina recriação de `JWTVerifier` a cada requisição HTTP autenticada.

---

#### F-16 — Bypass server-side de `isForcePasswordChange`, erro 500 no `SecurityFilter` e falta de `AuthenticationEntryPoint`/`AccessDeniedHandler`
- **Eixo:** Segurança & JWT
- **Evidência:** `security/SecurityFilter.java:37-69`, `config/SecurityConfig.java:35-77`, `auth/service/AuthService.java:61`
- **Diagnóstico:**
  1. Um usuário com `forcePasswordChange = true` recebe JWT completo e consegue chamar qualquer endpoint sem trocar a senha.
  2. `SecurityFilter:47` não captura `UnauthorizedException` de `UserAuthCacheService` (retornando HTTP 500 em vez de 401 quando o usuário do token foi excluído).
  3. Ausência de `AuthenticationEntryPoint` e `AccessDeniedHandler` em `SecurityConfig` gera respostas 401/403 inconsistentes ou vazias.
- **Recomendação Prática:**
  1. No `SecurityFilter`, capturar `UnauthorizedException`, limpar o `SecurityContextHolder` e delegar a um `AuthenticationEntryPoint` padronizado (JSON RFC 7807 `401`).
  2. Verificar `Boolean.TRUE.equals(decodedJWT.getClaim("isForcePasswordChange").asBoolean())` (e/ou campo `forcePasswordChange` no `AuthenticatedUserPrincipal`): se verdadeiro, permitir **apenas** `POST /api/v1/auth/force-password-change` e `POST /api/v1/auth/logout`, retornando `403 Forbidden` para qualquer outra rota.
  3. Configurar `.exceptionHandling(...)` no `SecurityFilterChain` com handlers JSON padronizados sem *stack traces*.

```java
// Como deve ficar (trecho no SecurityFilter.java)
try {
    AuthenticatedUserPrincipal principal = userAuthCacheService.loadPrincipalByUsername(username);
    if (!principal.activated()) {
        SecurityContextHolder.clearContext();
        authenticationEntryPoint.commence(request, response, new DisabledException("Usuário desativado."));
        return;
    }
    if (principal.forcePasswordChange() && !isAllowedDuringPasswordChange(request)) {
        SecurityContextHolder.clearContext();
        accessDeniedHandler.handle(request, response, new AccessDeniedException("Troca de senha obrigatória."));
        return;
    }
    // popula SecurityContextHolder...
} catch (UnauthorizedException ex) {
    SecurityContextHolder.clearContext();
    authenticationEntryPoint.commence(request, response, new BadCredentialsException("Credencial inválida."));
    return;
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Garante aplicação real da política de troca obrigatória de senha no servidor e impede vazamento de erros 500 internos no filtro de autenticação.
  - **Escalabilidade:** Mantém a verificação em memória via `AuthenticatedUserPrincipal` em cache, sem queries adicionais ao banco.
  - **Manutenção:** Unifica o contrato de erros `401`/`403` entre camada de filtros Security e camada MVC.
  - **Performance:** Custo desprezível (comparação booleana + path matching em memória).

---

#### F-17 — `GlobalExceptionHandler` incompleto, sem RFC 7807 (`ProblemDetail`) e HTML em mensagens de erro
- **Eixo:** Java 21+ & Spring Boot / Segurança
- **Evidência:** `exception/GlobalExceptionHandler.java:16-142`, `AuthService.java:67,71,75,79`, `AuthenticationService.java:23`, `UsuarioService.java:79,87,137`, `ServidorService.java:506,514,527`
- **Diagnóstico:** Não utiliza `ProblemDetail` (RFC 7807/9457), não captura `Exception.class`, `AccessDeniedException`, `HttpMessageNotReadableException` nem `MethodArgumentTypeMismatchException`, serializa erros de campo como `Map.toString()`, retorna HTTP 409 para todo `BusinessException` e embute tags `<strong>`/`<br/>` nas mensagens da API.
- **Recomendação Prática:** Evoluir `GlobalExceptionHandler` para estender `ResponseEntityExceptionHandler` (ou retornar `ProblemDetail` padronizado com `fieldErrors` estruturados em JSON), adicionar `@ExceptionHandler(Exception.class)` com log de `traceId`/UUID e mensagem genérica segura, remover HTML das mensagens de backend e tratar `ConstraintViolationException` coletando todas as violações com segurança.

```java
// Como está (GlobalExceptionHandler.java:61-77)
Map<String, String> errors = new HashMap<>();
ex.getBindingResult().getFieldErrors().forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));
StandardError error = new StandardError(Instant.now(), 400, "Erro de validação", errors.toString(), request.getRequestURI());

// Como deve ficar (RFC 7807 ProblemDetail)
@ExceptionHandler(MethodArgumentNotValidException.class)
public ProblemDetail handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
    ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Dados de entrada inválidos.");
    pd.setTitle("Erro de Validação");
    pd.setInstance(URI.create(request.getRequestURI()));
    Map<String, String> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
            .collect(Collectors.toMap(FieldError::getField, DefaultMessageSourceResolvable::getDefaultMessage, (a, b) -> a));
    pd.setProperty("errors", fieldErrors);
    return pd;
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Impede vazamento de mensagens internas (`e.getMessage()`) e *stack traces* em exceções inesperadas; elimina risco de XSS no frontend ao remover marcação HTML das respostas JSON.
  - **Escalabilidade:** Contrato de erro previsível e estruturado facilita monitoramento/alertas automatizados por código de erro e `type` URI.
  - **Manutenção:** Reduz acoplamento entre backend e renderização Angular e adota padrão nativo do Spring Boot 3+/4.x.
  - **Performance:** Elimina overhead de fallback repetido para `/error` em erros comuns de requisição/serialização.

---

#### F-18 — *Virtual Thread Pinning* e *Race Condition* na geração de protocolo em `ChamadoManutencaoService`
- **Eixo:** Java 21+ & Spring Boot
- **Evidência:** `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoManutencaoService.java:803-808`
- **Diagnóstico:** `private synchronized String gerarProtocoloUnico()` executa consulta JDBC dentro de bloco `synchronized`, causando **Virtual Thread Pinning** no Java 21 e falhando sob transações concorrentes (isolamento impede enxergar registros não commitados, gerando protocolos duplicados e `DataIntegrityViolationException`).
- **Recomendação Prática:** Substituir `synchronized` + `COUNT(*)` por uma sequência de banco no MariaDB (`CREATE SEQUENCE seq_protocolo_manutencao`) ou tabela contadora diária com `INSERT ... ON DUPLICATE KEY UPDATE seq = LAST_INSERT_ID(seq + 1)` em transação `REQUIRES_NEW` (e, caso precise de lock local temporário, usar `ReentrantLock`, nunca `synchronized`).

```java
// Como está (ChamadoManutencaoService.java:803-808)
private synchronized String gerarProtocoloUnico() {
    LocalDateTime agora = LocalDateTime.now();
    String dataBase = agora.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
    long sequencialDia = chamadoRepository.countChamadosCriadosApos(LocalDate.now().atStartOfDay()) + 1;
    return String.format("MAN-%s-%04d", dataBase, sequencialDia);
}

// Como deve ficar (atômico no MariaDB, sem pinning e multi-instância)
private String gerarProtocoloUnico() {
    String dataBase = LocalDate.now(ZoneId.of("America/Sao_Paulo")).format(DateTimeFormatter.BASIC_ISO_DATE);
    long proximo = protocoloSequenceRepository.nextSequenceForDate(dataBase); // SEQUENCE ou contador atômico
    return String.format("MAN-%s-%04d", dataBase, proximo);
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Evita erros de integridade e falhas em cascata sob requisições concorrentes legítimas ou rajadas.
  - **Escalabilidade:** Funciona perfeitamente tanto com Virtual Threads quanto em escalonamento horizontal (múltiplas instâncias conectadas ao mesmo MariaDB).
  - **Manutenção:** Remove gambiarra de sincronização em memória que esconde condição de corrida.
  - **Performance:** Elimina *Virtual Thread Pinning* na *carrier thread* e troca `COUNT(*)` em tabela crescente por incremento O(1) no banco.

---

#### F-19 — Carregamento integral de entidades em memória no `DashboardManutencaoService` e transações envolvendo I/O de MinIO
- **Eixo:** Performance / Java 21+ & Spring Boot
- **Evidência:** `manutencao/service/DashboardManutencaoService.java:46-66`, `service/ServidorService.java:459-494`, `inventario/service/InventarioService.java:189-232`, `load_pdf/services/ServidorDocumentoService.java:39-62`, `config/MinioConfig.java:28-44`
- **Diagnóstico:**
  1. `DashboardManutencaoService.gerarDashboard` carrega todos os `ChamadoManutencao` do período via `findAll(spec)` para calcular 2 médias em Java.
  2. Uploads no MinIO ocorrem dentro de `@Transactional`, retendo conexões do HikariCP durante tráfego de rede.
  3. `MinioConfig.minioClient()` faz chamada de rede (`bucketExists`/`makeBucket`) no `@Bean` factory em vez de um `ApplicationRunner` resiliente ou inicialização sob demanda.
- **Recomendação Prática:**
  1. Substituir `findAll(spec)` no `DashboardManutencaoService` por uma query agregada no repositório (`AVG(TIMESTAMPDIFF(HOUR, ...))` ou projeção leve com apenas `criadoEm, atribuidoEm, concluidoEm, canceladoEm, estado`).
  2. Separar upload no MinIO da transação JPA usando `TransactionTemplate` (ou upload antes + compensação `storageService.remove` em caso de erro de persistência).
  3. Mover a verificação do bucket do `@Bean` para um `ApplicationRunner` com tratamento de erro e log estruturado.

```java
// Como está (DashboardManutencaoService.java:46-54)
List<ChamadoManutencao> chamadosPeriodo = chamadoRepository.findAll((root, query, cb) ->
        cb.between(root.get("criadoEm"), inicio, fim));

// Como deve ficar (projeção mínima ou agregação direta no MariaDB)
@Query("""
    SELECT new br.gov.rn.natal.cadpgmapi.manutencao.dto.response.MetricasTempoProjection(
        AVG(CASE WHEN c.atribuidoEm IS NOT NULL AND (c.canceladoEm IS NULL OR c.canceladoEm > c.atribuidoEm)
                 THEN TIMESTAMPDIFF(HOUR, c.criadoEm, c.atribuidoEm) END),
        COUNT(CASE WHEN c.atribuidoEm IS NOT NULL AND (c.canceladoEm IS NULL OR c.canceladoEm > c.atribuidoEm) THEN 1 END),
        AVG(CASE WHEN c.concluidoEm IS NOT NULL AND c.estado = 'CONCLUIDO'
                 THEN TIMESTAMPDIFF(HOUR, c.criadoEm, c.concluidoEm) END),
        COUNT(CASE WHEN c.concluidoEm IS NOT NULL AND c.estado = 'CONCLUIDO' THEN 1 END)
    )
    FROM ChamadoManutencao c WHERE c.criadoEm BETWEEN :inicio AND :fim
""")
MetricasTempoProjection calcularMetricasTempo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Reduz risco de *OutOfMemoryError* (DoS) ao solicitar dashboards de períodos longos (ex.: 5 anos).
  - **Escalabilidade:** Libera conexões HikariCP durante uploads de arquivos e mantém o uso de memória do dashboard em O(1) independentemente do número de chamados.
  - **Manutenção:** Desacopla ciclo de vida do Spring Context da disponibilidade momentânea do MinIO (facilitando testes de integração).
  - **Performance:** Reduz tráfego de rede BD->JVM de megabytes para uma única linha agregada (~100 bytes).

---

#### F-20 — Eliminação de duplicações críticas (DRY): Magic Numbers, Streaming de Fotos, Extração de Principal, Audit Helpers, Config YAML e MapStruct
- **Eixo:** Princípio DRY
- **Evidência:**
  - `ServidorService.detectImageFormat` (`689-712`) vs `InventarioService.detectarFormatoImagem` (`298-314`)
  - `ServidorController.exibirFotoPerfil` (`233-258`) vs `InventarioController.obterFoto` (`121-134`)
  - `NotificationController.extrairPrincipal` (`34-45`) vs `ChamadoManutencaoService.getUsuarioAutenticado` (`758-774`) vs `UsuarioService.getLoggedUser` (`334-342`)
  - `InventarioAuditHelper`, `CatalogoAuditHelper`, `SalaAuditHelper` (métodos `appendDiff`/`formatarTexto`/`formatarStatus` triplicados)
  - `application-dev.yml` vs `application-prod.yml` (blocos `datasource`, `mail`, `minio`, `api.security` duplicados)
  - `TipoMovelService`, `DescricaoCaracteristicaService`, `InventarioService`, `SalaService`, `CatalogoManutencaoService`, `ChamadoManutencaoService`, `ServidorDocumentoService` (mapeamento manual em vez de MapStruct)
  - `ServidorService:306-314, 352-360` vs `NormalizedCollectionKeyGenerator:22-30`
- **Recomendação Prática:**
  1. Criar `FileValidationUtil` (ou `MediaValidator` Spring Bean) centralizando validação de *Magic Numbers* (PNG, JPEG, PDF) e um `MediaStreamingService` para servir fotos com `CacheControl.maxAge(...).cachePrivate().mustRevalidate()`.
  2. Criar `SecurityContextUtil` (ou usar `@AuthenticationPrincipal AuthenticatedUserPrincipal` diretamente nos controllers).
  3. Extrair um `AuditDiffFormatter` reutilizável para os 3 helpers de auditoria.
  4. Mover propriedades comuns (`datasource`, `mail`, `minio`, `api.security`, `app.mail`) para `application.yml`, deixando `dev` e `prod` apenas com diferenças reais.
  5. Adotar mappers MapStruct nos módulos `inventario/`, `manutencao/` e `load_pdf/`.
  6. Unificar `ServidorService.beforeCreate` e `beforeUpdate` em um único método `validarUnicidade(dto, existingOrNull)`.

```java
// Como está (duplicado em NotificationController e ChamadoManutencaoService)
private AuthenticatedUserPrincipal extrairPrincipal(Authentication authentication) {
    if (authentication == null || !authentication.isAuthenticated()) { ... }
    if (authentication.getPrincipal() instanceof AuthenticatedUserPrincipal principal) return principal;
    if (authentication.getPrincipal() instanceof Usuario usuario) return AuthenticatedUserPrincipal.from(usuario);
    throw new ForbiddenException("Principal inválido.");
}

// Como deve ficar (Controller usando recurso nativo do Spring Security)
@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public SseEmitter stream(@AuthenticationPrincipal AuthenticatedUserPrincipal principal) {
    return sseService.subscribe(principal.id(), principal.userName());
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Qualquer correção em validação de *Magic Numbers*, `Cache-Control` privado de mídia ou resolução de principal passa a proteger todos os módulos simultaneamente.
  - **Escalabilidade:** Mappers MapStruct geram código estático em tempo de compilação (zero reflection), reduzindo CPU e alocações em mapeamentos de alta frequência.
  - **Manutenção:** Reduz centenas de linhas redundantes e elimina divergências silenciosas entre módulos (como a divergência atual de `cachePublic` vs `maxAge(30d)` nas fotos).
  - **Performance:** Mapeamento compilado (MapStruct) e validação unificada de stream sem leituras redundantes.

---

#### F-21 — Refatoração do `GlobalCacheListener`, Cache HTTP/ETag e Redução de *Over-Engineering* no Cache
- **Eixo:** Cache / Java 21+
- **Evidência:** `config/CacheConfig.java`, `config/GlobalCacheListener.java:20-226`, `config/EtagConfig.java`, `config/SecurityConfig.java:72-73`, `inventario/controller/InventarioController.java:131`, `config/NormalizedCollectionKeyGenerator.java`
- **Diagnóstico:**
  1. `GlobalCacheListener` mistura invalidação de cache e envio de SSE em 226 linhas de `if/else if`, executa `cache.clear()` em **todo** `AUTH_USER_PRINCIPAL` a cada edição de `Usuario`/`Servidor`, e falha ao não emitir `notifyPendentesUpdate()` quando um servidor deixa de ser `Pendente`.
  2. `SecurityConfig` desativa `Cache-Control` globalmente para toda a API por causa do `ShallowEtagHeaderFilter`; este, por sua vez, bufferiza streams binários de fotos na heap; e `InventarioController` marca foto autenticada como `cachePublic()`.
  3. 34 caches incluem buscas paginadas com filtros dinâmicos de baixa reutilização e alta ocupação de RAM.
  4. `NormalizedCollectionKeyGenerator` ignora parâmetros além de `params[0]`.
- **Recomendação Prática:**
  1. Separar `GlobalCacheListener` em dois listeners coesos: `CacheInvalidationListener` (usando Java 21 **Pattern Matching `switch`**) e `ServidorSseNotificationListener`.
  2. Substituir `clearCaches(CacheNames.AUTH_USER_PRINCIPAL)` por evicção pontual (`cache.evict(usuario.getUsername().trim())`).
  3. Remover cache de buscas paginadas dinâmicas com texto livre (ex.: `SERVIDORES` em `findByFilters`, `AUXILIARES_PAGINADAS` em filtros livres), mantendo Caffeine focado nos **catálogos/combos de altíssima leitura e baixa mutação**, dashboards e `AUTH_USER_PRINCIPAL` — reduzindo de 34 para ~14 caches de alto *hit ratio*.
  4. Em `EtagConfig`, excluir rotas de mídia binária (`/photo`, `/foto`) e SSE (`/notifications/stream`); em `SecurityConfig`, **manter `Cache-Control: no-store` padrão** do Spring Security para rotas de API e usar `CacheControl.maxAge(...).cachePrivate().mustRevalidate()` explicitamente apenas onde o cache privado no browser faz sentido.
  5. Adicionar `unless = "#result == null"` nos `@Cacheable` que possam retornar `null` e ajustar `NormalizedCollectionKeyGenerator` para incluir o nome do método e todos os argumentos.

```java
// Como está (GlobalCacheListener.java:55-64)
else if (entity instanceof Usuario) {
    clearCaches(CacheNames.AUTH_USER_PRINCIPAL, CacheNames.SERVIDORES, ...);
}

// Como deve ficar (Java 21 Pattern Matching Switch + evicção cirúrgica)
switch (event.entity()) {
    case Usuario u -> {
        evictKey(CacheNames.AUTH_USER_PRINCIPAL, u.getUsername().trim());
        clearCaches(CacheNames.SERVIDORES_DISPONIVEIS_USUARIO, CacheNames.MANUTENCAO_RESPONSAVEIS);
    }
    case Servidor s -> {
        if (s.getUsuario() != null) {
            evictKey(CacheNames.AUTH_USER_PRINCIPAL, s.getUsuario().getUsername().trim());
        }
        clearCaches(CacheNames.DASHBOARD_RESUMO, CacheNames.SERVIDORES_SELECT, ...);
    }
    case ChamadoManutencao _ -> clearCaches(CacheNames.MANUTENCAO_DASHBOARD);
    // demais domínios...
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Impede que proxies compartilhados armazenem dados autenticados/PII (`no-store` padrão + `cachePrivate()` em fotos).
  - **Escalabilidade:** Evita *thundering herd* no banco de dados ao não derrubar o cache de autenticação de todos os usuários quando apenas um cadastro muda; reduz pressão de heap ao eliminar páginas pesadas em cache.
  - **Manutenção:** Separação de responsabilidades (Cache vs SSE), metade das regiões de cache para gerenciar e código declarativo em Java 21.
  - **Performance:** Elimina bufferização de imagens em heap pelo `ShallowEtagHeaderFilter` e eleva o *hit ratio* efetivo do Caffeine.

---

#### F-22 — Eliminação do copy-paste nos 8 Services Auxiliares e padronização de `@ConfigurationProperties`
- **Eixo:** Princípio DRY / Java 21+ & Spring Boot
- **Evidência:** `AliasService`, `CargoService`, `SetorService`, `SistemaService`, `VinculoService`, `ProcuradorService`, `FeriadoService`, `StatusService`, `MinioConfig`, `SecurityConfig`, `EmailService`
- **Diagnóstico:** Os 8 services auxiliares repetem idênticos overrides de cache e validações de unicidade (`beforeCreate`/`beforeUpdate`) com comentários errados e falta de `.trim()` em `beforeUpdate`. Ao mesmo tempo, `MinioConfig`, `SecurityConfig`, `TokenService` e `EmailService` usam `@Value` em campos espalhados.
- **Recomendação Prática:**
  1. Encapsular a regra de unicidade por campo em um helper/estratégia reutilizável (com `.trim()` consistente em criação e atualização) e remover os overrides desnecessários de cache paginado (alinhado com F-21).
  2. Migrar configurações para `record`s tipados anotados com `@ConfigurationProperties` e `@Validated` (`JwtProperties`, `MinioProperties`, `AppFrontendProperties`, `CertificadoMailProperties`).

```java
// Exemplo de @ConfigurationProperties imutável em Java 21
@Validated
@ConfigurationProperties(prefix = "minio")
public record MinioProperties(
        @NotBlank String url,
        @NotBlank String publicUrl,
        @NotBlank String accessKey,
        @NotBlank String secretKey,
        @NotBlank String bucketName
) {}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** `@Validated` em `@ConfigurationProperties` impede a aplicação de subir com configurações críticas vazias ou malformadas (*fail-fast*).
  - **Escalabilidade:** Facilita injeção imutável e *refresh* controlado de configurações em ambientes containerizados.
  - **Manutenção:** Elimina ~300 linhas duplicadas nos 8 services auxiliares e centraliza metadados de configuração (com autocomplete no IDE).
  - **Performance:** Neutro a positivo (campos `final` imutáveis em vez de reflexão de campo `@Value`).

---

### Nível 3 — Complexa (Alto Esforço / Estrutural)

#### F-23 — Redesenho completo do ciclo de vida JWT: Refresh Token com Rotação, Revogação/Logout Real e Rate Limiting
- **Eixo:** Segurança & JWT
- **Evidência:** `security/TokenService.java`, `auth/controller/AuthController.java:30-60`, `auth/service/AuthService.java`, `security/SecurityFilter.java`, `entity/Usuario.java`
- **Diagnóstico:** A aplicação usa apenas *Access Token* longo (4h nominais / 7h reais em UTC), sem *Refresh Token*, sem revogação server-side no `/logout`, sem proteção contra força bruta em `/login` e `/forgot-password`, e com acoplamento de hash na recuperação de senha.
- **Recomendação Prática:**
  1. Reduzir TTL do **Access Token** para **15–30 minutos** (incluindo `jti`, `iss`, `aud`, `type="access"`, `tokenVersion`).
  2. Implementar **Refresh Token** opaco de longa duração (ex.: 8h/7d) persistido com hash SHA-256 em tabela `refresh_token` (com `revoked`, `expires_at`, `family_id`, `replaced_by`) entregue em **Cookie `HttpOnly; Secure; SameSite=Strict`** (ou fluxo rotativo com detecção de reuso).
  3. No `/logout`, revogar o `refresh_token` e incrementar `tokenVersion` do usuário (ou registrar `jti` numa *denylist* no Caffeine com TTL igual ao restante do access token), invalidando sessões imediatamente — inclusive em reset/troca de senha ou desativação de conta.
  4. Adicionar **Rate Limiting** (ex.: Bucket4j + Caffeine por IP + `userName`) nos endpoints `/api/v1/auth/login` e `/api/v1/auth/forgot-password`.

```java
// Fluxo alvo de validação de revogação no SecurityFilter
Integer tokenVersionClaim = decodedJWT.getClaim("ver").asInt();
if (!Objects.equals(tokenVersionClaim, principal.tokenVersion())) {
    SecurityContextHolder.clearContext();
    authenticationEntryPoint.commence(request, response, new BadCredentialsException("Sessão revogada."));
    return;
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Reduz janela de abuso de token roubado de 7h para ~15min, garante revogação instantânea no logout/troca de senha e neutraliza ataques de *credential stuffing* e força bruta.
  - **Escalabilidade:** Verificar `tokenVersion` via `AuthenticatedUserPrincipal` em cache mantém autenticação rápida sem consultar banco a cada requisição; *rate limiting* protege CPU contra custo de BCrypt em ataques automatizados.
  - **Manutenção:** Separa responsabilidades de autenticação, emissão de sessão e revogação em serviços dedicados e testáveis.
  - **Performance:** Protege a JVM contra esgotamento de CPU causado por múltiplas verificações `BCrypt` em ataques de força bruta.

---

#### F-24 — Desacoplamento de `BaseController` / `BaseGenericService` e remoção do vazamento de Entidades JPA
- **Eixo:** Arquitetura / DRY (Abstração Prematura)
- **Evidência:** `controller/generic/BaseController.java`, `controller/generic/BaseNameController.java`, `service/generic/BaseGenericService.java`, `service/generic/BaseNameGenericService.java`, `service/ServidorService.java` (723 linhas)
- **Diagnóstico:** `BaseController<E, Req, Res, ID>` vaza a entidade JPA `E` para 10 controllers, impede `@PreAuthorize` granular nos métodos herdados sem sobrescrita e amarra serviços complexos (`ServidorService`, `UsuarioService`) a um ciclo rígido de hooks com `repository.flush()` + `entityManager.refresh()` em todo `update`.
- **Recomendação Prática:**
  1. Desvincular entidades ricas de domínio (`ServidorService`, `UsuarioService`) da herança de `BaseGenericService`/`BaseController`, adotando **composição** (ex.: injetar `AuditHelper`, `UniquenessValidator`) e controllers explícitos com `@PreAuthorize` por endpoint.
  2. Se mantiver abstração apenas para tabelas auxiliares puramente CRUD (`Cargo`, `Setor`, `Vinculo`, `Sistema`, `Status`, `Alias`), remover o tipo genérico `E` da assinatura do controller (`CrudService<Req, Res, ID>` interface) e eliminar `entityManager.refresh` incondicional no `BaseGenericService.update`.

```java
// Como está (BaseController.java:19) — Entidade JPA vazando na camada Web
public abstract class BaseController<E, Req, Res, ID> { ... }
public class UsuarioController extends BaseController<Usuario, UsuarioRequestDTO, UsuarioResponseDTO, Integer>

// Como deve ficar (Interface desacoplada de JPA ou Controller explícito por domínio)
public interface CrudUseCase<Req, Res, ID> {
    Res create(Req dto);
    Page<Res> findAll(Pageable pageable);
    Res findById(ID id);
    Res update(ID id, Req dto);
    void delete(ID id);
}
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Permite definir políticas `@PreAuthorize` explícitas em cada operação de `UsuarioController` e `ServidorController` sem risco de herdar rotas abertas acidentalmente (como `/select` ou `DELETE`).
  - **Escalabilidade:** Elimina *hooks* acoplados e *queries* extras de `refresh` em cada atualização de tabela auxiliar.
  - **Manutenção:** Reduz drasticamente o acoplamento vertical, elimina *field shadowing* (`entityManager` em `ServidorService`) e torna o fluxo de código linear e legível.
  - **Performance:** Elimina 1 `SELECT` extra (e potencial carregamento *lazy* em cascata) em toda operação `PUT` que não precisa re-hidratar relacionamentos.

---

#### F-25 — Decomposição dos *God Services* (`ChamadoManutencaoService`, `ServidorService`, `CatalogoManutencaoService`)
- **Eixo:** Arquitetura / Manutenção / DRY
- **Evidência:** `ChamadoManutencaoService.java` (933 linhas), `ServidorService.java` (723 linhas), `CatalogoManutencaoService.java` (662 linhas)
- **Diagnóstico:** Três serviços concentram ~2.318 linhas misturando consultas analíticas/relatórios, regras de fluxo de estado, validações de arquivo, auditoria e mapeamentos manuais.
- **Recomendação Prática:** Aplicar **CQRS leve (Command vs Query Services)** e separação por agregado:
  - `ChamadoManutencaoService` -> `ChamadoQueryService`, `ChamadoWorkflowService` (abertura, atribuição, início, conclusão, cancelamento), `ChamadoProtocoloGenerator`.
  - `ServidorService` -> `ServidorCommandService`, `ServidorQueryService`, `ServidorRelatorioService` (aniversariantes, folha de ponto, vínculos), `ServidorFotoService`.
  - `CatalogoManutencaoService` -> `CategoriaDemandaService`, `SubcategoriaService`, `TipoServicoService` (com um serviço dedicado à cascata de status).

- **Justificativa (4 Pilares):**
  - **Segurança:** Menor superfície de contexto por serviço facilita aplicar checagens de autorização específicas (leitura vs escrita vs workflow operacional).
  - **Escalabilidade:** Consultas pesadas de relatórios ficam isoladas em serviços `@Transactional(readOnly = true)` preparados para futura réplica de leitura (*read replica*).
  - **Manutenção:** Classes menores (<250 linhas), coesas, com poucas dependências no construtor (hoje `ServidorService` injeta 10 dependências e `ChamadoManutencaoService` injeta 9).
  - **Performance:** Facilita otimização direcionada de queries, caching seletivo e redução de carregamentos desnecessários.

---

#### F-26 — Unificação da Arquitetura de Pacotes (*Package by Feature* / Modular Monolith) e Padronização de Rotas
- **Eixo:** Árvore de Diretórios e Organização de Arquivos
- **Evidência:** Estrutura mista em `src/main/java/br/gov/rn/natal/cadpgmapi/`, `AuditLogListener.java` na raiz, `dto/response/email/ResetPasswordRequestDTO.java`, pacote `load_pdf/`, `NotificationController.java` (`/api/notifications`)
- **Diagnóstico:** A coexistência de *Package by Layer* e *Package by Feature*, somada a pacotes em `snake_case`, mistura de plural/singular e arquivos deslocados, gera atrito constante para novos desenvolvedores e vazamento entre domínios.
- **Recomendação Prática:** Consolidar o padrão já adotado nos módulos mais maduros (`manutencao/` e `inventario/`): **Package by Feature** com subpacotes uniformes no **singular** (`controller`, `service`, `repository`, `domain/entity`, `domain/enums`, `dto/request`, `dto/response`, `mapper`, `listener`), acompanhado de um módulo `shared/` (exceções, segurança, configuração, storage).
  - Mover `AuditLogListener` -> `audit/listener/AuditLogListener.java`.
  - Mover `ResetPasswordRequestDTO` -> `auth/dto/request/ResetPasswordRequestDTO.java` e `ForgotPasswordRequestDTO` -> `auth/dto/request/`.
  - Renomear `load_pdf/` -> `documento/` (e extrair `DocumentoStorageService` para `shared/storage/MinioStorageService.java`).
  - Organizar o núcleo legado em módulos de domínio: `servidor/`, `usuario/`, `auxiliar/` (ou `catalogo/`), `procurador/`, `feriado/`.
  - Versionar `NotificationController` para `/api/v1/notifications` (mantendo alias temporário ou alinhando com o frontend Angular).

```text
br.gov.rn.natal.cadpgmapi/
├── shared/          (config, exception, security, storage, audit, event)
├── auth/            (controller, service, dto/request, dto/response)
├── usuario/         (controller, service, repository, domain, dto, mapper)
├── servidor/        (controller, service, repository, domain, dto, mapper)
├── documento/       (controller, service, repository, domain, dto, mapper)
├── auxiliar/        (cargo, setor, vinculo, status, sistema, alias, feriado, procurador)
├── dashboard/       (controller, service, dto)
├── manutencao/      (controller, service, repository, domain, dto, mapper, listener)
├── inventario/      (controller, service, repository, domain, dto, mapper)
└── notification/    (controller, service)
```

- **Justificativa (4 Pilares):**
  - **Segurança:** Fronteiras claras entre módulos (inclusive validáveis via **Spring Modulith** ou **ArchUnit**) impedem acessos transversais indevidos entre repositórios de domínios distintos.
  - **Escalabilidade:** Prepara o monólito modular para extração futura de módulos independentes (ex.: `manutencao` ou `inventario`) se necessário.
  - **Manutenção:** Alta coesão local — tudo referente a uma funcionalidade vive no mesmo diretório, eliminando caça a arquivos em 8 pastas distintas.
  - **Performance:** Neutro em runtime; melhora produtividade e reduz regressões de acoplamento.

---

#### F-27 — Preparação de Cache e SSE para Escalabilidade Horizontal (Redis + Pub/Sub quando > 1 instância)
- **Eixo:** Cache / Escalabilidade Arquitetural
- **Evidência:** `config/CacheConfig.java`, `notifications/SseNotificationService.java:19` (`ConcurrentHashMap<Integer, Set<SseEmitter>>`)
- **Diagnóstico:** Tanto o cache Caffeine quanto o mapa de conexões SSE (`emittersByUser`) residem exclusivamente na memória local de uma única JVM. Embora adequado para **1 instância** hoje, qualquer tentativa de escalar para 2+ réplicas causará *split-brain* de cache (usuário desativado na réplica A continua autenticado na réplica B por até 10 min) e perda de notificações SSE.
- **Recomendação Prática:**
  - **Curto prazo (1 instância):** Manter Caffeine (após aplicar F-08 e F-21) e documentar explicitamente a restrição de instância única (`replicas: 1`).
  - **Médio/Longo prazo (ao habilitar HA / 2+ réplicas):** Abstrair a publicação de eventos de invalidação/SSE sobre **Redis Pub/Sub** (mantendo Caffeine como L1 ou migrando `AUTH_USER_PRINCIPAL` e *denylist* de JWT para Redis como cache distribuído com serialização JSON/Jackson controlada) e mover o `@Scheduled` (`CertificadoSchedulerService`) para execução protegida por **ShedLock** (evitando envio duplicado de e-mails).

- **Justificativa (4 Pilares):**
  - **Segurança:** Garante que desativação de usuário ou revogação de JWT propague imediatamente em todas as réplicas de um cluster.
  - **Escalabilidade:** Desbloqueia alta disponibilidade (HA) e balanceamento de carga horizontal sem inconsistência de estado nem e-mails duplicados.
  - **Manutenção:** Mantém a abstração `@Cacheable` do Spring Cache intacta, trocando apenas a implementação do `CacheManager` via perfil/configuração.
  - **Performance:** Preserva baixa latência sub-milissegundo do Caffeine enquanto 1 instância for suficiente, evitando *over-engineering* prematuro.

---

#### F-28 — Implantação de Suíte de Testes Automatizados (Segurança, Integração com Testcontainers e Arquitetura)
- **Eixo:** Java 21+ & Spring Boot / Segurança
- **Evidência:** `src/test/java/` (apenas 3 arquivos de teste para 248 classes de produção; 0 testes de segurança, 0 testes de cache, 0 testes de controllers/services)
- **Diagnóstico:** A ausência quase total de testes automatizados é a causa raiz pela qual regressões críticas (como erro de SpEL em `DescricaoCaracteristicaService`, ausência de `@PreAuthorize`, `TipoMovelService` sem invalidação e bug `.formatted()` sem `%s`) chegaram à base principal.
- **Recomendação Prática:** Estruturar pirâmide de testes cobrindo prioritariamente:
  1. **Testes de Segurança (`@WebMvcTest` + `spring-security-test`):** Garantir matriz RBAC em todos os 26 controllers (testar `401` anônimo, `403` para perfil insuficiente, `200/201` para perfil autorizado), bloqueio de `isForcePasswordChange`, prevenção de *Origin Injection* e validação de *token confusion*.
  2. **Testes de Cache & Regra de Negócio:** Verificar invalidação de `TipoMovel`, `Alias`, `ChamadoManutencao`, `Usuario` e avaliação das expressões SpEL de todos os `@Cacheable`.
  3. **Testes de Integração com Testcontainers (MariaDB):** Validar migrações Flyway (V01–V23), geração concorrente de protocolos e queries nativas/JPQL.
  4. **Testes de Arquitetura (`ArchUnit`):** Impedir novas violações (ex.: nenhum controller pode importar `.entity.*` ou omitir `@PreAuthorize`).

- **Justificativa (4 Pilares):**
  - **Segurança:** Impede regressões de controle de acesso (`@PreAuthorize`) e autenticação JWT em futuros PRs.
  - **Escalabilidade:** Valida comportamento sob concorrência (como geração de protocolos e invalidação de cache) antes do deploy.
  - **Manutenção:** Cria rede de segurança indispensável para executar as refatorações estruturais de Nível 2 e Nível 3 sem quebrar o frontend Angular.
  - **Performance:** Permite adicionar testes de contagem de queries (ex.: detectar regressões N+1 no Hibernate) no CI.

---

## 4. Roadmap Sugerido de Execução

Para aplicar odas as melhorias de forma incremental **sem quebrar o frontend Angular (`cad-pgm-front`) nem interromper a operação**, recomenda-se executar em **4 Fases sequenciais**:

```mermaid
flowchart TD
    F0["Fase 0 — Hotfixes Emergenciais (1–2 dias)\nF-01, F-02, F-03, F-04, F-05, F-06, F-13, F-14"] --> F1
    F1["Fase 1 — Estabilização JWT, Cache & Confiabilidade (3–5 dias)\nF-07, F-08, F-09, F-10, F-11, F-12, F-15, F-16, F-18, F-19"] --> F2
    F2["Fase 2 — Padronização, DRY & Rede de Testes (1–2 semanas)\nF-17, F-20, F-21, F-22, F-28 (base)"] --> F3
    F3["Fase 3 — Evolução Arquitetural & Refresh Token (2–4 semanas)\nF-23, F-24, F-25, F-26, F-27, F-28 (completo)"]
```

### Fase 0 — Estancamento de Riscos Críticos e Bugs em Produção (Prioridade Máxima · 1 a 2 dias)
*Zero quebra de contrato com o frontend (exceto correção de acesso indevido para perfis sem permissão):*
1. **F-13:** Adicionar `@PreAuthorize` nos 13 controllers descobertos (alinhar previamente com a equipe a matriz exata de roles de cada tela do Angular para não bloquear usuários legítimos) e blindar `UsuarioService.resetPasswordByAdmin` e `updateProfile`.
2. **F-14:** Validar header `Origin` contra `app.frontend.urls` no `PasswordResetService` e retornar 200 silencioso para e-mail inexistente.
3. **F-01, F-02, F-03, F-04, F-05, F-06:** Remover segredo do comentário (+ rotacionar se usado), corrigir `.toLowerCase()` em `DescricaoCaracteristicaService`, desligar `show-sql` em prod, corrigir `${FRONTEND_URLS:...}`, restringir Actuator e adicionar `@Valid` + `max-page-size`.

### Fase 1 — Hardening de JWT, Bugs de Cache e I/O Seguro (3 a 5 dias)
*Mudanças internas seguras, mantendo contratos REST atuais:*
1. **F-10, F-15, F-16:** Corrigir expiração com `Instant.now()`, validar entropia mínima da chave no startup, incluir/exigir claim `type` (`access`) + `aud`, eliminar hash BCrypt do token de reset, bloquear rotas quando `isForcePasswordChange = true` e configurar `AuthenticationEntryPoint`/`AccessDeniedHandler`.
2. **F-07, F-08, F-09, F-11, F-12:** Corrigir eventos/chaves de cache (`TipoMovelService`, `GlobalCacheListener`, `CatalogoManutencaoService`, `ProcuradorService`), fechar `InputStream`s com `try-with-resources`, corrigir ordem de substituição de foto no MinIO, endurecer `Dockerfile` e alinhar `AsyncConfig` às Virtual Threads.
3. **F-18, F-19:** Eliminar *Virtual Thread Pinning* no `gerarProtocoloUnico()` via sequência/contador atômico no MariaDB, otimizar query do `DashboardManutencaoService` e remover I/O de MinIO/SMTP de dentro de transações JPA.

### Fase 2 — DRY, Otimização de Cache, RFC 7807 e Testes de Regressão (1 a 2 semanas)
*Coordenação pontual com o frontend apenas onde houver mudança de formato de erro (`ProblemDetail` / remoção de HTML):*
1. **F-28 (Base):** Criar testes de segurança (`@WebMvcTest` + RBAC) e testes de cache antes de refatorar camadas.
2. **F-20, F-21, F-22:** Extrair utilitários compartilhados (`FileValidationUtil`, `MediaStreamingService`, `AuditDiffFormatter`), migrar mappers manuais para MapStruct, simplificar regiões de cache (evicção cirúrgica de `AUTH_USER_PRINCIPAL`, remover cache de buscas paginadas livres, reativar `Cache-Control` seguro no `SecurityConfig`), unificar YAML e adotar `@ConfigurationProperties`.
3. **F-17:** Migrar `GlobalExceptionHandler` para RFC 7807 (`ProblemDetail`) e remover tags HTML (`<strong>`) das mensagens em sincronia com o interceptor de erros do Angular.

### Fase 3 — Evolução Arquitetural de Longo Prazo (2 a 4 semanas)
*Mudanças estruturais suportadas pela suíte de testes criada na Fase 2:*
1. **F-23:** Implementar fluxo de **Refresh Token** rotativo (`HttpOnly` cookie) + revogação no `/logout` (`tokenVersion`) + *Rate Limiting* (Bucket4j) em sincronia com o `AuthInterceptor` do Angular.
2. **F-24 e F-25:** Desacoplar `ServidorService` e `UsuarioService` de `BaseGenericService`/`BaseController` e fatiar `ChamadoManutencaoService`, `ServidorService` e `CatalogoManutencaoService` em serviços menores e coesos.
3. **F-26:** Consolidar a árvore de pacotes em *Package by Feature* uniforme (mover `AuditLogListener`, `ResetPasswordRequestDTO`, renomear `load_pdf`, padronizar `/api/v1/notifications`) e adicionar testes `ArchUnit` (**F-28 completo**).
4. **F-27:** Quando houver demanda de múltiplas réplicas (HA), introduzir Redis (cache distribuído + Pub/Sub SSE) e ShedLock para agendamentos.
