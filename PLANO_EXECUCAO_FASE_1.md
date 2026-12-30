# Plano de Execução Técnico — Fase 1 (Hardening de JWT, Bugs de Cache e I/O Seguro)

> **Repositório Alvo:** `cad-pgm-api` (`br.gov.rn.natal.cadpgmapi`)  
> **Frontend Validado:** `cad-pgm-front` (Angular 21 · NgRx SignalStore · Angular Material)  
> **Stack Real Inspecionada:** Java 21 · Spring Boot `4.1.0` · Spring Security `7.1.0` · Hibernate 7 (`ddl-auto: validate`) · Jackson 3 (`tools.jackson.databind`) · MariaDB · Flyway (última migração atual: `V23`) · Caffeine Cache · Auth0 `java-jwt 4.6.0` · MinIO `9.0.3` · MapStruct `1.6.3`  
> **Escopo:** Fase 1 da Seção 4 de `RELATORIO_AUDITORIA_BACKEND.md` — **10 Itens (`F-07`, `F-08`, `F-09`, `F-10`, `F-11`, `F-12`, `F-15`, `F-16`, `F-18`, `F-19`)**  
> **Modo de Geração:** Read-Only absoluto no código existente (nenhum arquivo de código ou configuração foi alterado).

---

## 1. Visão Geral e Ordem de Execução Incremental

### 1.1. Descobertas Críticas na Inspeção Real do Código (Estado Atual Pré-Fase 1)

A inspeção direta nos arquivos atuais de `cad-pgm-api` e `cad-pgm-front` revelou três descobertas decisivas que moldaram este plano para garantir **zero regressão e zero quebra de compilação**:

1. **Bug Crítico Introduzido na Fase 0 em `PasswordResetService.java:73` (Corrigido no Lote 1 / F-15):**
   - A condição atual está **invertida**: `if (!userOpt.isEmpty()) { ... return; } Usuario user = userOpt.get();`.
   - Com isso, quando o e-mail **existe**, o método aborta e nunca envia o link; quando **não existe**, chama `userOpt.get()` e lança `NoSuchElementException` (HTTP 500). A correção para `if (userOpt.isEmpty())` está integrada à refatoração completa de `PasswordResetService` no item **F-15**.
2. **Acoplamento Real no `cad-pgm-front` para Token de Redefinição (`auth.store.ts:205` e `auth.service.ts:77`):**
   - O Angular faz `GET /api/v1/auth/validate-reset-token?token=...` (`auth.service.ts:77`) **e** decodifica o token no client-side via `jwtDecode<IDecodedTokenUsername>(token).username` (`auth.store.ts:205`) antes de enviar `POST /api/v1/auth/reset-password`.
   - **Estratégia Anti-Breaking Change (F-15):** Em vez de retornar uma string opaca pura (que quebraria `jwtDecode(token)` com `InvalidTokenError` no Angular!), o token de recuperação permanece um **JWT curto e dedicado** contendo `jti` (256 bits aleatórios via `SecureRandom`), `type = "reset_password"`, `aud = "cad-pgm-front"`, `sub = email` e `username = userName` — **eliminando 100% o vazamento do hash BCrypt (`withClaim("hash", ...)`)** — assinado com **subchave HMAC derivada separada** (*domain separation*) e validado contra o banco na tabela `password_reset_token` (que armazena apenas `SHA-256(jti)` com consumo atômico `one-time-use`). No `AuthController`, mantemos `GET /api/v1/auth/validate-reset-token?token=...` (compatibilidade imediata) **e** adicionamos `POST /api/v1/auth/validate-reset-token` (migração futura limpa do Angular).
3. **Sub-itens já parcialmente/totalmente aplicados em commits anteriores (Verificados no código real):**
   - `F-07`: `TipoMovelService.atualizar` já usa `@Auditable(action = AuditAction.UPDATE)`; `CatalogoManutencaoService.listarCategoriasAtivas()` e `listarSubcategoriasAtivas()` já chamam `findByAtivoTrueOrderByOrdemExibicaoAscNomeAsc()`; `UsuarioService` já declara `private static final SecureRandom random = new SecureRandom()` na linha 51 (restando polimento). `ChamadoManutencaoService:267-271` já contém `%s`, mas mantém quebra de linha/typo na linha 304. **`ServidorService.cpfFormat` (linhas 717–724) continua vulnerável a `StringIndexOutOfBoundsException`**.
   - `F-08`: `CatalogoManutencaoService.listarTiposServicosPaginada` (linha 87) já contém `#pageable.sort.toString()`. Permanecem **pendentes**: `TipoMovelService` (causador do bug de "vai-e-volta" no toggle), `GlobalCacheListener` (`ChamadoManutencao` ausente e `Alias` duplicado/incompleto) e `ProcuradorService` (`ZoneId.of("America/Sao_Paulo")`).
   - `F-09`: `DocumentoStorageService.java:41-46` abriu `try (InputStream inputStream = file.getInputStream())`, mas passou `file.getInputStream()` novamente na linha 46 (vazando o segundo stream!).
   - `F-12`: `AuditLogRequestDTO` é referenciado como parâmetro de tipo em `AuditLogMapper extends BaseMapper<AuditLog, AuditLogRequestDTO, AuditLogResponseDTO>` — para remover `AuditLogRequestDTO` sem quebrar a compilação, `AuditLogMapper` será desacoplado de `BaseMapper` (expondo apenas `AuditLogResponseDTO toDto(AuditLog entity)`). Além disso, `UsuarioService.java` (linhas 8, 10, 13, 21) contém imports não utilizados das outras 4 classes mortas que devem ser limpos no mesmo commit.
   - `F-16` / Spring Boot `4.1.0`: O `ObjectMapper` auto-configurado é **Jackson 3 (`tools.jackson.databind.ObjectMapper`)** (verificado em `JacksonConfig.java` e no repositório Maven local), nunca `com.fasterxml.jackson.databind.ObjectMapper`.

---

### 1.2. Ordem Recomendada de Execução Incremental (Commits Atômicos)

A ordem abaixo foi planejada para manter `.\mvnw.cmd clean compile test` **100% verde ao final de cada commit** e sem risco de quebra em produção:

| Etapa / Commit | Itens | Objetivo Técnico | Risco |
| :--- | :--- | :--- | :---: |
| **Etapa 1** | **F-07 + F-08** | Corrigir `cpfFormat`, polir mensagens/constantes (`ChamadoManutencaoService`, `UsuarioService`), publicar `EntityChangeEvent` e normalizar chave SpEL em `TipoMovelService`, corrigir `GlobalCacheListener` (`ChamadoManutencao` + `Alias`) e fixar `ZoneId` em `ProcuradorService`. | Baixo |
| **Etapa 2** | **F-09** | Fechar todos os `InputStream`s em `DocumentoStorageService`, `DocumentoOrquestradorService`, `InventarioService` e `ServidorService` (`readNBytes(4)`), e inverter a ordem destrutiva de substituição de foto em `InventarioService.uploadFoto`. | Baixo |
| **Etapa 3** | **F-12** | Remover `javers-core` do `pom.xml`, desacoplar `AuditLogMapper`, remover as 5 classes mortas + imports órfãos em `UsuarioService`, migrar `AsyncConfig` para Virtual Threads (`SimpleAsyncTaskExecutor`), padronizar `org.springframework.transaction.annotation.Transactional` em `AuthService`, `.toList()` em `ServidorDocumentoService` e `org.jspecify.annotations.NonNull` nos 8 arquivos com `org.jetbrains.annotations.NotNull`. | Baixo |
| **Etapa 4** | **F-11** | Ativar `server.shutdown: graceful`, `timeout-per-shutdown-phase: 30s` e `probes.enabled: true` em `application.yml`, e endurecer `Dockerfile` (usuário não-root `appuser`, `exec java -XX:MaxRAMPercentage=75.0`, `HEALTHCHECK`). | Baixo |
| **Etapa 5** | **F-10 + F-15** | Criar `JwtProperties` + `@ConfigurationPropertiesScan`, migração `V24__create_table_password_reset_token.sql`, `PasswordResetToken` + Repository, `ValidateResetTokenRequestDTO`, refatorar `TokenService` (`Instant.now()`, `JWTVerifier` imutável, `iss`/`aud`/`type="access"`, subchave de reset sem hash BCrypt), refatorar `PasswordResetService` (corrigindo `if (userOpt.isEmpty())` e mantendo SMTP fora de transação), `AuthController` (mantendo `GET` + adicionando `POST`) e revogação de tokens pendentes em `AuthService`/`UsuarioService`. *(Requer `JWT_SECRET >= 32 bytes` no `.env`!)* | Médio |
| **Etapa 6** | **F-16** | Adicionar `forcePasswordChange` em `AuthenticatedUserPrincipal`, criar `CustomAuthenticationEntryPoint` e `CustomAccessDeniedHandler` (Jackson 3 + `StandardError`), refatorar `SecurityFilter` (tratar `UnauthorizedException` sem 500 + bloqueio server-side de `forcePasswordChange`) e registrá-los em `SecurityConfig`. | Médio |
| **Etapa 7** | **F-18** | Criar migração `V25__create_table_chamado_protocolo_sequencia.sql`, criar `ChamadoProtocoloGenerator` (`JdbcTemplate` + `REQUIRES_NEW` + `LAST_INSERT_ID`), remover `synchronized` de `ChamadoManutencaoService.gerarProtocoloUnico()` e limpar método obsoleto `countChamadosCriadosApos` do repositório. | Baixo/Médio |
| **Etapa 8** | **F-19** | Criar `MetricasTempoProjection` e query nativa agregada em `ChamadoManutencaoRepository` para `DashboardManutencaoService`; extrair I/O de MinIO para fora de `@Transactional` com `TransactionTemplate` + compensação em `ServidorService`, `InventarioService` e `ServidorDocumentoService`; mover `bucketExists`/`makeBucket` de `MinioConfig` para `MinioBucketInitializer` (`ApplicationRunner`). | Médio |

---

### 1.3. Matriz de Compatibilidade com o `cad-pgm-front` (Zero Breaking Changes)

| Item | Contrato / Fluxo no `cad-pgm-front` | Verificação Realizada no Código Angular | Garantia Anti-Breaking Change na Fase 1 |
| :--- | :--- | :--- | :--- |
| **F-10** | `isTokenExpired()` (`token.utils.ts:23-33`) e `authInterceptor` (`auth.interceptor.ts:27`) | Lê claim padrão `exp` (Unix epoch UTC em segundos). | `Instant.now().plus(ttl)` gera `exp` UTC exato (4h reais, eliminando o desvio de +3h em containers UTC). |
| **F-15 (Access Token)** | `IDecodedToken` (`auth.model.ts:27-34`) em `AuthStore` (`auth.store.ts:40-46, 111`) | Lê `sub`, `email`, `servidorId`, `roles`, `isForcePasswordChange`, `exp`. | Todas essas claims são preservadas com os mesmos nomes e tipos; `aud`, `jti`, `nbf` e `type: "access"` são apenas aditivos. |
| **F-15 (Reset Token)** | `authService.validateResetToken` (`auth.service.ts:75-79`) e `authStore.resetPassword` (`auth.store.ts:205`) | Chama `GET /api/v1/auth/validate-reset-token?token=...` e executa `jwtDecode<IDecodedTokenUsername>(token).username`. | Mantém formato JWT com claim `username` (sem o hash BCrypt!) e mantém `GET /validate-reset-token?token=...` ativo em paralelo ao novo `POST /validate-reset-token`. |
| **F-16 (Force Change)** | `ForcePasswordChangeComponent` (`force-password-change.component.ts`) e `AuthStore.forcePasswordChange` (`auth.store.ts:145-180`) | Montado sob `AuthLayoutPage` (não monta `MainLayoutComponent` nem abre SSE `/api/notifications/stream`). Chama **apenas** `POST /api/v1/auth/force-password-change` e `POST /api/v1/auth/logout`, limpando a sessão e redirecionando para `/auth/login`. | `SecurityFilter` libera explicitamente `POST /api/v1/auth/force-password-change`, `POST /api/v1/auth/logout` e rotas públicas, bloqueando todas as demais com `403 Forbidden` (JSON `StandardError`). |
| **F-16 (401 / 403 JSON)** | `authInterceptor` (`auth.interceptor.ts:51-83`) e `ErrorHandlerService` (`error-handler.service.ts:29-52`) | `401` (exceto `/auth/login`) aciona `forceLogout()`; `403` exibe toast de acesso negado; `ErrorHandlerService` lê `errorBody.message` e `errorBody.errors`. | `CustomAuthenticationEntryPoint` e `CustomAccessDeniedHandler` retornam `StandardError` JSON (`timestamp`, `status`, `error`, `message`, `path`), idêntico ao `GlobalExceptionHandler`. |
| **F-08 (Cache Tipos)** | `TipoMovelListPage` (`tipo-movel-list.page.ts:135-139`) e `InventarioStore.alterarStatusTipoMovel` (`inventario.store.ts:460-481`) | Faz `PATCH /status` e em seguida `GET /tipos-movel` + `GET /ativos`. | Publicar `EntityChangeEvent` em `TipoMovelService` corrige definitivamente o bug visual de "vai-e-volta" no slide-toggle sem alterar contrato REST. |
| **F-18 (Protocolo)** | Abertura de chamado (`POST /api/v1/manutencao/chamados`) | Exibe string `protocolo` no formato `MAN-yyyyMMdd-0001`. | Máscara `MAN-yyyyMMdd-0001` mantida 100% idêntica; apenas o gerador interno deixa de usar `synchronized` + `COUNT(*)`. |
| **F-19 (Dashboard)** | `ManutencaoDashboardPage` (`manutencao-dashboard.page.ts:76-88`) e `manutencao-dashboard.model.ts` | Consome `tempoMedioRespostaHoras`, `qtdChamadosTempoResposta`, `tempoMedioResolucaoHoras`, `qtdChamadosTempoResolucao`. | `DashboardManutencaoResponseDTO` mantém exatamente os mesmos campos, tipos (`Double` / `long`, retornando `null` quando `qtd == 0`) e cálculo em horas inteiras (`TIMESTAMPDIFF(HOUR, ...)` == `Duration.toHours()`). |
| **F-19 (Uploads)** | Upload/download/remoção de fotos (`Servidor`, `Inventario`) e PDFs (`ServidorDocumento`) | Mesmos endpoints, códigos HTTP (`200`, `201`, `204`) e `Content-Type` de imagem (`PNG`/`JPEG`). | `TransactionTemplate` é puramente interno ao backend; nomes de arquivo mantêm extensão `.png`/`.jpg` esperada pelos controllers. |

---

## 2. Inventário Completo de Artefatos Afetados

### 2.1. Arquivos Novos (`[NOVO]` — 11 arquivos)

| # | Caminho Completo (a partir da raiz de `cad-pgm-api`) | Pacote / Diretório | Tipo | Item(ns) |
| :-: | :--- | :--- | :--- | :---: |
| 1 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/JwtProperties.java` | `br.gov.rn.natal.cadpgmapi.security` | Config / Record (`@ConfigurationProperties`) | F-15, F-10 |
| 2 | `src/main/resources/db/migration/V24__create_table_password_reset_token.sql` | `db/migration` | Flyway Migration | F-15 |
| 3 | `src/main/java/br/gov/rn/natal/cadpgmapi/entity/PasswordResetToken.java` | `br.gov.rn.natal.cadpgmapi.entity` | Entity (JPA) | F-15 |
| 4 | `src/main/java/br/gov/rn/natal/cadpgmapi/repository/PasswordResetTokenRepository.java` | `br.gov.rn.natal.cadpgmapi.repository` | Repository (JPA) | F-15 |
| 5 | `src/main/java/br/gov/rn/natal/cadpgmapi/auth/dto/request/ValidateResetTokenRequestDTO.java` | `br.gov.rn.natal.cadpgmapi.auth.dto.request` | DTO / Record | F-15 |
| 6 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/CustomAuthenticationEntryPoint.java` | `br.gov.rn.natal.cadpgmapi.security` | Security (`AuthenticationEntryPoint`) | F-16 |
| 7 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/CustomAccessDeniedHandler.java` | `br.gov.rn.natal.cadpgmapi.security` | Security (`AccessDeniedHandler`) | F-16 |
| 8 | `src/main/resources/db/migration/V25__create_table_chamado_protocolo_sequencia.sql` | `db/migration` | Flyway Migration | F-18 |
| 9 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoProtocoloGenerator.java` | `br.gov.rn.natal.cadpgmapi.manutencao.service` | Service / Helper | F-18 |
| 10 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/dto/response/MetricasTempoProjection.java` | `br.gov.rn.natal.cadpgmapi.manutencao.dto.response` | Projection (Interface) | F-19 |
| 11 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/MinioBucketInitializer.java` | `br.gov.rn.natal.cadpgmapi.config` | Config (`ApplicationRunner`) | F-19 |

### 2.2. Arquivos Existentes a Refatorar (`[REFATORADO]` — 32 arquivos)

| # | Caminho Completo | Pacote / Diretório | Tipo | Item(ns) |
| :-: | :--- | :--- | :--- | :---: |
| 1 | `src/main/java/br/gov/rn/natal/cadpgmapi/CadPgmApiApplication.java` | `br.gov.rn.natal.cadpgmapi` | Bootstrap / Config | F-15 |
| 2 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/TokenService.java` | `br.gov.rn.natal.cadpgmapi.security` | Security / Service | F-10, F-15 |
| 3 | `src/main/java/br/gov/rn/natal/cadpgmapi/service/email/PasswordResetService.java` | `br.gov.rn.natal.cadpgmapi.service.email` | Service | F-15, F-19 |
| 4 | `src/main/java/br/gov/rn/natal/cadpgmapi/auth/controller/AuthController.java` | `br.gov.rn.natal.cadpgmapi.auth.controller` | Controller | F-15 |
| 5 | `src/main/java/br/gov/rn/natal/cadpgmapi/auth/service/AuthService.java` | `br.gov.rn.natal.cadpgmapi.auth.service` | Service | F-12, F-15 |
| 6 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/AuthenticatedUserPrincipal.java` | `br.gov.rn.natal.cadpgmapi.security` | Security / Record | F-12, F-16 |
| 7 | `src/main/java/br/gov/rn/natal/cadpgmapi/security/SecurityFilter.java` | `br.gov.rn.natal.cadpgmapi.security` | Security Filter | F-16 |
| 8 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/SecurityConfig.java` | `br.gov.rn.natal.cadpgmapi.config` | Config / Security | F-15, F-16 |
| 9 | `src/main/java/br/gov/rn/natal/cadpgmapi/service/UsuarioService.java` | `br.gov.rn.natal.cadpgmapi.service` | Service | F-07, F-12, F-15 |
| 10 | `src/main/java/br/gov/rn/natal/cadpgmapi/service/ServidorService.java` | `br.gov.rn.natal.cadpgmapi.service` | Service | F-07, F-09, F-19 |
| 11 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoManutencaoService.java` | `br.gov.rn.natal.cadpgmapi.manutencao.service` | Service | F-07, F-18 |
| 12 | `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/TipoMovelService.java` | `br.gov.rn.natal.cadpgmapi.inventario.service` | Service | F-07*, F-08 |
| 13 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/GlobalCacheListener.java` | `br.gov.rn.natal.cadpgmapi.config` | Config / Listener | F-08 |
| 14 | `src/main/java/br/gov/rn/natal/cadpgmapi/service/ProcuradorService.java` | `br.gov.rn.natal.cadpgmapi.service` | Service | F-08 |
| 15 | `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/DocumentoStorageService.java` | `br.gov.rn.natal.cadpgmapi.load_pdf.services` | Service | F-09 |
| 16 | `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/DocumentoOrquestradorService.java` | `br.gov.rn.natal.cadpgmapi.load_pdf.services` | Service | F-09 |
| 17 | `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/InventarioService.java` | `br.gov.rn.natal.cadpgmapi.inventario.service` | Service | F-09, F-19 |
| 18 | `Dockerfile` | Raiz | Dockerfile | F-11 |
| 19 | `src/main/resources/application.yml` | `resources` | YAML | F-11 |
| 20 | `pom.xml` | Raiz | POM | F-12 |
| 21 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/AsyncConfig.java` | `br.gov.rn.natal.cadpgmapi.config` | Config | F-12 |
| 22 | `src/main/java/br/gov/rn/natal/cadpgmapi/audit/mappers/AuditLogMapper.java` | `br.gov.rn.natal.cadpgmapi.audit.mappers` | Mapper | F-12 |
| 23 | `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/ServidorDocumentoService.java` | `br.gov.rn.natal.cadpgmapi.load_pdf.services` | Service | F-12, F-19 |
| 24 | `src/main/java/br/gov/rn/natal/cadpgmapi/auth/service/AuthenticationService.java` | `br.gov.rn.natal.cadpgmapi.auth.service` | Service | F-12 |
| 25 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/EtagConfig.java` | `br.gov.rn.natal.cadpgmapi.config` | Config | F-12 |
| 26 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/NormalizedCollectionKeyGenerator.java` | `br.gov.rn.natal.cadpgmapi.config` | Config | F-12 |
| 27 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/SubcategoriaRepository.java` | `br.gov.rn.natal.cadpgmapi.manutencao.repository` | Repository | F-12 |
| 28 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/TipoServicoRepository.java` | `br.gov.rn.natal.cadpgmapi.manutencao.repository` | Repository | F-12 |
| 29 | `src/main/java/br/gov/rn/natal/cadpgmapi/repository/UsuarioRepository.java` | `br.gov.rn.natal.cadpgmapi.repository` | Repository | F-12 |
| 30 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/ChamadoManutencaoRepository.java` | `br.gov.rn.natal.cadpgmapi.manutencao.repository` | Repository | F-12, F-18, F-19 |
| 31 | `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/DashboardManutencaoService.java` | `br.gov.rn.natal.cadpgmapi.manutencao.service` | Service | F-19 |
| 32 | `src/main/java/br/gov/rn/natal/cadpgmapi/config/MinioConfig.java` | `br.gov.rn.natal.cadpgmapi.config` | Config | F-19 |

*(Nota: `CatalogoManutencaoService.java`, `CategoriaRepository.java` e `TipoMovelService.atualizar` já contêm as correções de F-07/F-08 listadas no relatório e foram verificados na íntegra sem necessidade de alteração adicional para esses pontos.)*

### 2.3. Arquivos Mortos a Remover (`[REMOVIDO]` — 5 arquivos, Item F-12)

| # | Caminho Completo | Pacote | Tipo | Dependências Verificadas |
| :-: | :--- | :--- | :--- | :--- |
| 1 | `src/main/java/br/gov/rn/natal/cadpgmapi/auth/mappers/RegisterUserMapper.java` | `br.gov.rn.natal.cadpgmapi.auth.mappers` | Mapper | Apenas import não usado em `UsuarioService.java:8` |
| 2 | `src/main/java/br/gov/rn/natal/cadpgmapi/dto/request/UsuarioRegisterRequestDTO.java` | `br.gov.rn.natal.cadpgmapi.dto.request` | DTO / Record | Apenas `RegisterUserMapper` e import não usado em `UsuarioService.java:10` |
| 3 | `src/main/java/br/gov/rn/natal/cadpgmapi/dto/response/UsuarioRegisterResponseDTO.java` | `br.gov.rn.natal.cadpgmapi.dto.response` | DTO / Record | Apenas `RegisterUserMapper` e import não usado em `UsuarioService.java:13` |
| 4 | `src/main/java/br/gov/rn/natal/cadpgmapi/mapper/UsuarioUpdateMapper.java` | `br.gov.rn.natal.cadpgmapi.mapper` | Mapper | Apenas import não usado em `UsuarioService.java:21` |
| 5 | `src/main/java/br/gov/rn/natal/cadpgmapi/audit/dtos/AuditLogRequestDTO.java` | `br.gov.rn.natal.cadpgmapi.audit.dtos` | DTO / Record | Referenciado somente em `AuditLogMapper.java:3,12` (refatorar `AuditLogMapper` antes de excluir) |

---

## 3. Detalhamento Técnico e Códigos por Lote

---

## LOTE 1 — Hardening de JWT, Filtro de Segurança e Expiração (`F-10`, `F-15`, `F-16`)

### Item F-10 + F-15 — `JwtProperties`, `TokenService`, Tabela `password_reset_token`, `PasswordResetService` e `AuthController`

> [!WARNING]
> **Pré-requisito Operacional antes de subir a aplicação após F-15:**
> Como `JwtProperties` valida *fail-fast* no boot que `JWT_SECRET` possua **no mínimo 32 bytes (256 bits)** em UTF-8, garanta que a variável `JWT_SECRET` no `.env` (dev e prod) tenha ao menos 32 caracteres aleatórios de alta entropia. Exemplo de geração:
> ```bash
> openssl rand -base64 48
> ```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/JwtProperties.java`
- **Item:** `F-10`, `F-15`
- **Objetivo:** Record imutável `@ConfigurationProperties` para `api.security.token.*` com validação *fail-fast* de entropia mínima (`>= 32 bytes`), TTLs configuráveis (`4h` acesso, `30m` reset por padrão) e `issuer`/`audience` tipados, mantendo 100% compatibilidade com os arquivos `application-dev.yml` e `application-prod.yml` atuais.

```java
package br.gov.rn.natal.cadpgmapi.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * [FASE 1 - F-15 / F-10] Propriedades imutáveis de configuração JWT com validação fail-fast no startup.
 * Rejeita segredos com menos de 32 bytes (256 bits) em UTF-8, eliminando o mascaramento via SHA-256.
 */
@Validated
@ConfigurationProperties(prefix = "api.security.token")
public record JwtProperties(
        @NotBlank(message = "A propriedade 'api.security.token.secret' (JWT_SECRET) é obrigatória.")
        String secret,

        String issuer,
        String audience,
        Duration accessTokenTtl,
        Duration passwordResetTtl
) {
    public static final int MIN_SECRET_BYTES = 32; // Mínimo RFC 7518 para HS256 (256 bits)
    public static final String DEFAULT_ISSUER = "API Cad PGM";
    public static final String DEFAULT_AUDIENCE = "cad-pgm-front";
    public static final Duration DEFAULT_ACCESS_TOKEN_TTL = Duration.ofHours(4);
    public static final Duration DEFAULT_PASSWORD_RESET_TTL = Duration.ofMinutes(30);

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "A propriedade 'api.security.token.secret' (JWT_SECRET) não pode ser vazia.");
        }

        int secretBytesLength = secret.getBytes(StandardCharsets.UTF_8).length;
        if (secretBytesLength < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET deve possuir no mínimo " + MIN_SECRET_BYTES +
                    " bytes (256 bits) para assinatura HMAC-SHA256 segura. Tamanho atual: " +
                    secretBytesLength + " bytes. Gere uma chave forte (ex.: openssl rand -base64 48)."
            );
        }

        issuer = (issuer == null || issuer.isBlank()) ? DEFAULT_ISSUER : issuer.trim();
        audience = (audience == null || audience.isBlank()) ? DEFAULT_AUDIENCE : audience.trim();
        accessTokenTtl = (accessTokenTtl == null) ? DEFAULT_ACCESS_TOKEN_TTL : accessTokenTtl;
        passwordResetTtl = (passwordResetTtl == null) ? DEFAULT_PASSWORD_RESET_TTL : passwordResetTtl;

        if (accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalStateException("'api.security.token.access-token-ttl' deve ser maior que zero.");
        }
        if (passwordResetTtl.isZero() || passwordResetTtl.isNegative()) {
            throw new IllegalStateException("'api.security.token.password-reset-ttl' deve ser maior que zero.");
        }
    }

    public byte[] secretBytes() {
        return secret.getBytes(StandardCharsets.UTF_8);
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/CadPgmApiApplication.java`
- **Item:** `F-15`
- **Linhas originais:** `1 a 19`
- **Motivo:** Habilitar `@ConfigurationPropertiesScan` para registrar `JwtProperties` (e futuras `@ConfigurationProperties` da Fase 2).

##### ANTES (Código Atual — Linhas 1 a 19)
```java
package br.gov.rn.natal.cadpgmapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@SpringBootApplication
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
@EnableScheduling
public class CadPgmApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(CadPgmApiApplication.class, args);
    }

}
```

##### DEPOIS (Código Refatorado)
```java
package br.gov.rn.natal.cadpgmapi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
// [FASE 1 - F-15] REFATORAÇÃO: Início - Import para varredura automática de @ConfigurationProperties (JwtProperties)
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
// [FASE 1 - F-15] REFATORAÇÃO: Fim
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.scheduling.annotation.EnableScheduling;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@SpringBootApplication
// [FASE 1 - F-15] REFATORAÇÃO: Início - Registra JwtProperties e futuras records de configuração
@ConfigurationPropertiesScan
// [FASE 1 - F-15] REFATORAÇÃO: Fim
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
@EnableScheduling
public class CadPgmApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(CadPgmApiApplication.class, args);
    }

}
```

---

#### [NOVO] `src/main/resources/db/migration/V24__create_table_password_reset_token.sql`
- **Item:** `F-15`
- **Objetivo:** Persistir apenas o hash `SHA-256` (64 caracteres hexadecimais) do `jti` do token de recuperação de senha, permitindo invalidação *one-time-use* atômica no banco de dados sem jamais expor o hash BCrypt no payload do JWT. (Nota: a antiga tabela foi removida na `V02__drop_table_password_reset_token.sql`; esta migração recria a estrutura endurecida sob `V24`, seguindo a última existente `V23`.)

```sql
-- [FASE 1 - F-15] Tabela endurecida para rastreamento one-time-use de tokens de recuperação de senha.
-- Armazena exclusivamente o hash SHA-256 (64 hex chars) do jti do token (nunca o token em claro nem o hash BCrypt).
CREATE TABLE `password_reset_token` (
    `id` INT(11) NOT NULL AUTO_INCREMENT,
    `token_hash` VARCHAR(64) NOT NULL,
    `usuario_id` INT(11) NOT NULL,
    `expires_at` TIMESTAMP NOT NULL,
    `used_at` TIMESTAMP NULL DEFAULT NULL,
    `created_at` TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP(),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_password_reset_token_hash` (`token_hash`),
    INDEX `idx_password_reset_usuario_active` (`usuario_id`, `used_at`, `expires_at`),
    CONSTRAINT `fk_password_reset_token_usuario`
        FOREIGN KEY (`usuario_id`) REFERENCES `usuario` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/entity/PasswordResetToken.java`
- **Item:** `F-15`
- **Objetivo:** Entidade JPA compatível com `hibernate.ddl-auto: validate` e MariaDB.

```java
package br.gov.rn.natal.cadpgmapi.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * [FASE 1 - F-15] Entidade de controle one-time-use para recuperação de senha.
 * Guarda apenas o hash SHA-256 do jti gerado para o link de redefinição.
 */
@Entity
@Table(name = "password_reset_token")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class PasswordResetToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    public boolean isUsable(Instant referenceTime) {
        return this.usedAt == null && this.expiresAt != null && this.expiresAt.isAfter(referenceTime);
    }
}
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/repository/PasswordResetTokenRepository.java`
- **Item:** `F-15`
- **Objetivo:** Repositório com consumo atômico (`UPDATE ... WHERE token_hash = :hash AND used_at IS NULL AND expires_at > :now`) para evitar *race condition* (uso duplo concorrente do mesmo link) e revogação em massa ao trocar senha.

```java
package br.gov.rn.natal.cadpgmapi.repository;

import br.gov.rn.natal.cadpgmapi.entity.PasswordResetToken;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Integer> {

    @EntityGraph(attributePaths = {"usuario", "usuario.servidor", "usuario.permissions"})
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    /**
     * Consumo atômico one-time-use: retorna 1 somente para a primeira requisição concorrente
     * que consumir um token válido e ainda não expirado.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE PasswordResetToken t
           SET t.usedAt = :now
         WHERE t.tokenHash = :tokenHash
           AND t.usedAt IS NULL
           AND t.expiresAt > :now
    """)
    int markAsUsedIfValid(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    /**
     * Revoga imediatamente quaisquer links pendentes de recuperação do usuário
     * (chamado ao solicitar novo link, redefinir senha, troca obrigatória ou reset por admin).
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE PasswordResetToken t
           SET t.usedAt = :now
         WHERE t.usuario.id = :usuarioId
           AND t.usedAt IS NULL
    """)
    int revokeAllActiveByUsuarioId(@Param("usuarioId") Integer usuarioId, @Param("now") Instant now);
}
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/auth/dto/request/ValidateResetTokenRequestDTO.java`
- **Item:** `F-15`
- **Objetivo:** DTO para o novo endpoint `POST /api/v1/auth/validate-reset-token` (recebendo o token no corpo JSON em vez da query string), permitindo migração sem quebra do `cad-pgm-front`.

```java
package br.gov.rn.natal.cadpgmapi.auth.dto.request;

import jakarta.validation.constraints.NotBlank;

/**
 * [FASE 1 - F-15] Payload seguro para validação do token de redefinição de senha via POST.
 */
public record ValidateResetTokenRequestDTO(
        @NotBlank(message = "O token é obrigatório")
        String token
) {}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/TokenService.java`
- **Itens:** `F-10` + `F-15`
- **Classe:** `TokenService` (Linhas originais: `1 a 147` — classe completa refatorada devido à substituição da inicialização `@Value`/DCL por injeção via construtor imutável + pré-construção dos `JWTVerifier` + `Instant.now()` + remoção da claim `"hash"`).
- **Principais mudanças:**
  1. Remove `@Value("${api.security.token.secret}")`, `volatile cachedAlgorithm`, `synchronized` double-checked locking e mascaramento `SHA-256`.
  2. Injeta `JwtProperties` no construtor e pré-constrói `accessAlgorithm`, `resetAlgorithm` (subchave derivada via `HMAC-SHA256` para *domain separation*), `accessVerifier` (`iss`, `aud`, `type = "access"`) e `resetVerifier` (`iss`, `aud`, `type = "reset_password"`, presença de `jti`) — todos `private final` e 100% *thread-safe*.
  3. **F-10:** Substitui `new Date()` e `LocalDateTime.now().plusHours(4).toInstant(ZoneOffset.of("-03:00"))` exclusivamente por `Instant.now()` + `Duration` (`withIssuedAt(now)`, `withNotBefore(now)`, `withExpiresAt(now.plus(...))`).
  4. **F-15:** Remove `.withClaim("hash", usuario.getPassword())` de `generatePasswordRecoveryToken`. Recebe `jti` (256 bits aleatórios) e `expiresAt` gerenciados pelo `PasswordResetService`, mantendo `.withClaim("username", usuario.getUsername())` para total compatibilidade com `auth.store.ts:205` no Angular.

##### ANTES (Código Atual — Trechos Críticos em `TokenService.java:31-146`)
```java
    @Value("${api.security.token.secret}")
    private String secret;

    private static final String ISSUER = "API Cad PGM";
    private volatile Algorithm cachedAlgorithm;

    private Algorithm buildHmacAlgorithm() {
        byte[] keyBytes = MessageDigest.getInstance("SHA-256")
                .digest(secret.getBytes(StandardCharsets.UTF_8));
        return Algorithm.HMAC256(keyBytes);
    }
    ...
    .withIssuedAt(new Date())
    .withExpiresAt(generateExpirationDate());
    ...
    private Instant generateExpirationDate() {
        return LocalDateTime.now().plusHours(4).toInstant(ZoneOffset.of("-03:00"));
    }
    ...
    public DecodedJWT validateToken(String token) {
        return JWT.require(getHmacAlgorithm()).withIssuer(ISSUER).build().verify(token);
    }
    ...
    public String generatePasswordRecoveryToken(Usuario usuario) {
        return JWT.create()
                .withIssuer(ISSUER)
                .withSubject(usuario.getEmail())
                .withClaim("type", "reset_password")
                .withClaim("hash", usuario.getPassword()) // VAZAMENTO DE HASH BCRYPT!
                .withClaim("username", usuario.getUsername())
                .withExpiresAt(LocalDateTime.now().plusMinutes(30).toInstant(ZoneOffset.of("-03:00")))
                .sign(algorithm);
    }
```

##### DEPOIS (Código Refatorado Completo — `TokenService.java`)
```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import com.auth0.jwt.JWT;
// [FASE 1 - F-15] REFATORAÇÃO: Início - Import do JWTVerifier imutável/thread-safe e utilitários criptográficos
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
// [FASE 1 - F-15] REFATORAÇÃO: Fim (removidos @Value, MessageDigest, LocalDateTime, ZoneOffset e java.util.Date)

@Service
public class TokenService {

    // [FASE 1 - F-15] REFATORAÇÃO: Início - Constantes de tipo de token e separação de domínio criptográfico
    public static final String TOKEN_TYPE_ACCESS = "access";
    public static final String TOKEN_TYPE_PASSWORD_RESET = "reset_password";
    private static final String RESET_KEY_DOMAIN_LABEL = "cad-pgm-api:password-reset-v1";

    private final JwtProperties jwtProperties;
    private final Algorithm accessAlgorithm;
    private final Algorithm resetAlgorithm;
    private final JWTVerifier accessVerifier;
    private final JWTVerifier resetVerifier;

    /**
     * Inicialização imutável e fail-fast via JwtProperties (entropia >= 256 bits validada no boot).
     * Pré-constrói Algorithm e JWTVerifier thread-safe eliminando volatile/synchronized e recriação por request.
     */
    public TokenService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;

        byte[] masterSecretBytes = jwtProperties.secretBytes();
        this.accessAlgorithm = Algorithm.HMAC256(masterSecretBytes);
        this.resetAlgorithm = Algorithm.HMAC256(deriveSubKey(masterSecretBytes, RESET_KEY_DOMAIN_LABEL));

        this.accessVerifier = JWT.require(this.accessAlgorithm)
                .withIssuer(jwtProperties.issuer())
                .withAudience(jwtProperties.audience())
                .withClaim("type", TOKEN_TYPE_ACCESS)
                .build();

        this.resetVerifier = JWT.require(this.resetAlgorithm)
                .withIssuer(jwtProperties.issuer())
                .withAudience(jwtProperties.audience())
                .withClaim("type", TOKEN_TYPE_PASSWORD_RESET)
                .withClaimPresence("jti")
                .build();
    }
    // [FASE 1 - F-15] REFATORAÇÃO: Fim

    public String generateToken(Usuario usuario) {
        try {
            // [FASE 1 - F-10 / F-15] REFATORAÇÃO: Início - Instant.now() puro + aud + type="access" + jti + nbf
            Instant now = Instant.now();

            List<String> permissions = usuario.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .toList();

            var builder = JWT.create()
                    .withIssuer(jwtProperties.issuer())
                    .withAudience(jwtProperties.audience())
                    .withSubject(usuario.getUsername())
                    .withJWTId(UUID.randomUUID().toString())
                    .withClaim("type", TOKEN_TYPE_ACCESS)
                    .withClaim("roles", permissions)
                    .withClaim("email", usuario.getEmail())
                    .withClaim("isForcePasswordChange", usuario.isForcePasswordChange())
                    .withIssuedAt(now)
                    .withNotBefore(now)
                    .withExpiresAt(now.plus(jwtProperties.accessTokenTtl()));

            Integer servidorId = usuario.getServidorId();
            if (servidorId != null) {
                builder.withClaim("servidorId", servidorId);
            }

            return builder.sign(this.accessAlgorithm);
            // [FASE 1 - F-10 / F-15] REFATORAÇÃO: Fim

        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT", exception);
        }
    }

    public DecodedJWT validateToken(String token) {
        try {
            // [FASE 1 - F-15] REFATORAÇÃO: Início - Verifier pré-construído exige iss, aud e type="access"
            return this.accessVerifier.verify(token);
            // [FASE 1 - F-15] REFATORAÇÃO: Fim
        } catch (JWTVerificationException exception) {
            return null;
        }
    }

    // [FASE 1 - F-10 / F-15] REFATORAÇÃO: Início - Expõe TTL configurado para persistência sincronizada no banco
    public Duration getPasswordResetTtl() {
        return jwtProperties.passwordResetTtl();
    }

    /**
     * Gera o JWT de recuperação de senha SEM expor o hash BCrypt.
     * - Assinado com subchave derivada exclusiva (resetAlgorithm) -> impossibilita Token Confusion.
     * - Carrega 'jti' aleatório de 256 bits cuja versão SHA-256 é persistida na tabela password_reset_token.
     * - Mantém claim 'username' para retrocompatibilidade com AuthStore.resetPassword() no cad-pgm-front.
     */
    public String generatePasswordRecoveryToken(Usuario usuario, String jti, Instant expiresAt) {
        try {
            Instant now = Instant.now();
            return JWT.create()
                    .withIssuer(jwtProperties.issuer())
                    .withAudience(jwtProperties.audience())
                    .withSubject(usuario.getEmail())
                    .withJWTId(jti)
                    .withClaim("type", TOKEN_TYPE_PASSWORD_RESET)
                    .withClaim("username", usuario.getUsername())
                    .withIssuedAt(now)
                    .withNotBefore(now)
                    .withExpiresAt(expiresAt)
                    .sign(this.resetAlgorithm);
        } catch (JWTCreationException exception) {
            throw new RuntimeException("Erro ao gerar token JWT de recuperação", exception);
        }
    }

    /**
     * Valida assinatura (subchave exclusiva de reset), iss, aud, type="reset_password", exp, nbf e presença de jti.
     * A verificação de uso único (one-time-use) é concluída no PasswordResetService contra o banco.
     */
    public DecodedJWT validateRecoveryToken(String token) {
        try {
            return this.resetVerifier.verify(token);
        } catch (JWTVerificationException exception) {
            throw new BusinessException("Token inválido ou expirado.");
        }
    }

    /**
     * Derivação determinística de subchave (domain separation via HMAC-SHA256) a partir do segredo mestre (>= 256 bits).
     */
    private static byte[] deriveSubKey(byte[] masterSecret, String label) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(masterSecret, "HmacSHA256"));
            return mac.doFinal(label.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Falha ao derivar subchave HMAC-SHA256 para recuperação de senha.", e);
        }
    }
    // [FASE 1 - F-10 / F-15] REFATORAÇÃO: Fim
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/service/email/PasswordResetService.java`
- **Itens:** `F-15` (+ `F-19` SMTP fora de `@Transactional` + **correção crítica do bug invertido na linha 73 `if (!userOpt.isEmpty())`**)
- **Linhas originais:** `1 a 172` (refatoração completa para uso de `PasswordResetTokenRepository`, consumo atômico e `TransactionTemplate` separando persistência de envio SMTP).

##### ANTES (Código Atual — Trechos Críticos em `PasswordResetService.java:69-140`)
```java
    @Auditable(action = AuditAction.PASSWORD_RECOVERY, entity = "Segurança")
    public void requestEmailRecovery(String email, String origin) {
        Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());

        if (!userOpt.isEmpty()) { // <--- BUG CRÍTICO ATUAL: condição invertida!
            AuditContextHolder.setEntityName("Segurança");
            AuditContextHolder.setFriendlyId("N/A");
            AuditContextHolder.setLogDetalhes("Solicitação de recuperação de senha ignorada: e-mail não localizado na base.");
            return;
        }
        Usuario user = userOpt.get();
        ...
        String token = tokenService.generatePasswordRecoveryToken(user);
        String frontendUrl = buildRecoveryUrl(token, origin);
        emailService.sendEmailRecovery(user.getEmail(), frontendUrl);
    }
    ...
    public Usuario validateToken(String token) {
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);
        String email = jwt.getSubject();
        String oldHash = jwt.getClaim("hash").asString();
        Usuario user = usuarioRepository.findByEmail(email)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado."));
        if (!user.getPassword().equals(oldHash)) {
            throw new BusinessException("Este link de recuperação já foi utilizado ou é inválido.");
        }
        return user;
    }
```

##### DEPOIS (Código Refatorado Completo — `PasswordResetService.java`)
```java
package br.gov.rn.natal.cadpgmapi.service.email;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
// [FASE 1 - F-15 / F-19] REFATORAÇÃO: Início - Novos imports para token one-time-use em banco e TransactionTemplate
import br.gov.rn.natal.cadpgmapi.entity.PasswordResetToken;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.repository.PasswordResetTokenRepository;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.TokenService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
// [FASE 1 - F-15 / F-19] REFATORAÇÃO: Fim

@Service
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    // [FASE 1 - F-15] REFATORAÇÃO: Início - Instância compartilhada thread-safe de SecureRandom (256 bits para jti)
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int JTI_RANDOM_BYTES = 32;
    private static final String INVALID_OR_USED_TOKEN_MSG = "Este link de recuperação já foi utilizado ou é inválido.";
    // [FASE 1 - F-15] REFATORAÇÃO: Fim

    private final UsuarioRepository usuarioRepository;
    // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Início - Novas dependências injetadas no construtor
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final TransactionTemplate transactionTemplate;
    // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Fim
    private final EmailService emailService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final List<String> allowedFrontendOrigins;
    private final String primaryFrontendUrl;

    public PasswordResetService(
            UsuarioRepository usuarioRepository,
            // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Início - Injeção de PasswordResetTokenRepository e TransactionTemplate
            PasswordResetTokenRepository passwordResetTokenRepository,
            TransactionTemplate transactionTemplate,
            // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Fim
            EmailService emailService,
            TokenService tokenService,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.frontend.urls}") List<String> configuredFrontendUrls
    ) {
        this.usuarioRepository = usuarioRepository;
        // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Início
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.transactionTemplate = transactionTemplate;
        // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Fim
        this.emailService = emailService;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.eventPublisher = eventPublisher;
        this.allowedFrontendOrigins = configuredFrontendUrls == null
                ? List.of()
                : configuredFrontendUrls.stream()
                .filter(Objects::nonNull)
                .map(PasswordResetService::normalizeOrigin)
                .filter(url -> !url.isBlank())
                .toList();

        if (this.allowedFrontendOrigins.isEmpty()) {
            throw new IllegalStateException(
                    "Propriedade 'app.frontend.urls' deve definir ao menos uma origem válida.");
        }
        this.primaryFrontendUrl = this.allowedFrontendOrigins.getFirst();
    }

    /**
     * [FASE 1 - F-15 / F-19]
     * - SEM @Transactional externo: a conexão HikariCP é liberada ANTES do envio síncrono via SMTP.
     * - Corrige o bug crítico da condição invertida (userOpt.isEmpty() em vez de !userOpt.isEmpty()).
     * - Persiste apenas SHA-256(jti) em password_reset_token e emite JWT sem hash BCrypt.
     */
    @Auditable(action = AuditAction.PASSWORD_RECOVERY, entity = "Segurança")
    public void requestEmailRecovery(String email, String origin) {
        // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Início - Transação curta para consulta + gravação do token_hash
        RecoveryEmailDispatch dispatch = transactionTemplate.execute(status -> {
            Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());

            // CORREÇÃO CRÍTICA: antes estava 'if (!userOpt.isEmpty())' (invertido!)
            if (userOpt.isEmpty()) {
                AuditContextHolder.setEntityName("Segurança");
                AuditContextHolder.setFriendlyId("N/A");
                AuditContextHolder.setLogDetalhes(
                        "Solicitação de recuperação de senha ignorada: e-mail não localizado na base.");
                return null;
            }

            Usuario user = userOpt.get();
            if (!user.isActivated()) {
                AuditContextHolder.setEntityName("Segurança");
                AuditContextHolder.setFriendlyId(user.getUsername());
                AuditContextHolder.setLogDetalhes(
                        "Solicitação de recuperação de senha ignorada: conta desativada.");
                return null;
            }

            Instant now = Instant.now();
            Instant expiresAt = now.plus(tokenService.getPasswordResetTtl());

            // Revoga links anteriores ainda abertos para o mesmo usuário
            passwordResetTokenRepository.revokeAllActiveByUsuarioId(user.getId(), now);

            String rawJti = generateRandomJti();
            PasswordResetToken resetTokenEntity = PasswordResetToken.builder()
                    .tokenHash(sha256Hex(rawJti))
                    .usuario(user)
                    .expiresAt(expiresAt)
                    .createdAt(now)
                    .build();
            passwordResetTokenRepository.save(resetTokenEntity);

            String jwtToken = tokenService.generatePasswordRecoveryToken(user, rawJti, expiresAt);

            AuditContextHolder.setEntityName("Usuário");
            AuditContextHolder.setFriendlyId(user.getUsername());
            AuditContextHolder.setLogDetalhes("Link para recuperação de senha enviado para o e-mail: " + user.getEmail());

            return new RecoveryEmailDispatch(user.getEmail(), buildRecoveryUrl(jwtToken, origin));
        });

        if (dispatch == null) {
            return;
        }

        // Envio SMTP executado FORA da transação JPA (zero retenção de conexão do HikariCP)
        emailService.sendEmailRecovery(dispatch.recipientEmail(), dispatch.recoveryUrl());
        // [FASE 1 - F-15 / F-19] REFATORAÇÃO: Fim
    }

    private String buildRecoveryUrl(String token, String origin) {
        String safeOrigin = resolveSafeOrigin(origin);
        return safeOrigin + "/auth/redefinir-senha?token=" + token;
    }

    @Transactional
    @Auditable(action = AuditAction.PASSWORD_RESET, entity = "Segurança")
    public void resetPassword(String token, String newPassword) {
        // [FASE 1 - F-15] REFATORAÇÃO: Início - Consumo atômico one-time-use sem dependência de hash BCrypt
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);
        String tokenHash = extractAndHashJti(jwt);
        Instant now = Instant.now();

        // UPDATE atômico previne reuso concorrente (TOCTOU / double-spend)
        int consumed = passwordResetTokenRepository.markAsUsedIfValid(tokenHash, now);
        if (consumed == 0) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(INVALID_OR_USED_TOKEN_MSG));

        Usuario user = resetToken.getUsuario();
        if (user == null || !user.isActivated()
                || user.getEmail() == null
                || !user.getEmail().equalsIgnoreCase(jwt.getSubject())) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        AuditContextHolder.setEntityName("Usuário");
        AuditContextHolder.setFriendlyId(user.getUsername());
        AuditContextHolder.setLogDetalhes("Senha redefinida com sucesso através de link de recuperação.");

        user.setPassword(passwordEncoder.encode(newPassword.trim()));
        user.setForcePasswordChange(false);
        usuarioRepository.save(user);

        // Garante revogação de qualquer outro token pendente deste usuário
        passwordResetTokenRepository.revokeAllActiveByUsuarioId(user.getId(), now);

        // Invalida caches de Usuario após commit do reset de senha
        eventPublisher.publishEvent(new EntityChangeEvent(user));
        // [FASE 1 - F-15] REFATORAÇÃO: Fim
    }

    /**
     * Valida assinatura JWT (subchave dedicada + exp + nbf) e existência ativa (não usada/não expirada)
     * do hash SHA-256(jti) no banco de dados.
     */
    @Transactional(readOnly = true)
    public Usuario validateToken(String token) {
        // [FASE 1 - F-15] REFATORAÇÃO: Início - Validação contra password_reset_token sem claim 'hash' BCrypt
        DecodedJWT jwt = tokenService.validateRecoveryToken(token);
        String tokenHash = extractAndHashJti(jwt);
        Instant now = Instant.now();

        PasswordResetToken resetToken = passwordResetTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessException(INVALID_OR_USED_TOKEN_MSG));

        if (!resetToken.isUsable(now)) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        Usuario user = resetToken.getUsuario();
        if (user == null || !user.isActivated()
                || user.getEmail() == null
                || !user.getEmail().equalsIgnoreCase(jwt.getSubject())) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }

        return user;
        // [FASE 1 - F-15] REFATORAÇÃO: Fim
    }

    // [FASE 1 - F-15] REFATORAÇÃO: Início - Utilitários internos de jti aleatório e SHA-256
    private record RecoveryEmailDispatch(String recipientEmail, String recoveryUrl) {}

    private static String generateRandomJti() {
        byte[] bytes = new byte[JTI_RANDOM_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String extractAndHashJti(DecodedJWT jwt) {
        String jti = jwt.getId();
        if (jti == null || jti.isBlank()) {
            throw new BusinessException(INVALID_OR_USED_TOKEN_MSG);
        }
        return sha256Hex(jti);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível na JVM.", e);
        }
    }
    // [FASE 1 - F-15] REFATORAÇÃO: Fim

    private String resolveSafeOrigin(String origin) {
        if (origin == null || origin.isBlank()) {
            return primaryFrontendUrl;
        }

        String normalizedOrigin = normalizeOrigin(origin);

        return allowedFrontendOrigins.stream()
                .filter(allowed -> allowed.equalsIgnoreCase(normalizedOrigin))
                .findFirst()
                .orElseGet(() -> {
                    log.warn("Header Origin rejeitado na recuperação de senha por estar fora da allowlist " +
                            "'app.frontend.urls'. Aplicando fallback para a origem primária configurada.");
                    return primaryFrontendUrl;
                });
    }

    private static String normalizeOrigin(String rawOrigin) {
        String trimmed = rawOrigin.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/auth/controller/AuthController.java`
- **Item:** `F-15`
- **Linhas originais:** `97 a 110` (e imports linhas `6 a 20`)
- **Motivo:** Manter `GET /api/v1/auth/validate-reset-token?token=...` (compatibilidade total com `cad-pgm-front` `auth.service.ts:77`) adicionando cabeçalhos `Cache-Control: no-store` e `Referrer-Policy: no-referrer`, **e** disponibilizar `POST /api/v1/auth/validate-reset-token` com token no corpo JSON para migração segura futura.

##### ANTES (Código Atual — Linhas 97 a 110)
```java
    @GetMapping("/validate-reset-token")
    @Operation(summary = "Validar token de redefinição de senha",
            description = "Verifica se o token enviado pelo link do e-mail é válido, não expirou e não foi reutilizado.")
    public ResponseEntity<Void> validateResetToken(@RequestParam String token) {

        // Chama o serviço de validação.
        // Se houver erro (expirado, reuso, etc), o próprio Service lança a BusinessException
        // e o seu manipulador de erros global devolve o estado 400 pro frontend.
        passwordResetService.validateToken(token);

        // Se passar direto, retorna 200 OK sem corpo (Void)
        return ResponseEntity.ok().build();
    }
}
```

##### DEPOIS (Código Refatorado — Imports adicionais + Linhas 97 a 110)
```java
// [FASE 1 - F-15] REFATORAÇÃO: Início - Novos imports
import br.gov.rn.natal.cadpgmapi.auth.dto.request.ValidateResetTokenRequestDTO;
import org.springframework.http.CacheControl;
// [FASE 1 - F-15] REFATORAÇÃO: Fim
```

```java
    // [FASE 1 - F-15] REFATORAÇÃO: Início - Suporte simultâneo a POST (preferencial) e GET (retrocompatível com cad-pgm-front)
    @PostMapping("/validate-reset-token")
    @Operation(summary = "Validar token de redefinição de senha (POST seguro)",
            description = "Valida o token de redefinição enviado no corpo JSON sem expô-lo em query string ou logs de acesso.")
    public ResponseEntity<Void> validateResetTokenPost(@Valid @RequestBody ValidateResetTokenRequestDTO dto) {
        passwordResetService.validateToken(dto.token());
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    /**
     * Mantido por retrocompatibilidade com cad-pgm-front (auth.service.ts:77).
     * O token não contém mais o hash BCrypt e possui uso único (one-time-use) via SHA-256(jti).
     */
    @GetMapping("/validate-reset-token")
    @Operation(summary = "Validar token de redefinição de senha (GET retrocompatível)",
            description = "Verifica se o token enviado pelo link do e-mail é válido, não expirou e não foi reutilizado.")
    public ResponseEntity<Void> validateResetToken(@RequestParam String token) {
        passwordResetService.validateToken(token);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .build();
    }
    // [FASE 1 - F-15] REFATORAÇÃO: Fim
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/auth/service/AuthService.java`
- **Itens:** `F-12` (padronização `org.springframework.transaction.annotation.Transactional`) + `F-15` (revogação de links de reset pendentes ao finalizar troca obrigatória de senha)
- **Linhas originais:** `13 a 37` e `83 a 101`

##### ANTES (Código Atual — Linhas 13 a 37 e 83 a 101)
```java
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.TokenService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
...
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
...
    @Transactional
    public void finalizeRequiredPasswordChange(ForceChangePasswordRequestDTO dto) {
        String userNameLogado = Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getName();
        Usuario user = usuarioRepository.findByUserName(userNameLogado)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));
        user.setPassword(passwordEncoder.encode(dto.newPassword()));
        user.setForcePasswordChange(false);
        usuarioRepository.save(user);
        eventPublisher.publishEvent(new EntityChangeEvent(user));
    }
```

##### DEPOIS (Código Refatorado)
```java
// [FASE 1 - F-12 / F-15] REFATORAÇÃO: Início - Substitui jakarta.transaction.Transactional por Spring Transactional + importa PasswordResetTokenRepository e Instant
import br.gov.rn.natal.cadpgmapi.repository.PasswordResetTokenRepository;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
import br.gov.rn.natal.cadpgmapi.security.TokenService;
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
// [FASE 1 - F-12 / F-15] REFATORAÇÃO: Fim
```

```java
    private final AuditService auditService;
    private final ApplicationEventPublisher eventPublisher;
    // [FASE 1 - F-15] REFATORAÇÃO: Início - Nova dependência injetada pelo @RequiredArgsConstructor
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    // [FASE 1 - F-15] REFATORAÇÃO: Fim
```

```java
    @Transactional
    public void finalizeRequiredPasswordChange(ForceChangePasswordRequestDTO dto) {
        String userNameLogado = Objects.requireNonNull(SecurityContextHolder.getContext().getAuthentication()).getName();

        Usuario user = usuarioRepository.findByUserName(userNameLogado)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));

        user.setPassword(passwordEncoder.encode(dto.newPassword()));
        user.setForcePasswordChange(false); // Libera o acesso normal
        usuarioRepository.save(user);

        // [FASE 1 - F-15] REFATORAÇÃO: Início - Revoga quaisquer links pendentes de recuperação após troca de senha
        passwordResetTokenRepository.revokeAllActiveByUsuarioId(user.getId(), Instant.now());
        // [FASE 1 - F-15] REFATORAÇÃO: Fim

        // Invalida cache de Usuario após commit de alteração de senha
        eventPublisher.publishEvent(new EntityChangeEvent(user));
    }
```

---

### Item F-16 — Hardening do `SecurityFilter`, Bloqueio Server-Side de `forcePasswordChange` e Handlers JSON `401`/`403`

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/AuthenticatedUserPrincipal.java`
- **Itens:** `F-16` (incluir `boolean forcePasswordChange` no snapshot em cache) + `F-12` (trocar `org.jetbrains.annotations.NotNull` por `org.jspecify.annotations.NonNull`)
- **Linhas originais:** `1 a 57` (verificado: o único construtor chamado no projeto inteiro é `AuthenticatedUserPrincipal.from(Usuario)`).

##### ANTES (Código Atual — Linhas 1 a 57)
```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import org.jetbrains.annotations.NotNull;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public record AuthenticatedUserPrincipal(
        Integer id,
        String userName,
        String displayName,
        boolean activated,
        List<SimpleGrantedAuthority> authorities
) implements UserDetails {

    public static AuthenticatedUserPrincipal from(Usuario usuario) {
        List<SimpleGrantedAuthority> auths = (usuario.getPermissions() == null)
                ? List.of()
                : usuario.getPermissions().stream()
                .map(SimpleGrantedAuthority::new)
                .toList();

        return new AuthenticatedUserPrincipal(
                usuario.getId(),
                usuario.getUsername(),
                usuario.getName(),
                usuario.isActivated(),
                auths
        );
    }
    ...
```

##### DEPOIS (Código Refatorado Completo — `AuthenticatedUserPrincipal.java`)
```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.entity.Usuario;
// [FASE 1 - F-12] REFATORAÇÃO: Início - Padronização de nulabilidade para JSpecify (@NonNull)
import org.jspecify.annotations.NonNull;
// [FASE 1 - F-12] REFATORAÇÃO: Fim
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public record AuthenticatedUserPrincipal(
        Integer id,
        String userName,
        String displayName,
        boolean activated,
        // [FASE 1 - F-16] REFATORAÇÃO: Início - Espelha force_password_change no snapshot imutável em cache
        boolean forcePasswordChange,
        // [FASE 1 - F-16] REFATORAÇÃO: Fim
        List<SimpleGrantedAuthority> authorities
) implements UserDetails {

    public static AuthenticatedUserPrincipal from(Usuario usuario) {
        List<SimpleGrantedAuthority> auths = (usuario.getPermissions() == null)
                ? List.of()
                : usuario.getPermissions().stream()
                .map(SimpleGrantedAuthority::new)
                .toList();

        return new AuthenticatedUserPrincipal(
                usuario.getId(),
                usuario.getUsername(),
                usuario.getName(),
                usuario.isActivated(),
                // [FASE 1 - F-16] REFATORAÇÃO: Início
                usuario.isForcePasswordChange(),
                // [FASE 1 - F-16] REFATORAÇÃO: Fim
                auths
        );
    }

    // [FASE 1 - F-12] REFATORAÇÃO: Início - @NotNull -> @NonNull
    @NonNull
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return null; // Nunca expõe nem armazena hash de senha no cache de filtro JWT
    }

    @NonNull
    @Override
    public String getUsername() {
        return userName;
    }
    // [FASE 1 - F-12] REFATORAÇÃO: Fim

    @Override
    public boolean isEnabled() {
        return activated;
    }
}
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/CustomAuthenticationEntryPoint.java`
- **Item:** `F-16`
- **Objetivo:** Retornar JSON `401 Unauthorized` padronizado com `StandardError` (compatível com `authInterceptor` e `ErrorHandlerService` do Angular), usando o `ObjectMapper` nativo do Jackson 3 (`tools.jackson.databind.ObjectMapper`) do Spring Boot `4.1.0`.

```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.exception.StandardError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * [FASE 1 - F-16] EntryPoint padronizado para respostas 401 Unauthorized em JSON (StandardError).
 * Evita páginas HTML/respostas vazias e mantém compatibilidade direta com authInterceptor/ErrorHandlerService.
 */
@Component
@RequiredArgsConstructor
public class CustomAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private static final String DEFAULT_MESSAGE = "Autenticação necessária ou credencial inválida.";

    private final ObjectMapper objectMapper;

    @Override
    public void commence(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull AuthenticationException authException
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }

        String message = (authException.getMessage() != null && !authException.getMessage().isBlank())
                ? authException.getMessage()
                : DEFAULT_MESSAGE;

        StandardError body = new StandardError(
                Instant.now(),
                HttpStatus.UNAUTHORIZED.value(),
                "Falha de Autenticação",
                message,
                request.getRequestURI()
        );

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/CustomAccessDeniedHandler.java`
- **Item:** `F-16`
- **Objetivo:** Retornar JSON `403 Forbidden` padronizado com `StandardError` tanto para bloqueios no `SecurityFilter` (`forcePasswordChange == true`) quanto para negações `@PreAuthorize` (`AuthorizationDeniedException` delegada pelo `ExceptionTranslationFilter`).

```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.exception.StandardError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * [FASE 1 - F-16] Handler padronizado para respostas 403 Forbidden em JSON (StandardError).
 * Atende negações do SecurityFilter (ex.: troca de senha obrigatória) e de @PreAuthorize.
 */
@Component
@RequiredArgsConstructor
public class CustomAccessDeniedHandler implements AccessDeniedHandler {

    private static final String DEFAULT_MESSAGE = "Você não tem permissão para acessar este recurso.";

    private final ObjectMapper objectMapper;

    @Override
    public void handle(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull AccessDeniedException accessDeniedException
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }

        String rawMessage = accessDeniedException.getMessage();
        String message = (rawMessage != null && !rawMessage.isBlank() && !"Access Denied".equalsIgnoreCase(rawMessage.trim()))
                ? rawMessage
                : DEFAULT_MESSAGE;

        StandardError body = new StandardError(
                Instant.now(),
                HttpStatus.FORBIDDEN.value(),
                "Acesso Negado",
                message,
                request.getRequestURI()
        );

        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/security/SecurityFilter.java`
- **Item:** `F-16`
- **Linhas originais:** `1 a 88` (classe completa refatorada)
- **Melhorias:**
  1. Remove imports não utilizados (`Usuario`, `UsuarioRepository`).
  2. Captura `UnauthorizedException` lançada por `userAuthCacheService.loadPrincipalByUsername(username)` (eliminando HTTP 500 quando o usuário do token foi excluído), limpa `SecurityContextHolder` e delega para `CustomAuthenticationEntryPoint` (`401 JSON`).
  3. Se o token pertencer a um usuário desativado (`!principal.activated()`), substitui `response.sendError(...)` por `CustomAuthenticationEntryPoint` (`401 JSON` padronizado).
  4. **Imposição Server-Side de `forcePasswordChange`:** verifica `principal.forcePasswordChange() || Boolean.TRUE.equals(decodedJWT.getClaim("isForcePasswordChange").asBoolean())`. Se verdadeiro, bloqueia qualquer rota que não seja `POST /api/v1/auth/force-password-change`, `POST /api/v1/auth/logout` ou rota pública, devolvendo `403 Forbidden` via `CustomAccessDeniedHandler`.
  5. Preserva rotas públicas mesmo quando o navegador envia um header `Authorization` obsoleto (comportamento compatível com `auth.interceptor.ts:36-42`).

##### ANTES (Código Atual — Linhas 34 a 73)
```java
        var token = this.recoverToken(request);

        if (token != null) {
            DecodedJWT decodedJWT = tokenService.validateToken(token);

            if (decodedJWT != null) {
                String username = decodedJWT.getSubject();

                // LANÇA UnauthorizedException NÃO TRATADA -> HTTP 500 se usuário foi excluído!
                AuthenticatedUserPrincipal principal = userAuthCacheService.loadPrincipalByUsername(username);

                if (!principal.activated()) {
                    SecurityContextHolder.clearContext();
                    response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Usuário desativado.");
                    return;
                }
                // AUSÊNCIA DE BLOQUEIO SERVER-SIDE DE isForcePasswordChange!

                var authentication = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );
                authentication.setDetails(decodedJWT);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
```

##### DEPOIS (Código Refatorado Completo — `SecurityFilter.java`)
```java
package br.gov.rn.natal.cadpgmapi.security;

import br.gov.rn.natal.cadpgmapi.exception.UnauthorizedException;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
// [FASE 1 - F-16] REFATORAÇÃO: Início - Imports de exceções padrão Spring Security e HttpMethod
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;
// [FASE 1 - F-16] REFATORAÇÃO: Fim

@Component
@RequiredArgsConstructor
public class SecurityFilter extends OncePerRequestFilter {

    // [FASE 1 - F-16] REFATORAÇÃO: Início - Rotas públicas e rotas permitidas durante troca obrigatória de senha
    private static final Set<String> PUBLIC_AUTH_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/auth/validate-reset-token"
    );

    private static final Set<String> PUBLIC_HEALTH_PATHS = Set.of(
            "/actuator/health",
            "/actuator/health/liveness",
            "/actuator/health/readiness"
    );

    private static final Set<String> FORCE_PASSWORD_CHANGE_ALLOWED_POST_PATHS = Set.of(
            "/api/v1/auth/force-password-change",
            "/api/v1/auth/logout"
    );

    private final TokenService tokenService;
    private final UserAuthCacheService userAuthCacheService;
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    // [FASE 1 - F-16] REFATORAÇÃO: Fim

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        var token = this.recoverToken(request);

        if (token != null) {
            DecodedJWT decodedJWT = tokenService.validateToken(token);

            if (decodedJWT != null) {
                String username = decodedJWT.getSubject();

                // [FASE 1 - F-16] REFATORAÇÃO: Início - Captura UnauthorizedException + bloqueia inativo e forcePasswordChange
                AuthenticatedUserPrincipal principal;
                try {
                    principal = userAuthCacheService.loadPrincipalByUsername(username);
                } catch (UnauthorizedException ex) {
                    SecurityContextHolder.clearContext();
                    if (isPublicEndpoint(request)) {
                        filterChain.doFilter(request, response);
                        return;
                    }
                    authenticationEntryPoint.commence(
                            request,
                            response,
                            new BadCredentialsException("Credencial inválida ou usuário não encontrado.", ex)
                    );
                    return;
                }

                if (!principal.activated()) {
                    SecurityContextHolder.clearContext();
                    if (isPublicEndpoint(request)) {
                        filterChain.doFilter(request, response);
                        return;
                    }
                    authenticationEntryPoint.commence(
                            request,
                            response,
                            new DisabledException("Usuário desativado.")
                    );
                    return;
                }

                // Verifica tanto o estado atual em cache/BD quanto a claim emitida no token:
                // - principal.forcePasswordChange(): bloqueia imediatamente após reset por admin.
                // - claim isForcePasswordChange: impede reutilizar token pré-troca mesmo após concluir a troca.
                boolean mustChangePassword = principal.forcePasswordChange()
                        || Boolean.TRUE.equals(decodedJWT.getClaim("isForcePasswordChange").asBoolean());

                if (mustChangePassword && !isAllowedDuringPasswordChange(request)) {
                    SecurityContextHolder.clearContext();
                    accessDeniedHandler.handle(
                            request,
                            response,
                            new AccessDeniedException(
                                    "Troca de senha obrigatória. Defina uma nova senha antes de acessar outros recursos."
                            )
                    );
                    return;
                }
                // [FASE 1 - F-16] REFATORAÇÃO: Fim

                var authentication = new UsernamePasswordAuthenticationToken(
                        principal,
                        null,
                        principal.getAuthorities()
                );

                // Guardamos o JWT nos detalhes — o AuditAspect usa o 'iat' (data de login)
                authentication.setDetails(decodedJWT);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        filterChain.doFilter(request, response);
    }

    // [FASE 1 - F-16] REFATORAÇÃO: Início - Helpers de roteamento seguro durante troca obrigatória de senha
    private boolean isAllowedDuringPasswordChange(HttpServletRequest request) {
        if (HttpMethod.OPTIONS.matches(request.getMethod()) || isPublicEndpoint(request)) {
            return true;
        }
        String path = normalizeRequestPath(request);
        return HttpMethod.POST.matches(request.getMethod())
                && FORCE_PASSWORD_CHANGE_ALLOWED_POST_PATHS.contains(path);
    }

    private boolean isPublicEndpoint(HttpServletRequest request) {
        String path = normalizeRequestPath(request);
        return PUBLIC_AUTH_PATHS.contains(path)
                || PUBLIC_HEALTH_PATHS.contains(path)
                || "/error".equals(path);
    }

    private String normalizeRequestPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }
    // [FASE 1 - F-16] REFATORAÇÃO: Fim

    private String recoverToken(HttpServletRequest request) {
        var authHeader = request.getHeader("Authorization");
        if (!StringUtils.hasText(authHeader) || !authHeader.startsWith("Bearer ")) {
            return null;
        }
        return authHeader.substring("Bearer ".length());
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/config/SecurityConfig.java`
- **Itens:** `F-15` (liberar `POST /api/v1/auth/validate-reset-token` junto com `GET`) + `F-16` (registrar `CustomAuthenticationEntryPoint` e `CustomAccessDeniedHandler` no `exceptionHandling`)
- **Linhas originais:** `1 a 87`

##### ANTES (Código Atual — Linhas 32 a 87)
```java
public class SecurityConfig {

    private final SecurityFilter securityFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(
                                DispatcherType.ASYNC,
                                DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/validate-reset-token").permitAll()
                        ...
                        .anyRequest().authenticated()
                )
                .headers(headers -> headers
                        .cacheControl(cache -> cache.disable()))
                .addFilterBefore(securityFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
```

##### DEPOIS (Código Refatorado — Imports adicionais + `securityFilterChain`)
```java
// [FASE 1 - F-16] REFATORAÇÃO: Início - Imports dos handlers customizados de erro 401/403 (remover CommandLineRunner não usado)
import br.gov.rn.natal.cadpgmapi.security.CustomAccessDeniedHandler;
import br.gov.rn.natal.cadpgmapi.security.CustomAuthenticationEntryPoint;
import br.gov.rn.natal.cadpgmapi.security.SecurityFilter;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
// [FASE 1 - F-16] REFATORAÇÃO: Fim
```

```java
public class SecurityConfig {

    private final SecurityFilter securityFilter;
    // [FASE 1 - F-16] REFATORAÇÃO: Início - Injeção dos handlers JSON padronizados
    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    // [FASE 1 - F-16] REFATORAÇÃO: Fim

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                // [FASE 1 - F-16] REFATORAÇÃO: Início - Handlers JSON (StandardError) para 401 e 403
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                // [FASE 1 - F-16] REFATORAÇÃO: Fim
                .authorizeHttpRequests(authorize -> authorize
                        .dispatcherTypeMatchers(
                                DispatcherType.ASYNC,
                                DispatcherType.ERROR).permitAll()
                        // [FASE 1 - F-15] REFATORAÇÃO: Início - Permite POST (novo) e GET (retrocompatível) em /validate-reset-token
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/validate-reset-token").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/validate-reset-token").permitAll()
                        // [FASE 1 - F-15] REFATORAÇÃO: Fim
                        .requestMatchers(HttpMethod.GET,
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/liveness",
                                "/actuator/health/readiness"
                        ).permitAll()
                        .requestMatchers("/actuator/**").hasAuthority(SecurityRoles.ADMIN)
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated()
                )
                .headers(headers -> headers
                        .cacheControl(cache -> cache.disable()))
                .addFilterBefore(securityFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
```

---

## LOTE 2 — Correção de Bugs de Cache, Recursos, Assincronismo e Container (`F-07`, `F-08`, `F-09`, `F-11`, `F-12`)

---

### Item F-07 — Bugs Pontuais de Auditoria, Formatação, Filtro Ativo, `SecureRandom` e `cpfFormat`

#### Status Verificado no Repositório Atual (Pré-Aplicação)

| Sub-item F-07 | Arquivo / Linhas | Estado Real no Repositório | Ação Necessária |
| :--- | :--- | :--- | :--- |
| `@Auditable(UPDATE)` em `TipoMovelService.atualizar` | `TipoMovelService.java:77` | **JÁ CORRIGIDO** (`AuditAction.UPDATE`) | Nenhuma alteração adicional |
| `listarCategoriasAtivas()` e `listarSubcategoriasAtivas()` | `CatalogoManutencaoService.java:113, 137` + `CategoriaRepository:11` + `SubcategoriaRepository:13` | **JÁ CORRIGIDO** (`findByAtivoTrueOrderByOrdemExibicaoAscNomeAsc()`) | Nenhuma alteração adicional |
| `SecureRandom` estático em `UsuarioService` | `UsuarioService.java:51, 358-366` | **JÁ CORRIGIDO** (`private static final SecureRandom random`) | Polimento: remover linha comentada `361` e padronizar nome `SECURE_RANDOM` (consolidado junto com F-12 e F-15 em `UsuarioService`) |
| Placeholder `%s` em `ChamadoManutencaoService` | `ChamadoManutencaoService.java:267-271, 302-306` | **PARCIAL** (`%s` já existe na linha 269, porém com quebra de linha no text block + falta ponto final e typo `informaro ..."` na linha 304) | Refatorar mensagens nas linhas `266-272` e `301-308` |
| Sanitização/validação de comprimento em `ServidorService.cpfFormat` | `ServidorService.java:717-724` | **PENDENTE** (faz `substring(9, 11)` sem validar `null` ou tamanho `!= 11`) | Corrigir `cpfFormat` (consolidado abaixo) |

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/service/UsuarioService.java`
- **Itens Consolidados:** `F-07` (`SECURE_RANDOM`) + `F-12` (remoção dos 4 imports mortos nas linhas `8, 10, 13, 21`) + `F-15` (revogar tokens de recuperação pendentes ao resetar senha por admin)
- **Linhas originais:** `7 a 26`, `49 a 70`, `165 a 176`, `358 a 366`

##### ANTES (Código Atual — Trechos em `UsuarioService.java`)
```java
// Linhas 7 a 25:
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
import br.gov.rn.natal.cadpgmapi.repository.ServidorRepository;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;

// Linhas 50 a 69:
    public static final String ADMIN_USERNAME = "pgmnet";
    private static final SecureRandom random = new SecureRandom();

    private final UsuarioRepository usuarioRepository;
    private final ServidorRepository servidorRepository;
    private final PasswordEncoder passwordEncoder;

    public UsuarioService(
            UsuarioRepository repository,
            UsuarioMapper mapper,
            ServidorRepository servidorRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher
    ) { ... }

// Linhas 165 a 175:
        String temporaryPassword = generateRandomPassword(8);
        existingUsuario.setPassword(passwordEncoder.encode(temporaryPassword));
        existingUsuario.setForcePasswordChange(true);
        repository.saveAndFlush(existingUsuario);
        entityManager.refresh(existingUsuario);
        eventPublisher.publishEvent(new EntityChangeEvent(existingUsuario));

// Linhas 358 a 366:
    private String generateRandomPassword(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*";

//        SecureRandom random = new SecureRandom();
        return random.ints(length, 0, chars.length())
                .mapToObj(chars::charAt)
                .map(Object::toString)
                .collect(Collectors.joining());
    }
```

##### DEPOIS (Código Refatorado — Trechos em `UsuarioService.java`)
```java
// [FASE 1 - F-12 / F-15] REFATORAÇÃO: Início - Remove imports das 4 classes mortas (RegisterUserMapper, UsuarioRegisterRequestDTO, UsuarioRegisterResponseDTO, UsuarioUpdateMapper) e importa PasswordResetTokenRepository + Instant
import br.gov.rn.natal.cadpgmapi.auth.dto.response.AdminResetPasswordResponseDTO;
import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.dto.request.UsuarioRequestDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.ServidorComboDTO;
import br.gov.rn.natal.cadpgmapi.dto.response.UsuarioResponseDTO;
import br.gov.rn.natal.cadpgmapi.dto.update.UsuarioUpdateDTO;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
import br.gov.rn.natal.cadpgmapi.exception.ForbiddenException;
import br.gov.rn.natal.cadpgmapi.mapper.UsuarioMapper;
import br.gov.rn.natal.cadpgmapi.repository.PasswordResetTokenRepository;
import br.gov.rn.natal.cadpgmapi.repository.ServidorRepository;
import br.gov.rn.natal.cadpgmapi.repository.UsuarioRepository;
// ... manter demais imports e adicionar:
import java.time.Instant;
// [FASE 1 - F-12 / F-15] REFATORAÇÃO: Fim
```

```java
// Linhas 49 a 70:
    public static final String ADMIN_USERNAME = "pgmnet";
    // [FASE 1 - F-07] REFATORAÇÃO: Início - Constante estática padronizada UPPER_SNAKE_CASE
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String TEMP_PASSWORD_CHARS =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*";
    // [FASE 1 - F-07] REFATORAÇÃO: Fim

    private final UsuarioRepository usuarioRepository;
    private final ServidorRepository servidorRepository;
    private final PasswordEncoder passwordEncoder;
    // [FASE 1 - F-15] REFATORAÇÃO: Início - Dependência para revogar links de reset pendentes
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    // [FASE 1 - F-15] REFATORAÇÃO: Fim

    public UsuarioService(
            UsuarioRepository repository,
            UsuarioMapper mapper,
            ServidorRepository servidorRepository,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            // [FASE 1 - F-15] REFATORAÇÃO: Início
            PasswordResetTokenRepository passwordResetTokenRepository
            // [FASE 1 - F-15] REFATORAÇÃO: Fim
    ) {
        super(repository, mapper, eventPublisher);
        this.usuarioRepository = repository;
        this.servidorRepository = servidorRepository;
        this.passwordEncoder = passwordEncoder;
        // [FASE 1 - F-15] REFATORAÇÃO: Início
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        // [FASE 1 - F-15] REFATORAÇÃO: Fim
    }
```

```java
// Linhas 165 a 176 (dentro de resetPasswordByAdmin):
        String temporaryPassword = generateRandomPassword(8);

        existingUsuario.setPassword(passwordEncoder.encode(temporaryPassword));
        existingUsuario.setForcePasswordChange(true);

        repository.saveAndFlush(existingUsuario);
        entityManager.refresh(existingUsuario);

        // [FASE 1 - F-15] REFATORAÇÃO: Início - Revoga links de recuperação abertos para esta conta
        passwordResetTokenRepository.revokeAllActiveByUsuarioId(existingUsuario.getId(), Instant.now());
        // [FASE 1 - F-15] REFATORAÇÃO: Fim

        // Invalida cache de Usuário após commit de reset de senha do administrador
        eventPublisher.publishEvent(new EntityChangeEvent(existingUsuario));
```

```java
// Linhas 358 a 366:
    // [FASE 1 - F-07] REFATORAÇÃO: Início - Remove código comentado e reutiliza SECURE_RANDOM + TEMP_PASSWORD_CHARS
    private String generateRandomPassword(int length) {
        return SECURE_RANDOM.ints(length, 0, TEMP_PASSWORD_CHARS.length())
                .mapToObj(TEMP_PASSWORD_CHARS::charAt)
                .map(Object::toString)
                .collect(Collectors.joining());
    }
    // [FASE 1 - F-07] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/service/ServidorService.java` (Parte F-07 + F-09 — `cpfFormat` e `detectImageFormat`)
*(Nota: a refatoração de `uploadProfilePicture` fora de `@Transactional` em `ServidorService.java` está detalhada no Lote 3 / Item **F-19** para manter todos os trechos da mesma classe claramente rastreáveis.)*

- **Linhas originais:** `691 a 724`

##### ANTES (Código Atual — Linhas 691 a 724)
```java
    private String detectImageFormat(MultipartFile file) throws IOException {
        byte[] header = new byte[4];
        try (InputStream is = file.getInputStream()) {
            is.read(header);
        }
        ...
    }

    // Método para formatar o CPF como 000.000.000-00
    private String cpfFormat(String cpf) {
        // return cpf.replaceAll("(\\d{3})(\\d{3})(\\d{3})(\\d{2})", "$1.$2.$3-$4");
        // Formatação direta, simples e extremamente rápida
        return cpf.substring(0, 3) + "." +
                cpf.substring(3, 6) + "." +
                cpf.substring(6, 9) + "-" +
                cpf.substring(9, 11);
    }
```

##### DEPOIS (Código Refatorado — Linhas 691 a 724)
```java
    // [FASE 1 - F-09] REFATORAÇÃO: Início - Usa readNBytes(4) dentro do try-with-resources evitando leitura parcial silenciosa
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
    // [FASE 1 - F-09] REFATORAÇÃO: Fim

    // [FASE 1 - F-07] REFATORAÇÃO: Início - Sanitiza dígitos e valida comprimento == 11 antes de substring (previne NPE e StringIndexOutOfBoundsException)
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
    // [FASE 1 - F-07] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoManutencaoService.java` (Parte F-07 — Mensagens em `atualizarDadosAdministrativos`)
*(Nota: a refatoração de `gerarProtocoloUnico()` está detalhada no Lote 3 / Item **F-18**.)*

- **Linhas originais:** `266 a 272` e `301 a 308`

##### ANTES (Código Atual — Linhas 266 a 272 e 301 a 308)
```java
        if (chamado.getEstado().isFinalizado()) {
            throw new BusinessException("""
                    Não é possível alterar dados administrativos de
                    um chamado que já se encontra %s
                    """.formatted(chamado.getEstado().getRotulo()).strip()
            );
        }
...
            if (chamado.getSubcategoria().isRequerTombamento() && tomboLimpo.isBlank()) {
                throw new BusinessException("""
                        Para a subcategoria <strong>(%s)</strong>, é obrigatório 
                        informaro número do tombo/patrimônio do móvel."
                        """.formatted(chamado.getSubcategoria().getNome()).strip()

                );
            }
```

##### DEPOIS (Código Refatorado — Linhas 266 a 272 e 301 a 308)
```java
        // [FASE 1 - F-07] REFATORAÇÃO: Início - Remove quebra de linha interna e padroniza formatação com %s e ponto final
        if (chamado.getEstado().isFinalizado()) {
            throw new BusinessException(
                    "Não é possível alterar dados administrativos de um chamado que já se encontra %s."
                            .formatted(chamado.getEstado().getRotulo())
            );
        }
        // [FASE 1 - F-07] REFATORAÇÃO: Fim
...
            // [FASE 1 - F-07] REFATORAÇÃO: Início - Corrige typo ('informaro' -> 'informar o') e aspas excedentes
            if (chamado.getSubcategoria().isRequerTombamento() && tomboLimpo.isBlank()) {
                throw new BusinessException(
                        "Para a subcategoria <strong>(%s)</strong>, é obrigatório informar o número do tombo/patrimônio do móvel."
                                .formatted(chamado.getSubcategoria().getNome())
                );
            }
            // [FASE 1 - F-07] REFATORAÇÃO: Fim
```

---

### Item F-08 — Correção de Invalidação e Chaves de Cache (`TipoMovelService`, `GlobalCacheListener`, `ProcuradorService`)

*(Verificação realizada: `CatalogoManutencaoService.listarTiposServicosPaginada` linhas `85-88` já inclui `#pageable.sort.toString()` na chave SpEL — nenhuma alteração necessária nele.)*

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/TipoMovelService.java`
- **Item:** `F-08` (também elimina definitivamente o bug de "vai-e-volta" no `mat-slide-toggle` da tela `/inventario/tipos-movel`)
- **Linhas originais:** `13 a 37`, `68 a 74`, `98 a 104`, `108 a 117`

##### ANTES (Código Atual — Trechos em `TipoMovelService.java`)
```java
// Linhas 13 a 37:
import br.gov.rn.natal.cadpgmapi.inventario.repository.TipoMovelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
...
public class TipoMovelService {

    private final TipoMovelRepository tipoMovelRepository;

    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
            key = "{#termo, #pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    public Page<TipoMovelResponseDTO> listarPaginado(String termo, Pageable pageable) { ... }

// criar (linhas 68-74), atualizar (linhas 99-104) e alterarStatus (linhas 113-117):
// Nenhum deles publica EntityChangeEvent(salvo)!
```

##### DEPOIS (Código Refatorado — `TipoMovelService.java`)
```java
// Linhas 13 a 37:
import br.gov.rn.natal.cadpgmapi.inventario.repository.TipoMovelRepository;
// [FASE 1 - F-08] REFATORAÇÃO: Início - Imports para publicação do evento de invalidação de cache
import br.gov.rn.natal.cadpgmapi.utils.EntityChangeEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
// [FASE 1 - F-08] REFATORAÇÃO: Fim
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class TipoMovelService {

    private final TipoMovelRepository tipoMovelRepository;
    // [FASE 1 - F-08] REFATORAÇÃO: Início - Injeção do ApplicationEventPublisher via @RequiredArgsConstructor
    private final ApplicationEventPublisher eventPublisher;
    // [FASE 1 - F-08] REFATORAÇÃO: Fim

    @Transactional(readOnly = true)
    // [FASE 1 - F-08] REFATORAÇÃO: Início - Prefixo 'tipoMovel' e normalização .trim().toLowerCase() no cache compartilhado INVENTARIO_AUXILIARES_PAGINADO
    @Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
            key = "{'tipoMovel', #termo != null && !#termo.isBlank() ? #termo.trim().toLowerCase() : null, " +
                    "#pageable.pageNumber, #pageable.pageSize, #pageable.sort.toString()}")
    // [FASE 1 - F-08] REFATORAÇÃO: Fim
    public Page<TipoMovelResponseDTO> listarPaginado(String termo, Pageable pageable) {
        Page<TipoMovel> pagina = (termo != null && !termo.isBlank())
                ? tipoMovelRepository.findByNomeContainingIgnoreCase(termo.trim(), pageable)
                : tipoMovelRepository.findAll(pageable);
        return pagina.map(this::toResponseDTO);
    }
```

```java
// Dentro de criar() — Linhas 68 a 74:
        TipoMovel salvo = tipoMovelRepository.save(novo);

        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarInclusaoTipoMovel(salvo));

        // [FASE 1 - F-08] REFATORAÇÃO: Início - Aciona GlobalCacheListener (AFTER_COMMIT) para limpar INVENTARIO_TIPOS_ATIVOS, INVENTARIO_CARACTERISTICAS_POR_TIPO e INVENTARIO_AUXILIARES_PAGINADO
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));
        // [FASE 1 - F-08] REFATORAÇÃO: Fim

        return toResponseDTO(salvo);
    }
```

```java
// Dentro de atualizar() — Linhas 98 a 104:
        // 3. Captura estado posterior e registra diff na auditoria
        InventarioAuditHelper.TipoMovelSnapshot depois = InventarioAuditHelper.TipoMovelSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoTipoMovel(antes, depois));

        // [FASE 1 - F-08] REFATORAÇÃO: Início - Invalida caches de TipoMovel após commit da atualização
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));
        // [FASE 1 - F-08] REFATORAÇÃO: Fim

        return toResponseDTO(salvo);
    }
```

```java
// Dentro de alterarStatus() — Linhas 108 a 117:
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Tipo de Móvel")
    public void alterarStatus(Integer id, boolean ativo) {
        TipoMovel existente = obterEntidadePorId(id);
        InventarioAuditHelper.TipoMovelSnapshot antes = InventarioAuditHelper.TipoMovelSnapshot.from(existente);

        existente.setAtivo(ativo);
        TipoMovel salvo = tipoMovelRepository.save(existente);
        InventarioAuditHelper.TipoMovelSnapshot depois = InventarioAuditHelper.TipoMovelSnapshot.from(salvo);
        AuditContextHolder.setFriendlyId(String.valueOf(salvo.getId()));
        AuditContextHolder.setLogDetalhes(InventarioAuditHelper.formatarAtualizacaoTipoMovel(antes, depois));

        // [FASE 1 - F-08] REFATORAÇÃO: Início - Invalida caches de TipoMovel após commit da mudança de status
        eventPublisher.publishEvent(new EntityChangeEvent(salvo));
        // [FASE 1 - F-08] REFATORAÇÃO: Fim
    }
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/config/GlobalCacheListener.java`
- **Item:** `F-08`
- **Linhas originais:** `6 a 14`, `66 a 75`, `178 a 185`
- **Motivo:**
  1. Corrigir o ramo `Alias`: remover `CacheNames.SERVIDORES` duplicado (linhas 70–71) e incluir `CacheNames.AUXILIARES_PAGINADAS`.
  2. Adicionar o ramo `ChamadoManutencao`: limpar `CacheNames.MANUTENCAO_DASHBOARD` (ativando os 6 `eventPublisher.publishEvent(new EntityChangeEvent(chamado))` que já existem em `ChamadoManutencaoService` e hoje são descartados).
  3. Remover import não usado `org.springframework.context.event.EventListener` (linha 13).

##### ANTES (Código Atual — Linhas 67 a 74 e 178 a 184)
```java
        else if (entity instanceof Alias) {
            clearCaches(
                    CacheNames.ALIASES,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES, CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED, CacheNames.SERVIDOR_EXCLUDED_BY_ID
            );
        }
...
        else if (entity instanceof DescricaoCaracteristica) {
            clearCaches(
                    CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO,
                    CacheNames.INVENTARIO_AUXILIARES_PAGINADO
            );
        }
    }
```

##### DEPOIS (Código Refatorado — Imports + Linhas 67 a 74 e 178 a 190)
```java
// [FASE 1 - F-08] REFATORAÇÃO: Início - Importa ChamadoManutencao (e remove import não usado EventListener)
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.CategoriaDemanda;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.ChamadoManutencao;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Sala;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.Subcategoria;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.entity.TipoServico;
// [FASE 1 - F-08] REFATORAÇÃO: Fim
```

```java
        // [FASE 1 - F-08] REFATORAÇÃO: Início - Remove SERVIDORES duplicado e inclui AUXILIARES_PAGINADAS
        else if (entity instanceof Alias) {
            clearCaches(
                    CacheNames.ALIASES,
                    CacheNames.AUXILIARES_PAGINADAS,
                    CacheNames.SERVIDORES,
                    CacheNames.SERVIDORES_SELECT,
                    CacheNames.SERVIDORES_EXCLUDED,
                    CacheNames.SERVIDOR_EXCLUDED_BY_ID
            );
        }
        // [FASE 1 - F-08] REFATORAÇÃO: Fim
```

```java
        else if (entity instanceof DescricaoCaracteristica) {
            clearCaches(
                    CacheNames.INVENTARIO_CARACTERISTICAS_POR_TIPO,
                    CacheNames.INVENTARIO_AUXILIARES_PAGINADO
            );
        }
        // [FASE 1 - F-08] REFATORAÇÃO: Início - Invalida dashboard de manutenção sempre que um chamado for criado/atualizado/tramitado
        else if (entity instanceof ChamadoManutencao) {
            clearCaches(CacheNames.MANUTENCAO_DASHBOARD);
        }
        // [FASE 1 - F-08] REFATORAÇÃO: Fim
    }
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/service/ProcuradorService.java`
- **Item:** `F-08`
- **Linhas originais:** `20 a 25` e `83 a 94`
- **Motivo:** Fixar `ZoneId.of("America/Sao_Paulo")` tanto na chave SpEL quanto no cálculo de `dataAlvo`, evitando divergência de chave de cache entre 21h00 e 23h59 BRT em containers Alpine (UTC).

##### ANTES (Código Atual — Linhas 83 a 93)
```java
    @Transactional(readOnly = true)
    @Cacheable(value = CacheNames.CERTIFICADOS_A_VENCER, key = "T(java.time.LocalDate).now().toString()")
    public List<ProcuradorResponseDTO> listarCertificadosProximosDoVencimento() {
        LocalDate dataAlvo = LocalDate.now().plusDays(7);
        LocalDateTime inicioDia = dataAlvo.atStartOfDay();
        LocalDateTime fimDia = dataAlvo.atTime(LocalTime.MAX);

        return procuradorRepository.findCertificadosExpirandoEntre(inicioDia, fimDia)
                .stream()
                .toList();
    }
```

##### DEPOIS (Código Refatorado — Import + Constante + Linhas 83 a 93)
```java
// [FASE 1 - F-08] REFATORAÇÃO: Início - Import ZoneId
import java.time.ZoneId;
// [FASE 1 - F-08] REFATORAÇÃO: Fim
```

```java
    // [FASE 1 - F-08] REFATORAÇÃO: Início - Constante de fuso horário institucional
    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");
    // [FASE 1 - F-08] REFATORAÇÃO: Fim
```

```java
    @Transactional(readOnly = true)
    // [FASE 1 - F-08] REFATORAÇÃO: Início - Fixa America/Sao_Paulo na chave SpEL e no LocalDate.now()
    @Cacheable(
            value = CacheNames.CERTIFICADOS_A_VENCER,
            key = "T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).toString()"
    )
    public List<ProcuradorResponseDTO> listarCertificadosProximosDoVencimento() {
        LocalDate dataAlvo = LocalDate.now(ZONE_BR).plusDays(7);
        LocalDateTime inicioDia = dataAlvo.atStartOfDay();
        LocalDateTime fimDia = dataAlvo.atTime(LocalTime.MAX);

        return procuradorRepository.findCertificadosExpirandoEntre(inicioDia, fimDia)
                .stream()
                .toList();
    }
    // [FASE 1 - F-08] REFATORAÇÃO: Fim
```

---

### Item F-09 — Fechamento de `InputStream` (`try-with-resources`) e Ordem Segura de Substituição de Foto

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/DocumentoStorageService.java`
- **Item:** `F-09`
- **Linhas originais:** `39 a 54`
- **Bug real detectado:** A linha 41 abre `try (InputStream inputStream = file.getInputStream())`, mas a linha 46 chama `.stream(file.getInputStream(), ...)` novamente, abrindo um segundo stream nunca fechado!

##### ANTES (Código Atual — Linhas 39 a 54)
```java
    public void upload(MultipartFile file, String path) throws IOException {
        try {
            try (InputStream inputStream = file.getInputStream()) {
                minioClient.putObject(
                        PutObjectArgs.builder()
                                .bucket(minioConfig.getBucketName())
                                .object(path)
                                .stream(file.getInputStream(), file.getSize(), -1L)
                                .contentType(file.getContentType())
                                .build()
                );
            }
        } catch (Exception e) {
            throw new IOException("Falha ao gravar o arquivo no MinIO: " + path, e);
        }
    }
```

##### DEPOIS (Código Refatorado — Linhas 39 a 54)
```java
    // [FASE 1 - F-09] REFATORAÇÃO: Início - Passa o inputStream gerenciado pelo try-with-resources (elimina abertura dupla e vazamento de descritor)
    public void upload(MultipartFile file, String path) throws IOException {
        try (InputStream inputStream = file.getInputStream()) {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(minioConfig.getBucketName())
                            .object(path)
                            .stream(inputStream, file.getSize(), -1L)
                            .contentType(file.getContentType())
                            .build()
            );
        } catch (Exception e) {
            throw new IOException("Falha ao gravar o arquivo no MinIO: " + path, e);
        }
    }
    // [FASE 1 - F-09] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/DocumentoOrquestradorService.java`
- **Item:** `F-09`
- **Linhas originais:** `7 a 10` e `81 a 102`
- **Motivo:** Fechar `file.getInputStream()` com `try-with-resources` usando `readNBytes(4)` e charset explícito `StandardCharsets.US_ASCII`.

##### ANTES (Código Atual — Linhas 81 a 102)
```java
    private void validateFile(MultipartFile file) throws IOException {
        // 1. Regra de Negócio: Validação de Extensão
        if (!"application/pdf".equalsIgnoreCase(file.getContentType())) {
            throw new BusinessException("O arquivo '" + file.getOriginalFilename() + "' não é um PDF válido.");
        }

        // 2. Regra de Negócio: Validação de Magic Numbers
        byte[] header = new byte[4];
        try {
            file.getInputStream().read(header);

            String magicNumber = new String(header);

            if (!magicNumber.equals("%PDF")) {
                throw new BusinessException(
                        "O arquivo '" + file.getOriginalFilename() + "' não é um PDF válido ou está corrompido."
                );
            }
        } catch (IOException e) {
            throw new BusinessException("Erro ao ler o arquivo '" + file.getOriginalFilename() + "'.");
        }
    }
```

##### DEPOIS (Código Refatorado — Novos imports + Linhas 81 a 102)
```java
// [FASE 1 - F-09] REFATORAÇÃO: Início - Imports para InputStream e StandardCharsets
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
// [FASE 1 - F-09] REFATORAÇÃO: Fim
```

```java
    private void validateFile(MultipartFile file) {
        // 1. Regra de Negócio: Validação de Content-Type
        if (!"application/pdf".equalsIgnoreCase(file.getContentType())) {
            throw new BusinessException("O arquivo '" + file.getOriginalFilename() + "' não é um PDF válido.");
        }

        // [FASE 1 - F-09] REFATORAÇÃO: Início - try-with-resources + readNBytes(4) + charset explícito US_ASCII
        try (InputStream is = file.getInputStream()) {
            byte[] header = is.readNBytes(4);
            String magicNumber = new String(header, StandardCharsets.US_ASCII);

            if (header.length < 4 || !"%PDF".equals(magicNumber)) {
                throw new BusinessException(
                        "O arquivo '" + file.getOriginalFilename() + "' não é um PDF válido ou está corrompido."
                );
            }
        } catch (IOException e) {
            throw new BusinessException("Erro ao ler o arquivo '" + file.getOriginalFilename() + "'.");
        }
        // [FASE 1 - F-09] REFATORAÇÃO: Fim
    }
```

*(Nota: a inversão da ordem destrutiva e o uso de `readNBytes(4)` em `InventarioService.java` estão consolidados de forma única com a remoção de `@Transactional` durante o I/O de MinIO no **Lote 3 / Item F-19** abaixo, evitando edição duplicada do mesmo método.)*

---

### Item F-11 — Hardening do `Dockerfile` e *Graceful Shutdown* em `application.yml`

#### [REFATORADO] `Dockerfile`
- **Item:** `F-11`
- **Linhas originais:** `11 a 17`
- **Motivo:** Executar como usuário não-root (`appuser:appgroup`), usar `exec java -XX:MaxRAMPercentage=75.0` para propagação direta de `SIGTERM` à JVM e adicionar `HEALTHCHECK` apontando para `/actuator/health/readiness` (permitido no `SecurityConfig`).

##### ANTES (Código Atual — Linhas 11 a 17)
```dockerfile
# Estágio 2: Run
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=builder /app/target/*.jar app.jar
# O Spring Boot expõe a porta 8080 por padrão
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
```

##### DEPOIS (Código Refatorado — `Dockerfile` completo)
```dockerfile
# Estágio 1: Build
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app
COPY .mvn/ .mvn
COPY mvnw pom.xml ./
RUN ./mvnw dependency:go-offline
COPY src ./src
RUN ./mvnw clean package -DskipTests

# Estágio 2: Run
FROM eclipse-temurin:21-jre-alpine
# [FASE 1 - F-11] REFATORAÇÃO: Início - Criação de usuário não-root, permissões mínimas, HEALTHCHECK e exec com MaxRAMPercentage
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=builder --chown=appuser:appgroup /app/target/*.jar /app/app.jar
USER appuser
ENV JAVA_OPTS=""
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/readiness || exit 1
ENTRYPOINT ["sh", "-c", "exec java -XX:MaxRAMPercentage=75.0 $JAVA_OPTS -jar /app/app.jar"]
# [FASE 1 - F-11] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/resources/application.yml`
- **Item:** `F-11`
- **Linhas originais:** `1 a 37`
- **Motivo:** Ativar `server.shutdown: graceful`, configurar `spring.lifecycle.timeout-per-shutdown-phase: 30s` (drenagem limpa de requisições HTTP e conexões SSE ao receber `SIGTERM`) e garantir `management.endpoint.health.probes.enabled: true` na base para que `/actuator/health/readiness` e `/actuator/health/liveness` existam em qualquer profile.

##### ANTES (Código Atual — Linhas 24 a 37)
```yaml
server:
  tomcat:
    max-swallow-size: -1  # O valor -1 diz ao Tomcat para nunca fechar a conexão de forma abrupta
  compression:
    enabled: true
    mime-types: text/html, text/xml, text/plain, application/json, application/xml, text/css, text/javascript, application/javascript

# configuração para o Actuator
management:
  endpoint:
    health:
      show-details: when_authorized
      show-components: when_authorized
```

##### DEPOIS (Código Refatorado — `application.yml`)
```yaml
spring:
  application:
    name: cad_pgm_api
  profiles:
    default: dev
  threads:
    virtual:
      enabled: true
  # [FASE 1 - F-11] REFATORAÇÃO: Início - Tempo máximo para drenagem limpa de requisições ativas no shutdown
  lifecycle:
    timeout-per-shutdown-phase: 30s
  # [FASE 1 - F-11] REFATORAÇÃO: Fim
  jpa:
    open-in-view: false
  flyway:
    enabled: true
    baseline-on-migrate: true
    baseline-version: 1
  servlet:
    multipart:
      max-file-size: 1536KB
      max-request-size: 20480KB
  data:
    web:
      pageable:
        default-page-size: 20
        max-page-size: 100

server:
  # [FASE 1 - F-11] REFATORAÇÃO: Início - Habilita graceful shutdown no Tomcat ao receber SIGTERM
  shutdown: graceful
  # [FASE 1 - F-11] REFATORAÇÃO: Fim
  tomcat:
    max-swallow-size: -1
  compression:
    enabled: true
    mime-types: text/html, text/xml, text/plain, application/json, application/xml, text/css, text/javascript, application/javascript

management:
  endpoint:
    health:
      show-details: when_authorized
      show-components: when_authorized
      # [FASE 1 - F-11] REFATORAÇÃO: Início - Garante endpoints /actuator/health/liveness e /readiness habilitados globalmente
      probes:
        enabled: true
      # [FASE 1 - F-11] REFATORAÇÃO: Fim
```

---

### Item F-12 — Limpeza de `javers-core`, Classes Mortas, `AsyncConfig` com Virtual Threads e Padronizações

#### [REFATORADO] `pom.xml`
- **Item:** `F-12`
- **Linhas originais:** `126 a 131`
- **Verificação:** Varredura completa em `src/` confirmou **zero** referências a `org.javers` / `javers`.

##### ANTES (Código Atual — Linhas 122 a 135)
```xml
        <dependency>
            <groupId>com.auth0</groupId>
            <artifactId>java-jwt</artifactId>
            <version>4.6.0</version>
        </dependency>
        <dependency>
            <groupId>org.javers</groupId>
            <artifactId>javers-core</artifactId>
            <version>7.11.7</version>
        </dependency>
        <dependency>
            <groupId>io.minio</groupId>
            <artifactId>minio</artifactId>
            <version>9.0.3</version>
        </dependency>
```

##### DEPOIS (Código Refatorado — Linhas 122 a 135)
```xml
        <dependency>
            <groupId>com.auth0</groupId>
            <artifactId>java-jwt</artifactId>
            <version>4.6.0</version>
        </dependency>
        <!-- [FASE 1 - F-12] REFATORAÇÃO: Removida dependência morta org.javers:javers-core:7.11.7 (0 usos no código) -->
        <dependency>
            <groupId>io.minio</groupId>
            <artifactId>minio</artifactId>
            <version>9.0.3</version>
        </dependency>
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/audit/mappers/AuditLogMapper.java`
- **Item:** `F-12`
- **Linhas originais:** `1 a 13`
- **Motivo:** Verificado em `AuditService.java:101` que apenas `mapper.toDto(AuditLog)` é invocado em toda a aplicação. Desacoplar `AuditLogMapper` de `BaseMapper<AuditLog, AuditLogRequestDTO, AuditLogResponseDTO>` permite remover a classe morta `AuditLogRequestDTO` com zero erro de compilação.

##### ANTES (Código Atual — Linhas 1 a 13)
```java
package br.gov.rn.natal.cadpgmapi.audit.mappers;

import br.gov.rn.natal.cadpgmapi.audit.dtos.AuditLogRequestDTO;
import br.gov.rn.natal.cadpgmapi.audit.dtos.AuditLogResponseDTO;
import br.gov.rn.natal.cadpgmapi.audit.entities.AuditLog;
import br.gov.rn.natal.cadpgmapi.mapper.generic.BaseMapper;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AuditLogMapper extends BaseMapper<AuditLog, AuditLogRequestDTO, AuditLogResponseDTO> {
}
```

##### DEPOIS (Código Refatorado — Linhas 1 a 14)
```java
package br.gov.rn.natal.cadpgmapi.audit.mappers;

// [FASE 1 - F-12] REFATORAÇÃO: Início - Remove acoplamento com BaseMapper e AuditLogRequestDTO (AuditLog é somente leitura via API)
import br.gov.rn.natal.cadpgmapi.audit.dtos.AuditLogResponseDTO;
import br.gov.rn.natal.cadpgmapi.audit.entities.AuditLog;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AuditLogMapper {

    AuditLogResponseDTO toDto(AuditLog entity);
}
// [FASE 1 - F-12] REFATORAÇÃO: Fim
```

#### [REMOVIDO] 5 Classes Mortas (Executar após refatorar `AuditLogMapper` e limpar os imports de `UsuarioService`)
1. `src/main/java/br/gov/rn/natal/cadpgmapi/auth/mappers/RegisterUserMapper.java`
2. `src/main/java/br/gov/rn/natal/cadpgmapi/dto/request/UsuarioRegisterRequestDTO.java`
3. `src/main/java/br/gov/rn/natal/cadpgmapi/dto/response/UsuarioRegisterResponseDTO.java`
4. `src/main/java/br/gov/rn/natal/cadpgmapi/mapper/UsuarioUpdateMapper.java`
5. `src/main/java/br/gov/rn/natal/cadpgmapi/audit/dtos/AuditLogRequestDTO.java`

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/config/AsyncConfig.java`
- **Item:** `F-12`
- **Linhas originais:** `1 a 37`
- **Motivo:** Substituir `ThreadPoolTaskExecutor` (threads de plataforma fixas) por `SimpleAsyncTaskExecutor` com `setVirtualThreads(true)`, `setConcurrencyLimit(50)` (limita concorrência assíncrona em função do pool HikariCP de 20 conexões em produção, evitando exaustão de conexões por `AuditLogListener` e `ChamadoNotificationListener`) e `setTaskTerminationTimeout(30_000L)` (drenagem limpa alinhada ao *graceful shutdown* de F-11).

##### ANTES (Código Atual — Linhas 1 a 37)
```java
package br.gov.rn.natal.cadpgmapi.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig {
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
}
```

##### DEPOIS (Código Refatorado — `AsyncConfig.java` completo)
```java
package br.gov.rn.natal.cadpgmapi.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
// [FASE 1 - F-12] REFATORAÇÃO: Início - Substitui ThreadPoolTaskExecutor por SimpleAsyncTaskExecutor com Virtual Threads
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;

@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * Executor @Async("asyncExecutor") alinhado às Virtual Threads do Java 21 (spring.threads.virtual.enabled=true).
     * - setConcurrencyLimit(50): protege o pool HikariCP (20 conexões em prod) contra rajadas assíncronas.
     * - setTaskTerminationTimeout(30_000L): aguarda até 30s no graceful shutdown antes de encerrar a JVM.
     */
    @Bean(name = "asyncExecutor")
    public TaskExecutor asyncExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("async-vt-");
        executor.setVirtualThreads(true);
        executor.setConcurrencyLimit(50);
        executor.setTaskTerminationTimeout(30_000L);
        return executor;
    }
}
// [FASE 1 - F-12] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] Padronização de Nulabilidade (`org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull`)
- **Item:** `F-12`
- **Escopo verificado por varredura global:** Existem exatamente **8 arquivos** utilizando `org.jetbrains.annotations.NotNull`. Um já foi atualizado acima (`AuthenticatedUserPrincipal.java`) e outro será atualizado com F-19 (`ChamadoManutencaoRepository.java`). Os 6 arquivos restantes seguem a mesma substituição cirúrgica:

| Arquivo | Linha do Import | Linhas das Anotações | Substituição |
| :--- | :---: | :---: | :--- |
| `src/main/java/br/gov/rn/natal/cadpgmapi/auth/service/AuthenticationService.java` | `5` | `17, 19` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |
| `src/main/java/br/gov/rn/natal/cadpgmapi/config/EtagConfig.java` | `4` | `15` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |
| `src/main/java/br/gov/rn/natal/cadpgmapi/config/NormalizedCollectionKeyGenerator.java` | `3` | `15, 17` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |
| `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/SubcategoriaRepository.java` | `4` | `23, 26` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |
| `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/TipoServicoRepository.java` | `4` | `31, 34` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |
| `src/main/java/br/gov/rn/natal/cadpgmapi/repository/UsuarioRepository.java` | `6` | `26, 29, 31, 34` | `org.jetbrains.annotations.NotNull` -> `org.jspecify.annotations.NonNull` (`@NotNull` -> `@NonNull`) |

Exemplo de aplicação (idêntico nos 6 arquivos acima — demonstrado em `AuthenticationService.java` e `UsuarioRepository.java`):

```java
// Exemplo 1 — AuthenticationService.java (Linhas 5 e 17-19):
// [FASE 1 - F-12] REFATORAÇÃO: Início - Padronização para JSpecify @NonNull
import org.jspecify.annotations.NonNull;
// [FASE 1 - F-12] REFATORAÇÃO: Fim
...
    // [FASE 1 - F-12] REFATORAÇÃO: Início
    @NonNull
    @Override
    public UserDetails loadUserByUsername(@NonNull String username) throws UsernameNotFoundException {
    // [FASE 1 - F-12] REFATORAÇÃO: Fim
```

```java
// Exemplo 2 — UsuarioRepository.java (Linhas 6 e 26-34):
// [FASE 1 - F-12] REFATORAÇÃO: Início - Padronização para JSpecify @NonNull
import org.jspecify.annotations.NonNull;
// [FASE 1 - F-12] REFATORAÇÃO: Fim
...
    // [FASE 1 - F-12] REFATORAÇÃO: Início
    @NonNull
    @Override
    @EntityGraph(attributePaths = {"permissions", "servidor"})
    Optional<Usuario> findById(@NonNull Integer id);

    @NonNull
    @Override
    @EntityGraph(attributePaths = {"permissions", "servidor"})
    Page<Usuario> findAll(@NonNull Specification<Usuario> spec, @NonNull Pageable pageable);
    // [FASE 1 - F-12] REFATORAÇÃO: Fim
```

*(Nota: a troca de `Collectors.toList()` por `.toList()` em `ServidorDocumentoService.java:73` está consolidada na refatoração completa de `ServidorDocumentoService.java` no **Lote 3 / Item F-19**.)*

---

## LOTE 3 — Concorrência sem Pinning (Virtual Threads), Queries Agregadas e I/O fora de `@Transactional` (`F-18`, `F-19`)

---

### Item F-18 — Geração Atômica de Protocolo no MariaDB (Eliminação de `synchronized` / *Virtual Thread Pinning*)

#### [NOVO] `src/main/resources/db/migration/V25__create_table_chamado_protocolo_sequencia.sql`
- **Item:** `F-18`
- **Objetivo:** Criar tabela contadora diária no MariaDB para geração atômica O(1) de protocolos na máscara `MAN-yyyyMMdd-0001`, incluindo carga inicial (*seed*) segura para preservar a continuidade dos protocolos já abertos no dia da implantação (sem risco de colisão em `uk_chamado_protocolo`).

```sql
-- [FASE 1 - F-18] Tabela contadora diária para geração atômica de protocolos de manutenção (MAN-yyyyMMdd-0001).
-- Elimina synchronized em memória (Virtual Thread Pinning no Java 21) e race condition sob concorrência/multi-instância.
CREATE TABLE `chamado_protocolo_sequencia` (
    `data_referencia` DATE NOT NULL,
    `ultimo_numero` BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (`data_referencia`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_uca1400_ai_ci;

-- Preserva a continuidade da numeração caso já existam chamados abertos na data da implantação
INSERT INTO `chamado_protocolo_sequencia` (`data_referencia`, `ultimo_numero`)
SELECT
    DATE(`criado_em`) AS data_ref,
    GREATEST(
        COUNT(*),
        COALESCE(MAX(CAST(SUBSTRING_INDEX(`protocolo`, '-', -1) AS UNSIGNED)), 0)
    ) AS max_seq
FROM `chamado_manutencao`
WHERE `criado_em` >= CURRENT_DATE()
GROUP BY DATE(`criado_em`)
ON DUPLICATE KEY UPDATE `ultimo_numero` = GREATEST(`ultimo_numero`, VALUES(`ultimo_numero`));
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoProtocoloGenerator.java`
- **Item:** `F-18`
- **Objetivo:** Componente dedicado executando `INSERT ... ON DUPLICATE KEY UPDATE ultimo_numero = LAST_INSERT_ID(ultimo_numero + 1)` + `SELECT LAST_INSERT_ID()` em transação própria ultra-curta (`Propagation.REQUIRES_NEW`) via `JdbcTemplate`. O lock de linha InnoDB dura sub-milissegundos, é liberado imediatamente ao commitar e funciona tanto sob Virtual Threads quanto com múltiplas réplicas da API.

```java
package br.gov.rn.natal.cadpgmapi.manutencao.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * [FASE 1 - F-18] Gerador atômico de protocolo diário (MAN-yyyyMMdd-0001) no MariaDB.
 * - Sem synchronized -> zero Virtual Thread Pinning no Java 21.
 * - Propagation.REQUIRES_NEW -> o lock InnoDB na linha do dia é liberado em < 1 ms,
 *   independentemente da duração da transação de abertura do chamado.
 * - Multi-instância seguro -> não depende de estado em memória local da JVM.
 */
@Service
@RequiredArgsConstructor
public class ChamadoProtocoloGenerator {

    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_BASE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE; // yyyyMMdd

    private final JdbcTemplate jdbcTemplate;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String gerarProximoProtocolo() {
        LocalDate hoje = LocalDate.now(ZONE_BR);

        jdbcTemplate.update(
                """
                INSERT INTO chamado_protocolo_sequencia (data_referencia, ultimo_numero)
                VALUES (?, LAST_INSERT_ID(1))
                ON DUPLICATE KEY UPDATE ultimo_numero = LAST_INSERT_ID(ultimo_numero + 1)
                """,
                Date.valueOf(hoje)
        );

        Long sequencial = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (sequencial == null || sequencial <= 0) {
            throw new IllegalStateException("Falha ao obter sequencial atômico para protocolo de manutenção.");
        }

        return String.format("MAN-%s-%04d", hoje.format(DATA_BASE_FORMATTER), sequencial);
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoManutencaoService.java` (Parte F-18)
- **Item:** `F-18` (além do ajuste de texto em `atualizarDadosAdministrativos` listado no Item F-07)
- **Linhas originais:** `48 a 58`, `149 a 152` e `813 a 819`

##### ANTES (Código Atual — Linhas 55-57, 149-151 e 813-819)
```java
    private final RequisicaoEcidadeService requisicaoEcidadeService;
    private final ApplicationEventPublisher eventPublisher;
...
        // 5. Persistência do Chamado com os novos campos
        String protocolo = gerarProtocoloUnico();
...
    // Gera um número único para o registro de protocolo
    private synchronized String gerarProtocoloUnico() {
        LocalDateTime agora = LocalDateTime.now();
        String dataBase = agora.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        long sequencialDia = chamadoRepository.countChamadosCriadosApos(LocalDate.now().atStartOfDay()) + 1;
        return String.format("MAN-%s-%04d", dataBase, sequencialDia);
    }
```

##### DEPOIS (Código Refatorado — `ChamadoManutencaoService.java`)
```java
    private final RequisicaoEcidadeService requisicaoEcidadeService;
    private final ApplicationEventPublisher eventPublisher;
    // [FASE 1 - F-18] REFATORAÇÃO: Início - Injeção do gerador atômico de protocolo via @RequiredArgsConstructor
    private final ChamadoProtocoloGenerator protocoloGenerator;
    // [FASE 1 - F-18] REFATORAÇÃO: Fim
```

```java
        // 5. Persistência do Chamado com os novos campos
        // [FASE 1 - F-18] REFATORAÇÃO: Início - Gera protocolo atômico no MariaDB sem synchronized (sem Virtual Thread Pinning)
        String protocolo = protocoloGenerator.gerarProximoProtocolo();
        // [FASE 1 - F-18] REFATORAÇÃO: Fim
```

```java
    // [FASE 1 - F-18] REFATORAÇÃO: Removido método privado 'synchronized String gerarProtocoloUnico()' (linhas 813-819).
    // A geração foi delegada para ChamadoProtocoloGenerator.gerarProximoProtocolo().
```

---

### Item F-19 — Query Agregada no Dashboard de Manutenção, I/O de MinIO fora de `@Transactional` e `MinioConfig` Resiliente

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/dto/response/MetricasTempoProjection.java`
- **Item:** `F-19`
- **Objetivo:** Projeção de interface Spring Data JPA para receber em uma única linha agregada do MariaDB (`~100 bytes`) as médias e contagens de tempo de resposta e resolução, eliminando o `findAll(spec)` em memória no `DashboardManutencaoService`.

```java
package br.gov.rn.natal.cadpgmapi.manutencao.dto.response;

/**
 * [FASE 1 - F-19] Projeção leve retornada pela agregação nativa no MariaDB
 * para cálculo de tempo médio de resposta e resolução sem carregar entidades em memória.
 */
public interface MetricasTempoProjection {

    Double getMediaRespostaHoras();

    Long getQtdChamadosTempoResposta();

    Double getMediaResolucaoHoras();

    Long getQtdChamadosTempoResolucao();
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/repository/ChamadoManutencaoRepository.java`
- **Itens Consolidados:** `F-12` (`@NotNull` -> `@NonNull`) + `F-18` (remoção do método obsoleto `countChamadosCriadosApos`) + `F-19` (nova query nativa agregada `calcularMetricasTempoNoPeriodo`)
- **Linhas originais:** `5 a 10`, `62 a 80` e `113 a 120`

##### ANTES (Código Atual — Trechos em `ChamadoManutencaoRepository.java`)
```java
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ResumoChamadosResponsavelResponseDTO;
import org.jetbrains.annotations.NotNull;
...
    @NotNull
    @Override
    @EntityGraph(attributePaths = { ... })
    Page<ChamadoManutencao> findAll(@NotNull Specification<ChamadoManutencao> spec, @NotNull Pageable pageable);

    boolean existsBySalaId(Integer salaId);

    @Query("SELECT COUNT(c) FROM ChamadoManutencao c WHERE c.criadoEm >= :inicioDoDia")
    long countChamadosCriadosApos(@Param("inicioDoDia") LocalDateTime inicioDoDia);
```

##### DEPOIS (Código Refatorado — Trechos em `ChamadoManutencaoRepository.java`)
```java
// [FASE 1 - F-12 / F-19] REFATORAÇÃO: Início - Importa MetricasTempoProjection e troca @NotNull por JSpecify @NonNull
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.MetricasTempoProjection;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ResumoChamadosResponsavelResponseDTO;
import org.jspecify.annotations.NonNull;
// [FASE 1 - F-12 / F-19] REFATORAÇÃO: Fim
```

```java
    // [FASE 1 - F-12] REFATORAÇÃO: Início - @NotNull -> @NonNull
    @NonNull
    @Override
    @EntityGraph(attributePaths = {
            "solicitante",
            "solicitante.servidor",
            "responsavel",
            "responsavel.servidor",
            "sala",
            "categoria",
            "tipoServico"
    })
    Page<ChamadoManutencao> findAll(@NonNull Specification<ChamadoManutencao> spec, @NonNull Pageable pageable);
    // [FASE 1 - F-12] REFATORAÇÃO: Fim

    boolean existsBySalaId(Integer salaId);

    // [FASE 1 - F-18] REFATORAÇÃO: Removido countChamadosCriadosApos (substituído por ChamadoProtocoloGenerator)
```

```java
    // [FASE 1 - F-19] REFATORAÇÃO: Início - Agregação O(1) de tempos médios direto no MariaDB
    // TIMESTAMPDIFF(HOUR, inicio, fim) reproduz exatamente a semântica inteira de Duration.between(inicio, fim).toHours().
    // Quando não há chamados elegíveis no período, AVG(...) retorna NULL e COALESCE(SUM(...), 0) retorna 0.
    @Query(value = """
        SELECT
            AVG(
                CASE
                    WHEN c.atribuido_em IS NOT NULL
                         AND (c.cancelado_em IS NULL OR c.cancelado_em > c.atribuido_em)
                    THEN TIMESTAMPDIFF(HOUR, c.criado_em, c.atribuido_em)
                END
            ) AS mediaRespostaHoras,
            COALESCE(SUM(
                CASE
                    WHEN c.atribuido_em IS NOT NULL
                         AND (c.cancelado_em IS NULL OR c.cancelado_em > c.atribuido_em)
                    THEN 1 ELSE 0
                END
            ), 0) AS qtdChamadosTempoResposta,
            AVG(
                CASE
                    WHEN c.concluido_em IS NOT NULL
                         AND c.estado = 'CONCLUIDO'
                    THEN TIMESTAMPDIFF(HOUR, c.criado_em, c.concluido_em)
                END
            ) AS mediaResolucaoHoras,
            COALESCE(SUM(
                CASE
                    WHEN c.concluido_em IS NOT NULL
                         AND c.estado = 'CONCLUIDO'
                    THEN 1 ELSE 0
                END
            ), 0) AS qtdChamadosTempoResolucao
        FROM chamado_manutencao c
        WHERE c.criado_em BETWEEN :inicio AND :fim
    """, nativeQuery = true)
    MetricasTempoProjection calcularMetricasTempoNoPeriodo(
            @Param("inicio") LocalDateTime inicio,
            @Param("fim") LocalDateTime fim
    );
    // [FASE 1 - F-19] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/DashboardManutencaoService.java`
- **Item:** `F-19`
- **Linhas originais:** `1 a 83` (classe completa)
- **Motivo:** Eliminar `chamadoRepository.findAll(...)` (que carregava todas as entidades `ChamadoManutencao` do período na heap apenas para calcular duas médias), substituindo por `calcularMetricasTempoNoPeriodo(inicio, fim)`, preservando 100% os valores e o contrato do `DashboardManutencaoResponseDTO` e padronizando o fuso `America/Sao_Paulo`.

##### ANTES (Código Atual — Linhas 46 a 82)
```java
        List<ChamadoManutencao> chamadosPeriodo = chamadoRepository.findAll((root, query, cb) ->
                cb.between(root.get("criadoEm"), inicio, fim)
        );

        List<Long> temposRespostaHoras = chamadosPeriodo.stream()
                .filter(c -> c.getAtribuidoEm() != null && (c.getCanceladoEm() == null || c.getCanceladoEm().isAfter(c.getAtribuidoEm())))
                .map(c -> Duration.between(c.getCriadoEm(), c.getAtribuidoEm()).toHours())
                .toList();

        Double mediaResposta = temposRespostaHoras.isEmpty() ? null :
                temposRespostaHoras.stream().mapToLong(Long::longValue).average().orElse(0.0);

        List<Long> temposResolucaoHoras = chamadosPeriodo.stream()
                .filter(c -> c.getConcluidoEm() != null && c.getEstado() == EstadoChamado.CONCLUIDO)
                .map(c -> Duration.between(c.getCriadoEm(), c.getConcluidoEm()).toHours())
                .toList();

        Double mediaResolucao = temposResolucaoHoras.isEmpty() ? null :
                temposResolucaoHoras.stream().mapToLong(Long::longValue).average().orElse(0.0);

        return new DashboardManutencaoResponseDTO(
                totalAbertos,
                totalConcluidos,
                totalCancelados,
                mediaResposta,
                temposRespostaHoras.size(),
                mediaResolucao,
                temposResolucaoHoras.size(),
                volumeTipo,
                volumeCategoria,
                volumeEstado
        );
```

##### DEPOIS (Código Refatorado Completo — `DashboardManutencaoService.java`)
```java
package br.gov.rn.natal.cadpgmapi.manutencao.service;

import br.gov.rn.natal.cadpgmapi.config.CacheNames;
import br.gov.rn.natal.cadpgmapi.manutencao.domain.enums.EstadoChamado;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.DashboardManutencaoResponseDTO;
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.ItemAgrupadoDTO;
// [FASE 1 - F-19] REFATORAÇÃO: Início - Importa projeção agregada e ZoneId (removidos ChamadoManutencao e Duration)
import br.gov.rn.natal.cadpgmapi.manutencao.dto.response.MetricasTempoProjection;
import br.gov.rn.natal.cadpgmapi.manutencao.repository.ChamadoManutencaoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
// [FASE 1 - F-19] REFATORAÇÃO: Fim

@Service
@RequiredArgsConstructor
public class DashboardManutencaoService {

    // [FASE 1 - F-19] REFATORAÇÃO: Início - Fuso horário institucional para janela default do dashboard
    private static final ZoneId ZONE_BR = ZoneId.of("America/Sao_Paulo");
    // [FASE 1 - F-19] REFATORAÇÃO: Fim

    private final ChamadoManutencaoRepository chamadoRepository;

    @Transactional(readOnly = true)
    // [FASE 1 - F-19] REFATORAÇÃO: Início - Alinha chave SpEL ao fuso America/Sao_Paulo
    @Cacheable(
            value = CacheNames.MANUTENCAO_DASHBOARD,
            key = "{'dashboard', #inicioFiltro != null ? #inicioFiltro.toString() : " +
                    "T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).minusMonths(1).toString(), " +
                    "#fimFiltro != null ? #fimFiltro.toString() : 'hoje:' + " +
                    "T(java.time.LocalDate).now(T(java.time.ZoneId).of('America/Sao_Paulo')).toString()}"
    )
    // [FASE 1 - F-19] REFATORAÇÃO: Fim
    public DashboardManutencaoResponseDTO gerarDashboard(LocalDate inicioFiltro, LocalDate fimFiltro) {
        LocalDateTime inicio = (inicioFiltro != null)
                ? inicioFiltro.atStartOfDay()
                : LocalDate.now(ZONE_BR).minusMonths(1).atStartOfDay();
        LocalDateTime fim = (fimFiltro != null)
                ? fimFiltro.atTime(23, 59, 59)
                : LocalDateTime.now(ZONE_BR);

        long totalAbertos = chamadoRepository.countTotalNoPeriodo(inicio, fim);
        long totalConcluidos = chamadoRepository.countPorEstadoNoPeriodo(inicio, fim, EstadoChamado.CONCLUIDO);
        long totalCancelados = chamadoRepository.countPorEstadoNoPeriodo(inicio, fim, EstadoChamado.CANCELADO);

        // Agrupamentos
        List<ItemAgrupadoDTO> volumeTipo = chamadoRepository.aggregateVolumePorTipo(inicio, fim);
        List<ItemAgrupadoDTO> volumeCategoria = chamadoRepository.aggregateVolumePorCategoria(inicio, fim);
        List<ItemAgrupadoDTO> volumeEstado = chamadoRepository.aggregateVolumePorEstado(inicio, fim);

        // [FASE 1 - F-19] REFATORAÇÃO: Início - Substitui findAll() em memória por projeção agregada O(1) no MariaDB
        MetricasTempoProjection metricas = chamadoRepository.calcularMetricasTempoNoPeriodo(inicio, fim);

        long qtdResposta = (metricas != null && metricas.getQtdChamadosTempoResposta() != null)
                ? metricas.getQtdChamadosTempoResposta()
                : 0L;
        Double mediaResposta = (qtdResposta > 0 && metricas != null)
                ? metricas.getMediaRespostaHoras()
                : null;

        long qtdResolucao = (metricas != null && metricas.getQtdChamadosTempoResolucao() != null)
                ? metricas.getQtdChamadosTempoResolucao()
                : 0L;
        Double mediaResolucao = (qtdResolucao > 0 && metricas != null)
                ? metricas.getMediaResolucaoHoras()
                : null;

        return new DashboardManutencaoResponseDTO(
                totalAbertos,
                totalConcluidos,
                totalCancelados,
                mediaResposta,
                qtdResposta,
                mediaResolucao,
                qtdResolucao,
                volumeTipo,
                volumeCategoria,
                volumeEstado
        );
        // [FASE 1 - F-19] REFATORAÇÃO: Fim
    }
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/service/ServidorService.java` (Parte F-19 — `uploadProfilePicture` sem retenção de conexão)
- **Item:** `F-19`
- **Linhas originais:** `41 a 75` (construtor/campos) e `459 a 496` (`uploadProfilePicture`)
- **Fluxo seguro sem segurar conexão HikariCP:**
  1. Valida `file` e `detectImageFormat(file)` antes de qualquer conexão com BD.
  2. Transação curta de leitura (`transactionTemplate`): verifica existência do servidor (ativo ou excluído) e captura `nome` e `fotoAnterior`. **Conexão liberada.**
  3. Upload no MinIO com chave única (`fotos/perfil-{id}-{uuid8}.{ext}`) — **fora de qualquer transação** e sem sobrescrever a foto anterior.
  4. Transação curta de escrita (`transactionTemplate`): atualiza `photoPath`, persiste e publica `EntityChangeEvent(servidor)` (invalidando `SERVIDOR_PHOTO_PATH` no `AFTER_COMMIT`).
  5. Em caso de falha no banco: **compensação** removendo o novo arquivo recém-subido do MinIO (mantendo a foto anterior íntegra!).
  6. Após o commit bem-sucedido: remoção *best-effort* da `fotoAnterior` (se existir) fora da transação.

##### ANTES (Código Atual — Linhas 459 a 496)
```java
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Servidor")
    public void uploadProfilePicture(
            Integer servidorId,
            MultipartFile file
    ) throws IOException {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseGet(() -> servidorRepository.getExcludedById(servidorId)
                .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado para o ID informado.")));

        AuditContextHolder.setEntityName("Servidor");
        AuditContextHolder.setFriendlyId(servidor.getNome());
        AuditContextHolder.setLogDetalhes("Inclusão/Atualização da foto de perfil do servidor: "
                + servidor.getNome());

        String formatoImagem = detectImageFormat(file);
        String photoObjectName = "fotos/perfil-" + servidorId + "." + formatoImagem;

        storageService.upload(file, photoObjectName);

        servidor.setPhotoPath(photoObjectName);
        servidorRepository.save(servidor);

        this.eventPublisher.publishEvent(new EntityChangeEvent(servidor));
    }
```

##### DEPOIS (Código Refatorado — Novos imports, campo/construtor e `uploadProfilePicture`)
```java
// [FASE 1 - F-19] REFATORAÇÃO: Início - Imports para TransactionTemplate e SLF4J
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;
// [FASE 1 - F-19] REFATORAÇÃO: Fim
```

```java
// Campos e Construtor (Linhas 41 a 75):
    // [FASE 1 - F-19] REFATORAÇÃO: Início - Logger e TransactionTemplate para isolar I/O do MinIO de transações JPA
    private static final Logger log = LoggerFactory.getLogger(ServidorService.class);
    // [FASE 1 - F-19] REFATORAÇÃO: Fim

    private final ServidorRepository servidorRepository;
    private final SistemaRepository sistemaRepository;
    private final AliasRepository aliasRepository;
    private final ProcuradorRepository procuradorRepository;
    private final DocumentoStorageService storageService;
    private final SetorRepository setorRepository;
    private final StatusRepository statusRepository;
    private final EntityManager entityManager;
    private final UsuarioRepository usuarioRepository;
    // [FASE 1 - F-19] REFATORAÇÃO: Início
    private final TransactionTemplate transactionTemplate;
    // [FASE 1 - F-19] REFATORAÇÃO: Fim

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
            // [FASE 1 - F-19] REFATORAÇÃO: Início
            TransactionTemplate transactionTemplate
            // [FASE 1 - F-19] REFATORAÇÃO: Fim
    ) {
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
        // [FASE 1 - F-19] REFATORAÇÃO: Início
        this.transactionTemplate = transactionTemplate;
        // [FASE 1 - F-19] REFATORAÇÃO: Fim
    }
```

```java
    // [FASE 1 - F-19] REFATORAÇÃO: Início - Remove @Transactional do método externo; usa TransactionTemplate curto + compensação MinIO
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
                            .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado para o ID informado.")));
            return new ServidorFotoSnapshot(servidor.getNome(), servidor.getPhotoPath());
        });

        // 3. I/O de rede FORA da transação JPA (nome único evita sobrescrever a foto anterior antes do commit)
        String photoObjectName = "fotos/perfil-" + servidorId + "-"
                + UUID.randomUUID().toString().substring(0, 8) + "." + formatoImagem;
        storageService.upload(file, photoObjectName);

        // 4. Transação curta de escrita no banco + compensação MinIO se falhar
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Servidor servidor = servidorRepository.findById(servidorId)
                        .orElseGet(() -> servidorRepository.getExcludedById(servidorId)
                                .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado para o ID informado.")));
                servidor.setPhotoPath(photoObjectName);
                servidorRepository.save(servidor);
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

        // 6. Preenche contexto para o AuditAspect (@AfterReturning)
        AuditContextHolder.setEntityName("Servidor");
        AuditContextHolder.setFriendlyId(snapshot != null ? snapshot.nome() : String.valueOf(servidorId));
        AuditContextHolder.setLogDetalhes("Inclusão/Atualização da foto de perfil do servidor: "
                + (snapshot != null ? snapshot.nome() : servidorId));
    }
    // [FASE 1 - F-19] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/InventarioService.java` (Consolidado F-09 + F-19)
- **Itens Consolidados:** `F-09` (inversão da ordem destrutiva de substituição de foto + `readNBytes(4)` em `detectarFormatoImagem`) + `F-19` (retirar I/O de MinIO de `@Transactional` em `uploadFoto` e `removerFoto` via `TransactionTemplate` + compensação)
- **Linhas originais:** `21 a 44`, `189 a 259` e `298 a 314`

##### ANTES (Código Atual — Trechos em `InventarioService.java:189-258, 298-314`)
```java
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void uploadFoto(Integer id, MultipartFile file) throws IOException {
        ...
        // BUG F-09: remove foto anterior ANTES do novo upload!
        if (item.getFotoPath() != null && !item.getFotoPath().isBlank()) {
            try { storageService.remove(item.getFotoPath()); } catch (Exception ignored) {}
        }
        String objectName = ...;
        // BUG F-19: upload bloqueante DENTRO de @Transactional!
        storageService.upload(file, objectName);
        item.setFotoPath(objectName);
        inventarioRepository.save(item);
        ...
    }

    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void removerFoto(Integer id) throws IOException {
        Inventario item = obterEntidadePorId(id);
        String fotoAnterior = item.getFotoPath();
        if (item.getFotoPath() != null) {
            storageService.remove(item.getFotoPath()); // I/O DENTRO de @Transactional!
            item.setFotoPath(null);
            inventarioRepository.save(item);
            ...
        }
    }
```

##### DEPOIS (Código Refatorado — Imports, campos e métodos de foto em `InventarioService.java`)
```java
// [FASE 1 - F-09 / F-19] REFATORAÇÃO: Início - Imports para @Slf4j e TransactionTemplate
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
// [FASE 1 - F-09 / F-19] REFATORAÇÃO: Fim
```

```java
// [FASE 1 - F-19] REFATORAÇÃO: Início - Adiciona @Slf4j e injeta TransactionTemplate via @RequiredArgsConstructor
@Slf4j
@Service
@RequiredArgsConstructor
public class InventarioService {

    private final InventarioRepository inventarioRepository;
    private final TipoMovelService tipoMovelService;
    private final DescricaoCaracteristicaService descricaoService;
    private final SalaRepository salaRepository;
    private final DocumentoStorageService storageService;
    private final TransactionTemplate transactionTemplate;
// [FASE 1 - F-19] REFATORAÇÃO: Fim
```

```java
    // ==========================================
    //           GESTÃO DE FOTOS NO MinIO
    // ==========================================

    // [FASE 1 - F-09 / F-19] REFATORAÇÃO: Início - Ordem segura (Upload -> Commit BD -> Remove antiga) + I/O fora de @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void uploadFoto(Integer id, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Nenhum arquivo de imagem foi selecionado.");
        }

        // 1. Valida Magic Numbers antes de abrir conexão com o banco
        String formatoImagem = detectarFormatoImagem(file);

        // 2. Transação curta de leitura: valida existência e captura tombo e foto anterior
        record ItemFotoSnapshot(String numeroTombo, String fotoAnterior) {}
        ItemFotoSnapshot snapshot = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            Inventario item = obterEntidadePorId(id);
            return new ItemFotoSnapshot(item.getNumeroTombo(), item.getFotoPath());
        });

        // 3. Monta path único e executa UPLOAD NO MinIO PRIMEIRO (foto anterior permanece intacta se falhar!)
        String objectName = String.format("inventario/fotos/%s-%s.%s",
                snapshot.numeroTombo().replaceAll("[^a-zA-Z0-9_-]", "_"),
                UUID.randomUUID().toString().substring(0, 8),
                formatoImagem);
        storageService.upload(file, objectName);

        // 4. Transação curta de escrita no banco + compensação MinIO se o commit falhar
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Inventario item = obterEntidadePorId(id);
                item.setFotoPath(objectName);
                inventarioRepository.save(item);
            });
        } catch (RuntimeException ex) {
            try {
                storageService.remove(objectName);
            } catch (Exception cleanupEx) {
                log.warn("Falha ao remover objeto órfão '{}' do MinIO após rollback no item {}: {}",
                        objectName, id, cleanupEx.getMessage());
            }
            throw ex;
        }

        // 5. Remove a foto anterior do MinIO SOMENTE após o novo path estar confirmado no banco
        String fotoAnterior = snapshot.fotoAnterior();
        if (fotoAnterior != null && !fotoAnterior.isBlank() && !fotoAnterior.equals(objectName)) {
            try {
                storageService.remove(fotoAnterior);
            } catch (Exception cleanupEx) {
                log.warn("Não foi possível remover foto antiga '{}' do item {} no MinIO: {}",
                        fotoAnterior, id, cleanupEx.getMessage());
            }
        }

        // 6. Registra detalhes para auditoria (@Auditable)
        AuditContextHolder.setFriendlyId(snapshot.numeroTombo());
        AuditContextHolder.setLogDetalhes(String.format(
                "ATUALIZAÇÃO DE FOTO: %s foto do bem '%s'. [fotoPath: de '%s' para '%s']",
                (fotoAnterior == null || fotoAnterior.isBlank()) ? "Inclusão de" : "Substituição de",
                snapshot.numeroTombo(),
                (fotoAnterior == null || fotoAnterior.isBlank()) ? "Vazio" : fotoAnterior,
                objectName
        ));
    }

    @Transactional(readOnly = true)
    public String obterFotoPath(Integer id) {
        Inventario item = obterEntidadePorId(id);
        return item.getFotoPath();
    }

    @Auditable(action = AuditAction.UPDATE, entity = "Inventário de Mobiliário")
    public void removerFoto(Integer id) throws IOException {
        // 1. Transação curta: limpa referência no banco primeiro (evita referência quebrada caso MinIO oscile)
        record RemocaoFotoSnapshot(String numeroTombo, String fotoAnterior) {}
        RemocaoFotoSnapshot snapshot = transactionTemplate.execute(status -> {
            Inventario item = obterEntidadePorId(id);
            String fotoAnterior = item.getFotoPath();
            if (fotoAnterior == null || fotoAnterior.isBlank()) {
                return null;
            }
            item.setFotoPath(null);
            inventarioRepository.save(item);
            return new RemocaoFotoSnapshot(item.getNumeroTombo(), fotoAnterior);
        });

        if (snapshot == null) {
            return;
        }

        // 2. Remove arquivo físico do MinIO FORA da transação JPA
        try {
            storageService.remove(snapshot.fotoAnterior());
        } catch (Exception ex) {
            log.error("Referência da foto '{}' removida do banco (item {}), mas falhou remoção física no MinIO: {}",
                    snapshot.fotoAnterior(), id, ex.getMessage(), ex);
        }

        AuditContextHolder.setFriendlyId(snapshot.numeroTombo());
        AuditContextHolder.setLogDetalhes(String.format(
                "REMOÇÃO DE FOTO: Foto do bem '%s' removida do MinIO. [fotoPath: de '%s' para 'Vazio']",
                snapshot.numeroTombo(),
                snapshot.fotoAnterior()
        ));
    }
    // [FASE 1 - F-09 / F-19] REFATORAÇÃO: Fim
```

```java
    // Linhas 298 a 314:
    // [FASE 1 - F-09] REFATORAÇÃO: Início - Usa readNBytes(4) e valida tamanho mínimo do header
    private String detectarFormatoImagem(MultipartFile file) throws IOException {
        byte[] header;
        try (InputStream is = file.getInputStream()) {
            header = is.readNBytes(4);
        }

        if (header.length < 3) {
            throw new BusinessException("Formato de arquivo inválido. Apenas imagens JPG ou PNG são permitidas.");
        }

        // Assinatura PNG: 89 50 4E 47
        if (header.length >= 4
                && header[0] == (byte) 0x89 && header[1] == (byte) 0x50
                && header[2] == (byte) 0x4E && header[3] == (byte) 0x47) {
            return "png";
        }
        // Assinatura JPEG: FF D8 FF
        if (header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF) {
            return "jpg";
        }

        throw new BusinessException("Formato de arquivo inválido. Apenas imagens JPG ou PNG são permitidas.");
    }
    // [FASE 1 - F-09] REFATORAÇÃO: Fim
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/services/ServidorDocumentoService.java` (Consolidado F-12 + F-19)
- **Itens Consolidados:** `F-12` (`.collect(Collectors.toList())` -> `.toList()` e limpeza de imports não usados) + `F-19` (remover `@Transactional` ao redor do I/O de MinIO em `attachDocument`, `deleteDocument` e `generateAccessLink`, usando `TransactionTemplate` + compensação)
- **Linhas originais:** `1 a 100` (classe completa)

##### ANTES (Código Atual — Trechos em `ServidorDocumentoService.java:39-99`)
```java
    @Transactional
    @Auditable(action = AuditAction.INSERT, entity = "Documento Servidor")
    public void attachDocument(Integer servidorId, MultipartFile file, String clearName) throws IOException {
        Servidor servidor = servidorRepository.findById(servidorId)
                .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado"));
        ...
        storageService.upload(file, objectName); // I/O MinIO dentro de @Transactional!
        documentoRepository.save(document);
    }

    @Transactional(readOnly = true)
    public List<DocumentoResponseDTO> listDocuments(Integer servidorId) {
        return documentoRepository.findByServidorId(servidorId).stream()
                .map(doc -> new DocumentoResponseDTO(...))
                .collect(Collectors.toList());
    }

    @Transactional
    @Auditable(action = AuditAction.DELETE, entity = "Documento Servidor")
    public void deleteDocument(Integer documentId) throws IOException {
        ServidorDocumento documento = documentoRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));
        ...
        storageService.remove(documento.getObjectName()); // I/O MinIO dentro de @Transactional!
        documentoRepository.delete(documento);
    }

    @Transactional(readOnly = true)
    public String generateAccessLink(Integer documentId) throws IOException {
        ServidorDocumento documento = documentoRepository.findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));
        return storageService.getDownloadUrl(documento.getObjectName()); // MinIO dentro de @Transactional!
    }
```

##### DEPOIS (Código Refatorado Completo — `ServidorDocumentoService.java`)
```java
package br.gov.rn.natal.cadpgmapi.load_pdf.services;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.entity.Servidor;
import br.gov.rn.natal.cadpgmapi.exception.ResourceNotFoundException;
import br.gov.rn.natal.cadpgmapi.load_pdf.dtos.DocumentoResponseDTO;
import br.gov.rn.natal.cadpgmapi.load_pdf.entities.ServidorDocumento;
import br.gov.rn.natal.cadpgmapi.load_pdf.repositories.ServidorDocumentoRepository;
import br.gov.rn.natal.cadpgmapi.repository.ServidorRepository;
// [FASE 1 - F-12 / F-19] REFATORAÇÃO: Início - Imports para @Slf4j e TransactionTemplate (removidos BusinessException e Collectors)
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
// [FASE 1 - F-12 / F-19] REFATORAÇÃO: Fim

@Slf4j
@Service
public class ServidorDocumentoService {

    private final ServidorDocumentoRepository documentoRepository;
    private final ServidorRepository servidorRepository;
    private final DocumentoStorageService storageService;
    // [FASE 1 - F-19] REFATORAÇÃO: Início - Injeção de TransactionTemplate no construtor
    private final TransactionTemplate transactionTemplate;

    public ServidorDocumentoService(
            ServidorDocumentoRepository documentoRepository,
            ServidorRepository servidorRepository,
            DocumentoStorageService storageService,
            TransactionTemplate transactionTemplate
    ) {
        this.documentoRepository = documentoRepository;
        this.servidorRepository = servidorRepository;
        this.storageService = storageService;
        this.transactionTemplate = transactionTemplate;
    }
    // [FASE 1 - F-19] REFATORAÇÃO: Fim

    // [FASE 1 - F-19] REFATORAÇÃO: Início - Remove @Transactional externo; upload no MinIO ocorre sem reter conexão HikariCP + compensação em falha de BD
    @Auditable(action = AuditAction.INSERT, entity = "Documento Servidor")
    public void attachDocument(Integer servidorId, MultipartFile file, String clearName) throws IOException {
        // 1. Transação curta de leitura: valida existência do servidor e captura nome para auditoria
        String servidorNome = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            Servidor servidor = servidorRepository.findById(servidorId)
                    .orElseThrow(() -> new ResourceNotFoundException("Servidor não encontrado"));
            return servidor.getNome();
        });

        // 2. Upload no MinIO FORA de transação JPA
        String objectName = servidorId + "/" + UUID.randomUUID() + "-" + clearName;
        storageService.upload(file, objectName);

        // 3. Transação curta de escrita no banco + compensação MinIO em caso de rollback
        try {
            transactionTemplate.executeWithoutResult(status -> {
                Servidor servidorRef = servidorRepository.getReferenceById(servidorId);
                ServidorDocumento document = ServidorDocumento.builder()
                        .servidor(servidorRef)
                        .originalName(clearName)
                        .objectName(objectName)
                        .contentType(file.getContentType())
                        .bytesSize(file.getSize())
                        .build();
                documentoRepository.save(document);
            });
        } catch (RuntimeException ex) {
            try {
                storageService.remove(objectName);
            } catch (Exception cleanupEx) {
                log.warn("Falha ao remover documento órfão '{}' do MinIO após rollback para servidor {}: {}",
                        objectName, servidorId, cleanupEx.getMessage());
            }
            throw ex;
        }

        // 4. Alimenta contexto de auditoria (@AfterReturning)
        AuditContextHolder.setEntityName("Documento");
        AuditContextHolder.setFriendlyId(servidorNome);
        AuditContextHolder.setLogDetalhes("DOCUMENTO ANEXADO: " + clearName);
    }
    // [FASE 1 - F-19] REFATORAÇÃO: Fim

    @Transactional(readOnly = true)
    public List<DocumentoResponseDTO> listDocuments(Integer servidorId) {
        return documentoRepository.findByServidorId(servidorId).stream()
                .map(doc -> new DocumentoResponseDTO(
                        doc.getId(),
                        doc.getOriginalName(),
                        doc.getBytesSize(),
                        doc.getDataUpload()
                ))
                // [FASE 1 - F-12] REFATORAÇÃO: Início - Substitui Collectors.toList() por Stream.toList() (Java 16+/21)
                .toList();
                // [FASE 1 - F-12] REFATORAÇÃO: Fim
    }

    // [FASE 1 - F-19] REFATORAÇÃO: Início - Remove registro em transação curta e remove objeto do MinIO após commit
    @Auditable(action = AuditAction.DELETE, entity = "Documento Servidor")
    public void deleteDocument(Integer documentId) throws IOException {
        record DocumentoExcluidoSnapshot(String servidorNome, String originalName, String objectName) {}

        DocumentoExcluidoSnapshot snapshot = transactionTemplate.execute(status -> {
            ServidorDocumento documento = documentoRepository.findById(documentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));
            DocumentoExcluidoSnapshot info = new DocumentoExcluidoSnapshot(
                    documento.getServidor().getNome(),
                    documento.getOriginalName(),
                    documento.getObjectName()
            );
            documentoRepository.delete(documento);
            return info;
        });

        // Remove arquivo físico do MinIO FORA da transação JPA
        try {
            storageService.remove(snapshot.objectName());
        } catch (Exception ex) {
            log.error("Registro do documento {} removido do banco, mas falhou exclusão do objeto '{}' no MinIO: {}",
                    documentId, snapshot.objectName(), ex.getMessage(), ex);
        }

        AuditContextHolder.setEntityName("Documento");
        AuditContextHolder.setFriendlyId(snapshot.servidorNome());
        AuditContextHolder.setLogDetalhes("DOCUMENTO EXCLUÍDO: " + snapshot.originalName());
    }

    public String generateAccessLink(Integer documentId) throws IOException {
        // Consulta rápida sem manter conexão aberta durante chamada ao cliente MinIO
        String objectName = transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            ServidorDocumento documento = documentoRepository.findById(documentId)
                    .orElseThrow(() -> new ResourceNotFoundException("Documento não encontrado"));
            return documento.getObjectName();
        });

        return storageService.getDownloadUrl(objectName);
    }
    // [FASE 1 - F-19] REFATORAÇÃO: Fim
}
```

---

#### [REFATORADO] `src/main/java/br/gov/rn/natal/cadpgmapi/config/MinioConfig.java`
- **Item:** `F-19`
- **Linhas originais:** `1 a 58`
- **Motivo:** Remover chamadas síncronas de rede (`bucketExists`/`makeBucket`) de dentro da factory `@Bean minioClient()`, tornando a criação do bean 100% local e não bloqueante.

##### ANTES (Código Atual — Linhas 20 a 47)
```java
    @Bean
    public MinioClient minioClient() {
        MinioClient client = MinioClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();

        // Passo 0: Inicialização Automática do Bucket (I/O de rede no @Bean factory!)
        try {
            boolean found = client.bucketExists(
                    BucketExistsArgs.builder().bucket(bucketName).build()
            );
            if (!found) {
                client.makeBucket(MakeBucketArgs.builder().bucket(bucketName).build());
            }
        } catch (Exception e) {
            throw new RuntimeException("Erro ao inicializar bucket no MinIO", e);
        }

        return client;
    }
```

##### DEPOIS (Código Refatorado Completo — `MinioConfig.java`)
```java
package br.gov.rn.natal.cadpgmapi.config;

// [FASE 1 - F-19] REFATORAÇÃO: Início - Removidos imports de BucketExistsArgs e MakeBucketArgs (movidos para MinioBucketInitializer)
import io.minio.MinioClient;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Getter
@Configuration
public class MinioConfig {
    @Value("${minio.url}") private String url;
    @Value("${minio.public-url}") private String publicUrl;
    @Value("${minio.access-key}") private String accessKey;
    @Value("${minio.secret-key}") private String secretKey;
    @Value("${minio.bucket-name}") private String bucketName;

    // 1. CLIENTE INTERNO (Criação puramente local — sem I/O de rede durante instanciação de Beans)
    @Bean("minioClient")
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(url)
                .credentials(accessKey, secretKey)
                .build();
    }

    // 2. CLIENTE PÚBLICO (Exclusivo para gerar URLs pré-assinadas com o endpoint acessível pelo navegador)
    @Bean("minioPublicClient")
    public MinioClient minioPublicClient() {
        return MinioClient.builder()
                .endpoint(publicUrl)
                .credentials(accessKey, secretKey)
                .region("us-east-1")
                .build();
    }
}
// [FASE 1 - F-19] REFATORAÇÃO: Fim
```

---

#### [NOVO] `src/main/java/br/gov/rn/natal/cadpgmapi/config/MinioBucketInitializer.java`
- **Item:** `F-19`
- **Objetivo:** `ApplicationRunner` resiliente que verifica/cria o bucket após o contexto Spring subir completamente, com propriedade `minio.auto-init-bucket` (padrão `true`, desabilitável em testes) e tratamento de erro que registra log estruturado sem derrubar a aplicação em indisponibilidade transitória do MinIO.

```java
package br.gov.rn.natal.cadpgmapi.config;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * [FASE 1 - F-19] Inicializador resiliente do bucket MinIO fora da factory @Bean.
 * Não derruba o startup da aplicação nem testes de contexto caso o MinIO esteja
 * momentaneamente indisponível durante a inicialização.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "minio.auto-init-bucket", havingValue = "true", matchIfMissing = true)
public class MinioBucketInitializer implements ApplicationRunner {

    private final MinioClient minioClient;
    private final MinioConfig minioConfig;

    public MinioBucketInitializer(
            @Qualifier("minioClient") MinioClient minioClient,
            MinioConfig minioConfig
    ) {
        this.minioClient = minioClient;
        this.minioConfig = minioConfig;
    }

    @Override
    public void run(ApplicationArguments args) {
        String bucketName = minioConfig.getBucketName();
        if (bucketName == null || bucketName.isBlank()) {
            log.warn("Propriedade 'minio.bucket-name' não informada; verificação automática de bucket ignorada.");
            return;
        }

        try {
            boolean found = minioClient.bucketExists(
                    BucketExistsArgs.builder().bucket(bucketName).build()
            );

            if (!found) {
                minioClient.makeBucket(
                        MakeBucketArgs.builder().bucket(bucketName).build()
                );
                log.info("Bucket MinIO '{}' criado automaticamente na inicialização.", bucketName);
            } else {
                log.info("Bucket MinIO '{}' verificado e disponível.", bucketName);
            }
        } catch (Exception ex) {
            log.error(
                    "Falha transitória ao verificar/criar bucket MinIO '{}' no startup. " +
                    "A aplicação permanecerá ativa; verifique conectividade com '{}'. Motivo: {}",
                    bucketName, minioConfig.getUrl(), ex.getMessage()
            );
        }
    }
}
```

---

## 4. Plano de Validação e Checklist de Homologação (Backend + Angular)

### 4.1. Pré-requisitos Operacionais antes do Startup

1. **Segredo JWT com entropia mínima (`F-15`):**
   - Verifique o `.env` local e de produção: `JWT_SECRET` deve ter **>= 32 bytes** em UTF-8.
   - Geração recomendada:
     ```bash
     openssl rand -base64 48
     ```
   - *(Teste negativo esperado: ao definir `JWT_SECRET=curto123`, a aplicação deve falhar imediatamente no startup com `IllegalStateException: JWT_SECRET deve possuir no mínimo 32 bytes`.)*
2. **Migrações Flyway (`F-15` + `F-18`):**
   - Ao subir a aplicação, conferir nos logs do Flyway a execução limpa de:
     - `V24__create_table_password_reset_token.sql`
     - `V25__create_table_chamado_protocolo_sequencia.sql`
   - Confirmar que `spring.jpa.hibernate.ddl-auto: validate` passa sem qualquer erro de schema (`PasswordResetToken` validado contra `password_reset_token`).

### 4.2. Comandos de Build e Testes Automatizados

Executar na raiz de `c:\Desenvolvimento\_PROJETOS_JAVA\cad-pgm-api`:

```powershell
# 1. Compilação completa + processadores de anotação (Lombok + MapStruct) + suíte de testes
.\mvnw.cmd clean compile test

# 2. Empacotamento do JAR para validar pom.xml sem javers-core
.\mvnw.cmd clean package -DskipTests
```

### 4.3. Roteiro de Validação por Item (cURL / PowerShell + `cad-pgm-front`)

| Item | Cenário de Validação | Resultado Esperado |
| :--- | :--- | :--- |
| **F-10** | Fazer `POST /api/v1/auth/login` e decodificar o JWT recebido (ex.: `jwt.io` ou `atob` no console do browser). | Calcular `exp - iat`: deve ser **exatamente `14400` segundos (4 horas)** independentemente do fuso horário do container (UTC ou `-03:00`). Claim `nbf` presente e igual a `iat`. |
| **F-15 (Access Token)** | Inspecionar payload do JWT de login e tentar usar um token de recuperação de senha no header `Authorization: Bearer <resetToken>` em `GET /api/v1/servidores`. | Access token contém `iss="API Cad PGM"`, `aud="cad-pgm-front"`, `type="access"`, `jti`, `roles`, `email`, `isForcePasswordChange`. Token de reset enviado como Bearer retorna **`401 Unauthorized`** (JSON `StandardError`). |
| **F-15 (Reset Token)** | 1) No `cad-pgm-front`, acessar `/auth/esqueci-senha` e informar um e-mail **cadastrado** -> verificar recebimento do e-mail (confirma correção do bug invertido `if (userOpt.isEmpty())`).<br/>2) Decodificar o JWT do link recebido.<br/>3) Testar `GET /api/v1/auth/validate-reset-token?token=<T>` e `POST /api/v1/auth/validate-reset-token` com `{"token":"<T>"}`.<br/>4) Redefinir senha na tela do Angular e tentar reutilizar o mesmo link. | 1) E-mail enviado com sucesso; e-mail inexistente também retorna `200 OK` silencioso.<br/>2) **Nenhuma claim `"hash"`** no JWT; claim `"username"` e `"jti"` presentes; tabela `password_reset_token` contém `token_hash` (64 hex chars SHA-256).<br/>3) Ambos `GET` e `POST` retornam `200 OK` com `Cache-Control: no-store`.<br/>4) Redefinição funciona no Angular (inclusive preenchendo `rememberedUsername` no login!) e segunda tentativa retorna **`409 Conflict`** (`"Este link de recuperação já foi utilizado ou é inválido."`). |
| **F-16 (Force Change)** | 1) Como `admin`, resetar senha de um usuário de teste (`forcePasswordChange = true`).<br/>2) Fazer login com esse usuário e tentar chamar `GET /api/v1/servidores` via cURL/Postman usando o JWT obtido.<br/>3) Pelo `cad-pgm-front`, concluir a troca em `/auth/troca-obrigatoria` e tentar reutilizar o JWT antigo pré-troca.<br/>4) Excluir/desativar um usuário cujo JWT ainda não expirou e chamar `GET /api/v1/servidores`. | 2) Retorna **`403 Forbidden`** com JSON `StandardError` (`"Troca de senha obrigatória..."`).<br/>3) `POST /api/v1/auth/force-password-change` retorna `204 No Content`, Angular redireciona para `/auth/login`, e o JWT antigo continua bloqueado (`403`). Novo login acessa o sistema normalmente.<br/>4) Retorna **`401 Unauthorized`** em JSON `StandardError` (zero erro HTTP 500!). |
| **F-07** | 1) Tentar cadastrar servidor com CPF duplicado (com e sem máscara / tamanho inválido).<br/>2) Tentar editar dados administrativos de um chamado `CONCLUIDO`. | 1) `cpfFormat` formata corretamente `000.000.000-00` sem `StringIndexOutOfBoundsException`.<br/>2) Mensagem limpa sem quebra de linha abrupta (`"...que já se encontra Concluído."`). |
| **F-08** | 1) No `cad-pgm-front`, abrir `/inventario/tipos-movel` e clicar no slide-toggle da coluna **Status** (`Ativo -> Inativo -> Ativo`).<br/>2) Criar/editar um `Alias` em `/permissoes/alias` e recarregar a listagem paginada.<br/>3) Abrir um chamado de manutenção e verificar o dashboard `/manutencao/dashboard` imediatamente. | 1) Toggle alterna e **permanece no novo estado** sem efeito "vai-e-volta"; `GET /tipos-movel` retorna `200 OK` atualizado e dropdown `/ativos` reflete na hora.<br/>2) Listagem paginada de Aliases reflete a mudança imediatamente.<br/>3) Contadores do dashboard atualizam imediatamente sem esperar expiração de 5 min. |
| **F-09** | 1) Em `/inventario`, substituir a foto de um bem já com imagem (simular erro de upload enviando arquivo inválido ou MinIO temporariamente offline).<br/>2) Fazer upload em lote de múltiplos PDFs em um servidor. | 1) Em falha, a foto anterior do bem **permanece intacta**; em sucesso, a foto nova é exibida e a antiga removida.<br/>2) Zero vazamento de file descriptors; arquivos corrompidos/não-PDF rejeitados com `409`. |
| **F-11** | Construir e subir a imagem Docker localmente:<br/>`docker build -t cad-pgm-api:fase1 .`<br/>`docker exec <container> id`<br/>`docker inspect --format='{{.State.Health.Status}}' <container>` | `id` exibe `uid=... (appuser)` (não-root); status de saúde passa para `healthy`; `docker stop` encerra com *graceful shutdown* limpo (log `Commencing graceful shutdown` -> `Graceful shutdown complete`). |
| **F-12** | Verificar `.\mvnw.cmd dependency:tree` e logs do `@Async` após criar/editar um registro auditável. | `javers-core` ausente da árvore de dependências; 5 classes mortas removidas; thread do `AuditLogListener` aparece com prefixo `async-vt-` (Virtual Thread); zero ocorrências de `org.jetbrains.annotations.NotNull` em `src/main/java`. |
| **F-18** | Disparar 10 requisições simultâneas em `POST /api/v1/manutencao/chamados` (ex.: `Start-Job` em PowerShell ou k6/JMeter). | Todas as 10 retornam `201 Created` com protocolos sequenciais estritamente únicos (`MAN-yyyyMMdd-0001` .. `0010`), sem `DataIntegrityViolationException` e sem *Virtual Thread Pinning* (`-Djdk.tracePinnedThreads=full` limpo para `ChamadoManutencaoService`). |
| **F-19** | 1) Chamar `GET /api/v1/manutencao/dashboard` com SQL logging ativo em `dev`.<br/>2) Subir a aplicação com MinIO desligado temporariamente.<br/>3) Realizar upload/remoção de foto de servidor/inventário e anexo PDF. | 1) Query nativa única `SELECT AVG(...) ... FROM chamado_manutencao` executada em vez de `SELECT * FROM chamado_manutencao`; métricas idênticas no `cad-pgm-front`.<br/>2) Aplicação sobe normalmente logando erro estruturado do `MinioBucketInitializer` sem abortar o Spring Context.<br/>3) Uploads/remoções concluem normalmente sem reter conexões HikariCP durante I/O de rede. |

### 4.4. Snippets Rápidos de Teste (PowerShell / cURL)

```powershell
# 1. Validar token de recuperação via POST (novo) e GET (retrocompatível)
curl.exe -i -X POST "http://localhost:8081/api/v1/auth/validate-reset-token" `
  -H "Content-Type: application/json" `
  -d "{\"token\":\"<RESET_JWT>\"}"

curl.exe -i "http://localhost:8081/api/v1/auth/validate-reset-token?token=<RESET_JWT>"

# 2. Testar Token Confusion (tentar usar token de reset em rota protegida -> esperado: 401 JSON StandardError)
curl.exe -i "http://localhost:8081/api/v1/servidores" `
  -H "Authorization: Bearer <RESET_JWT>"

# 3. Testar bloqueio server-side de forcePasswordChange (JWT de usuário com senha resetada -> esperado: 403 JSON StandardError)
curl.exe -i "http://localhost:8081/api/v1/servidores" `
  -H "Authorization: Bearer <JWT_FORCE_CHANGE>"

# 4. Testar readiness probe (usado pelo HEALTHCHECK do Dockerfile -> esperado: 200 OK {"status":"UP"})
curl.exe -i "http://localhost:8081/actuator/health/readiness"
```

---
*Documento gerado exclusivamente em modo Read-Only após inspeção integral do código real de `cad-pgm-api` e `cad-pgm-front`.*
