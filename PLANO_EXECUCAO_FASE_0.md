# Plano de Execução Incremental — Fase 0 (Estancamento de Riscos Críticos e Bugs em Produção)

> **Repositório Alvo:** `cad-pgm-api` (`br.gov.rn.natal.cadpgmapi`)  
> **Validação de Contratos Cruzada:** `cad-pgm-front` (Angular 21 / NgRx SignalStore / `@angular/forms/signals`)  
> **Stack Backend:** Java 21 · Spring Boot `4.1.0` · Spring Security 7 (`@EnableMethodSecurity`) · Spring Data JPA · MariaDB · Caffeine · Auth0 `java-jwt 4.6.0`  
> **Base de Referência:** `RELATORIO_AUDITORIA_BACKEND.md` — Seção 4 ("Fase 0 — Estancamento de Riscos Críticos e Bugs em Produção")  
> **Itens Cobertos:** `F-01`, `F-02`, `F-03`, `F-04`, `F-05`, `F-06`, `F-13`, `F-14`  
> **Data do Plano:** 28/12/2026

---

## 1. Visão Geral & Análise de Compatibilidade com o `cad-pgm-front`

### 1.1. Diagnóstico do Estado Atual do Repositório (*Working Tree*)

A inspeção direta do código-fonte atual do `cad-pgm-api` revelou que parte dos *quick wins* da Fase 0 já foi iniciada localmente no *working tree* (alterações ainda não commitadas sobre `e242062`), porém **com bugs residuais críticos em `SecurityConfig.java`, lacunas em `application.yml`, inconsistências em DTOs e 100% de `F-13` e `F-14` ainda pendentes**:

| Item | Status Atual no *Working Tree* | Diagnóstico Real Encontrado no Código | Ação neste Plano |
| :---: | :---: | :--- | :--- |
| **F-01** | 🟡 Parcial | Segredo real `"P@uloP@tN@nda131105"` já removido de `TokenService.java:40-42`, mas: (1) o Javadoc novo afirma validar entropia de 256 bits, o que ainda não é verdade (o método faz SHA-256); (2) o segredo **permanece no histórico Git** (commit `e242062`). | Alinhar Javadoc + executar rotação de segredo e limpeza de histórico Git. |
| **F-02** | 🟡 Parcial | `DescricaoCaracteristicaService.java:61` já corrigiu `.toLowerCase()`, mas ainda usa `: null` na chave SpEL (enquanto todos os outros services usam `: ''`). | Padronizar fallback `: ''` na chave SpEL (uniformidade e previsibilidade). |
| **F-03** | 🟡 Parcial | `application-prod.yml:14` já define `show-sql: false`, **porém `application.yml:13` ainda mantém `hibernate.format_sql: true`**, herdado por produção! | Remover `format_sql: true` de `application.yml` e mover para `application-dev.yml`. |
| **F-04** | 🟢 Aplicado (1 ajuste recomendado) | `application-dev.yml:33` (`${FRONTEND_URLS:http://localhost:8081,http://localhost:4200}`) e `application-prod.yml:37` (`${FRONTEND_URLS}`) já corrigidos. | Inverter ordem padrão de dev para `http://localhost:4200,http://localhost:8081` (para fallback seguro do F-14 apontar ao Angular) + checklist `.env` prod. |
| **F-05** | 🔴 **Com 2 Bugs Ativos** | 1) `SecurityConfig.java:64` tem **typo** `"/actuator/health/readness"` (falta `i` -> quebra readiness probe); 2) `SecurityConfig.java:66` está sem barra inicial (`"actuator/**"` em vez de `"/actuator/**"`); 3) `application.yml:39` ainda mantém `show-details: always`. | Corrigir ambos os bugs em `SecurityConfig.java` e alterar `application.yml` para `when_authorized`. |
| **F-06** | 🟡 Parcial (com lacunas) | `application.yml:23-27` já tem `default-page-size: 20` e `max-page-size: 100`; `ForceChangePasswordRequestDTO` OK; `ServidorController.reactivate` já tem `@Valid`. **Porém:** `ResetPasswordRequestDTO:11` mantém mensagem antiga `"entre 6 e 255 caracteres"`; `UsuarioRequestDTO:21` ainda tem `min=6, max=100`; `LoginRequestDTO` sem teto `max=72`; `ServidorDocumentoController:113` tem `@Valid` em `List<Integer>` sem `@Validated`/`@NotEmpty`; `BaseController:64` ainda limita manualmente em `1000`. | Fechar todas as 5 lacunas mantendo 100% de compatibilidade com Angular. |
| **F-14** | 🔴 Pendente (100%) | `PasswordResetService.java` ainda concatena `Origin` sem allowlist, lança `404` (`ResourceNotFoundException`) e retém `@Transactional` durante SMTP. `EmailService.java` ainda interpola `link`, `p.nome()` e `p.tipoCertificado()` sem *HTML escaping*. | Implementação completa em `PasswordResetService.java` e `EmailService.java`. |
| **F-13** | 🔴 Pendente (100%) | Todos os 13 controllers estão sem `@PreAuthorize`; `SecurityRoles.java` só possui 4 das 9 roles reais; `UsuarioService.resetPasswordByAdmin` e `updateProfile` não validam privilégio `admin` nem protegem `pgmnet`/`permissions`. | Implementação completa em `SecurityRoles`, `UsuarioService`, nos 13 controllers e alinhamento em `ChamadoManutencaoService`. |

---

### 1.2. Ordem Incremental de Execução (Commits Atômicos Sugeridos)

Para mitigar riscos de regressão em produção e facilitar *code review* e *rollback* granular, execute na ordem **do menor risco operacional ao maior impacto de segurança**:

```mermaid
flowchart LR
    C1["Commit 1\nF-01 + F-02\nJavadoc Segredo + SpEL Cache"] --> C2
    C2["Commit 2\nF-03 + F-04 + F-05\nYAML Prod/Dev + Actuator/SecurityConfig"] --> C3
    C3["Commit 3\nF-06\n@Valid, Limite BCrypt (72) e Paginação"] --> C4
    C4["Commit 4\nF-14\nOrigin Allowlist, Anti-Enumeração,\nSMTP fora de @Transactional e HtmlEscape"] --> C5
    C5["Commit 5\nF-13 (Parte A)\nSecurityRoles + Blindagem UsuarioService\n+ UsuarioController + AuditController + Dashboard"] --> C6
    C6["Commit 6\nF-13 (Parte B)\n7 Controllers Auxiliares + FeriadoController\n(Overrides /select seguros)"] --> C7
    C7["Commit 7\nF-13 (Parte C)\nServidorController + ServidorDocumentoController\n(Coordenado com ServidoresStore no Front)"]
```

| Commit | Passos do Plano | Itens Cobertos | Risco de Regressão | Escopo |
| :---: | :---: | :--- | :---: | :--- |
| **Commit 1** | Passos 1–2 | `F-01`, `F-02` | 🟢 Mínimo | `TokenService.java`, `DescricaoCaracteristicaService.java` |
| **Commit 2** | Passos 3–4 | `F-03`, `F-04`, `F-05` | 🟢 Baixo | `application.yml`, `application-dev.yml`, `application-prod.yml`, `SecurityConfig.java` |
| **Commit 3** | Passos 5–6 | `F-06` | 🟢 Baixo | `ResetPasswordRequestDTO`, `UsuarioRequestDTO`, `UsuarioRegisterRequestDTO`, `LoginRequestDTO`, `BaseController`, `ServidorDocumentoController` (validação) |
| **Commit 4** | Passos 7–8 | `F-14` | 🟢 Baixo | `PasswordResetService.java`, `EmailService.java` |
| **Commit 5** | Passos 9–11 | `F-13` (Core) | 🟡 Moderado | `SecurityRoles.java`, `ChamadoManutencaoService.java`, `UsuarioService.java`, `UsuarioController`, `AuditController`, `DashboardController` |
| **Commit 6** | Passos 12–13 | `F-13` (Auxiliares + Feriados) | 🟡 Moderado | `CargoController`, `SetorController`, `VinculoController`, `SistemaController`, `ProcuradorController`, `StatusController`, `AliasController`, `FeriadoController` |
| **Commit 7** | Passos 14–15 | `F-13` (RH / Servidores) | 🟠 Atenção (Front) | `ServidorDocumentoController`, `ServidorController` (ver alerta crítico da Seção 1.3!) |

---

### 1.3. Descobertas Críticas de Integração com o `cad-pgm-front` (Anti-Breaking Change)

> [!CAUTION]
> **Descoberta Crítica #1 — Inicialização Ansiosa no `MainLayoutComponent` do Angular (`ServidoresStore` + `DominioService`):**
> Ao inspecionar o `cad-pgm-front`, identificamos que `MainLayoutComponent` (`src/app/shared/layout/component/main-layout.component.ts:64`) e `HeaderComponent` (`src/app/shared/layout/component/header.component.ts:152`) injetam `ServidoresStore` (`providedIn: 'root'`) para **TODO usuário autenticado**, independentemente da role (`manutencao`, `almoxarifado`, `tramitador`, `admin-daglc`, `contab`, `gabinete`, `guest`).
>
> Como consequência imediata no momento do login (ao entrar em `/home`):
> 1. `ServidoresStore` injeta `DominioService` (`src/app/features/servidor/services/dominio.service.ts:34-112`), disparando **7 `rxResource`s ansiosos** para:
>    - `GET /api/v1/cargos/select`
>    - `GET /api/v1/setores/select`
>    - `GET /api/v1/vinculos/select`
>    - `GET /api/v1/sistemas/select`
>    - `GET /api/v1/procuradores/select-combo`
>    - `GET /api/v1/status/select`
>    - `GET /api/v1/alias/select`
> 2. `ServidoresStore.withHooks.onInit()` (`src/app/features/servidor/store/servidor.store.ts:444-446`) dispara **automaticamente no login de qualquer perfil**:
>    - `GET /api/v1/servidores/searchFilter?page=0&size=10`
>    - `GET /api/v1/servidores/searchExcluded?page=0&size=10`
>    - `GET /api/v1/servidores/searchFilter?statusId=4&page=0&size=1`
> 3. `HeaderComponent` (`header.component.ts:207`) dispara `GET /api/v1/servidores/{idUserLogged}/photo` para o avatar do usuário logado.
> 4. `DashboardComponent` (`/home` — rota padrão pós-login em `auth.store.ts:128`) dispara `GET /api/v1/dashboards/servidores-resumo`.
> 5. `authInterceptor` (`auth.interceptor.ts:86-95`) intercepta **qualquer `403 Forbidden`** e exibe um toast de alerta `"Você não tem permissão para realizar esta operação."`.
>
> **Impacto Direto nas Decisões de RBAC:**
> - Os 7 endpoints `/select` (`/select-combo`), `GET /api/v1/servidores/{servidorId}/photo` e `GET /api/v1/dashboards/servidores-resumo` **DEVEM** manter `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` na Fase 0 (nenhum deles expõe escrita ou dados administrativos críticos).
> - Para `GET /api/v1/servidores/searchFilter` e `GET /api/v1/servidores/searchExcluded` (que retornam PII/LGPD como CPF e endereço), o Passo 15 documenta **a regra final segura (`HAS_ADMIN_OR_RH`)** + a **estratégia coordenada de 3 linhas no `cad-pgm-front`** (`if (authStore.canEdit())` em `servidor.store.ts:444-446`) para evitar toasts `403` no login de perfis não-RH!

> [!WARNING]
> **Descoberta Crítica #2 — Divergência de Tamanho Mínimo de Senha no Frontend (`subscription-auth.ts:15`):**
> Em `cad-pgm-front/src/app/core/auth/utils/subscription-auth.ts:15` (usado por `ResetPasswordComponent` e `ForcePasswordChangeComponent`), o validador local do formulário Angular está configurado com `minLength(path.password, 6)` e sem `maxLength(72)`.
> - **Não quebra o frontend:** se o usuário digitar 6 ou 7 caracteres, o backend retorna HTTP `400 Bad Request` com `"A senha deve ter entre 8 e 72 caracteres"`, e `ErrorHandlerService` exibe a mensagem no snackbar sem travar a tela.
> - **Recomendação de UX (PR rápido no `cad-pgm-front`):** atualizar `subscription-auth.ts:15` para `minLength(path.password, 8)` e `maxLength(path.password, 72)`.
> - **Criação/Reset pelo Admin (`user.store.ts:159,166`):** já envia a senha padrão `'pgm@1234'` (**8 caracteres exatos**), 100% compatível com `@Size(min = 8, max = 72)` em `UsuarioRequestDTO`.

> [!NOTE]
> **Descoberta #3 — Menu "Configurações > Feriados" no `HeaderComponent` (`header.component.ts:117`):**
> O menu suspenso do cabeçalho no Angular usa `@if (!authStore.isContab())` em vez de `@if (authStore.canEdit())`. Como Feriados parametriza exclusivamente a Folha de Ponto de RH (`feriado-display.page.ts:51`), o backend restringirá o CRUD de Feriados a `admin` e `rh` (`HAS_ADMIN_OR_RH`), mantendo `GET /ativos` e `GET /select` como `IS_AUTHENTICATED`. Recomenda-se posteriormente ajustar `header.component.ts:117` para `@if (authStore.canEdit())` para que perfis de manutenção/guest não vejam o botão do menu.

---

### 1.4. Tabela de Garantia Anti-Breaking Change (`cad-pgm-front`)

| Item | Endpoint / Contrato Afetado | Evidência Real no `cad-pgm-front` | Comportamento Esperado pelo Angular | Garantia Anti-Breaking Change Aplicada |
| :---: | :--- | :--- | :--- | :--- |
| **F-01** | Emissão e verificação de JWT | `auth.store.ts:111`, `token.utils.ts` | Mesma assinatura HMAC-SHA256 e claims (`sub`, `roles`, `email`, `isForcePasswordChange`, `servidorId`). | Remoção apenas de comentário Javadoc. Nenhuma alteração em formato/claims do JWT na Fase 0 (rotação de `JWT_SECRET` apenas desconecta sessões ativas, tratadas pelo `authInterceptor` 401 -> redirect `/auth/login`). |
| **F-02** | `GET /api/v1/inventario/caracteristicas` | `caracteristica.service.ts:27`, `caracteristica-list.page.ts` | HTTP `200 OK` com `PageResponse` ao filtrar por `descricao`. | Corrige erro `500` em produção para `200 OK`, restaurando o contrato que já era esperado pelo Angular. |
| **F-03** | Logs SQL no servidor | N/A (apenas infraestrutura backend) | Sem alteração de contrato HTTP/JSON. | `show-sql: false` em prod + `format_sql: true` apenas em dev. Zero impacto no frontend. |
| **F-04** | CORS (`app.frontend.urls`) | `environment.development.ts:4` (`http://localhost:8081`), `environment.prod.ts:3` (`window.location.origin`) | Preflight `OPTIONS` e `Access-Control-Allow-Origin` com `allowCredentials: true`. | Dev aceita `http://localhost:4200` e `http://localhost:8081`; Prod lê `${FRONTEND_URLS}` via variável de ambiente obrigatória (fail-fast no boot). |
| **F-05** | `/actuator/**` | Não consumido pelo `cad-pgm-front` | Nenhum impacto na SPA Angular. | Probes de container (`/actuator/health`, `/liveness`, `/readiness`) permanecem públicos (`200 OK` sem detalhes internos); `/metrics`, `/threaddump`, `/info` exigem `admin`. |
| **F-06** | Paginação global (`max-page-size: 100`) | Maior `pageSizeOptions` em todo o Angular: `[30, 50, 100]` em `auditoria-table.component.ts:162`; demais telas usam `5..50`; combos usam `/select` sem paginação. | `size` até `100` deve ser atendido integralmente; `default-page-size: 20` mantém fallback de `BaseController`. | `max-page-size: 100` cobre **100%** das telas do Angular sem truncar nenhuma listagem legítima! |
| **F-06** | Validação de senha (`min = 8, max = 72`) | `user.store.ts:159,166` envia `'pgm@1234'` (8 chars); `subscription-auth.ts:15` valida `minLength(6)`; `form-main-login.component.ts` faz login. | Criação de usuário envia 8 chars (`201`/`200`); login aceita senhas legadas; reset/troca recebe `400` legível se inválida. | `UsuarioRequestDTO`, `ForceChangePasswordRequestDTO` e `ResetPasswordRequestDTO` usam `min=8, max=72`. **`LoginRequestDTO` NÃO impõe `min=8`** (apenas `max=72`), impedindo bloqueio de usuários antigos com senhas de 6–7 caracteres! |
| **F-06** | `PATCH /servidores/{id}/reactivate` e `DELETE /servidores/documents/batch` | `servidor.service.ts:87` envia `ServidorRequestDTO` completo; `upload.service.ts:46` envia `number[]` não vazio (`if (idsToExclude.length === 0) return`). | Payloads válidos passam com `200`/`204`; payloads inválidos retornam `400` tratado por `ErrorHandlerService`. | `@Valid` + `@Validated`/`@NotEmpty` só rejeitam requisições malformadas ou abusivas; o fluxo legítimo do Angular já valida antes de enviar. |
| **F-14** | `POST /api/v1/auth/forgot-password` | `auth.service.ts:28-50` (`responseType: 'text'`), `auth.store.ts:237-245` | Espera HTTP `200 OK` (texto), exibe snackbar genérico *"Você receberá um link de redefinição no E-mail informado"* e redireciona para `/auth/login`. | **Zero dependência de `404`!** Retornar `200 OK` silencioso alinha o backend ao que o próprio Angular e o Swagger já esperam. `Origin` legítimo do Angular está na allowlist `app.frontend.urls`. |
| **F-13** | `UsuarioController` (`/api/v1/usuarios/**`) | `sidebar.component.ts:71` (`@if (authStore.isAdmin())`), `usuario-table.component.ts:256-265` | Somente `admin` gerencia usuários; apenas `pgmnet` pode editar/resetar `pgmnet`. | `@PreAuthorize(SecurityRoles.HAS_ADMIN)` + `onlyAdminMakeChange` espelha exatamente a regra da UI e bloqueia bypass direto na API. |
| **F-13** | `AuditController` (`/api/v1/auditoria/**`) | `sidebar.component.ts:316` (`@if (authStore.isAdmin())`) | Somente `admin` consulta logs de auditoria. | `@PreAuthorize(SecurityRoles.HAS_ADMIN)` fecha acesso direto pela URL `/relatorios/auditoria` por perfis não-admin. |
| **F-13** | `DashboardController` (`/api/v1/dashboards/servidores-resumo`) | `app.routes.ts:65`, `auth.store.ts:128` (redirect pós-login `/home`) | **Qualquer** usuário autenticado carrega `/home` ao entrar. | `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` evita `403` no login de perfis operacionais (`manutencao`, `almoxarifado`, `contab`, etc.). |
| **F-13** | 7 Controllers Auxiliares (`Cargo`, `Setor`, `Vinculo`, `Sistema`, `Procurador`, `Status`, `Alias`) | Telas CRUD com `roleGuard` `data: { role: 'admin' }` (`app.routes.ts:81-141`); combos `/select` e `/select-combo` chamados no boot pelo `DominioService`. | CRUD exclusivo de `admin`; `/select` e `/select-combo` acessíveis para combos globais e relatórios de `rh`. | Classe anotada com `HAS_ADMIN` + **override explícito** de `findAllSelect()` (`/select`) e `getProcuradoresSelect()` (`/select-combo`) com `IS_AUTHENTICATED`. |
| **F-13** | `FeriadoController` (`/api/v1/feriados/**`) | `feriado-display.page.ts` (parametrização da Folha de Ponto), `relatorios.store.ts:111` (`GET /ativos`). | Gestão por `admin`/`rh`; leitura de `/ativos` na geração da Folha de Ponto. | Classe anotada com `HAS_ADMIN_OR_RH`; `GET /ativos` e `GET /select` com `IS_AUTHENTICATED`. |
| **F-13** | `ServidorDocumentoController` (`/api/v1/servidores/.../documents...`) | `document-manager.component.ts` dentro do modal `ServidorFormComponent` (`authStore.canEdit()`). | Upload, listagem, link pré-assinado e exclusão exclusivos de `admin` e `rh`. | Classe anotada com `HAS_ADMIN_OR_RH`. Zero impacto para usuários legítimos. |
| **F-13** | `ServidorController` (`/api/v1/servidores/**`) | `sidebar.component.ts:53` (`canEdit()` = `admin`/`rh`), `header.component.ts:207` (foto para todos), **MAS `servidor.store.ts:444-446` chama `searchFilter` e `searchExcluded` no `MainLayoutComponent`!** | `admin`/`rh` gerenciam servidores e relatórios; todos carregam foto no header. | Escrita, relatórios e detalhes exigem `HAS_ADMIN_OR_RH`; `GET /{servidorId}/photo` usa `IS_AUTHENTICATED`. **Para `searchFilter` e `searchExcluded`, ver estratégia coordenada no Passo 15** (ajuste de 3 linhas no `cad-pgm-front` ou deploy em 2 estágios). |

---

## 2. Matriz RBAC Consolidada (Item F-13)

### 2.1. Catálogo Completo de Roles do Sistema (`SecurityRoles.java`)

Mapeamento validado a partir das migrations Flyway (`V04`, `V16`), dos módulos `manutencao/` e `inventario/` e da lista oficial do frontend (`cad-pgm-front/src/app/features/usuario/models/usuario.model.ts:54-66`):

| Constante Java (`SecurityRoles`) | Valor no Banco / JWT | Finalidade Funcional |
| :--- | :--- | :--- |
| `ADMIN` | `"admin"` | Administrador geral do sistema (acesso irrestrito; conta `pgmnet` protegida contra edição por terceiros) |
| `ADMIN_DAGLC` | `"admin-daglc"` | Administrador do DAGLC (gestão completa de Manutenção Predial e Inventário Mobiliário) |
| `RH` | `"rh"` | Recursos Humanos (gestão de Servidores, Documentos PDF, Feriados e Relatórios de RH) |
| `CONTAB` | `"contab"` | Contabilidade (acesso ao módulo de Controle de Ponto Eletrônico) |
| `GABINETE` | `"gabinete"` | Perfil institucional do Gabinete |
| `GUEST` | `"guest"` | Perfil padrão inicial atribuído a contas sem roles explícitas (somente leitura básica) |
| `MANUTENCAO` | `"manutencao"` | Solicitante de chamados no módulo de Manutenção Predial |
| `ALMOXARIFADO` | `"almoxarifado"` | Equipe operacional do Almoxarifado (recebimento de chamados e operação de Inventário) |
| `TRAMITADOR` | `"tramitador"` | Tramitação operacional de chamados (combinado com `almoxarifado` libera ações de fila) |

> **Nota sobre permissões legadas da `V15`:** A migration `V15__insert_initial_catalogo_e_salas.sql:137-147` inseriu `MANUTENCAO_CATALOGO_ADMIN`, `MANUTENCAO_FILA_GERAL`, `MANUTENCAO_ATENDER` e `MANUTENCAO_RELATORIOS` para `pgmnet`, mas essas strings não são utilizadas em nenhum `@PreAuthorize` nem no frontend. Não entram nas expressões da Fase 0.

---

### 2.2. Matriz Completa dos 13 Controllers Descobertos (+ Métodos Herdados)

> **Legenda das Expressões Constantes em `SecurityRoles`:**
> - `HAS_ADMIN` = `"hasAuthority('admin')"`
> - `HAS_ADMIN_OR_RH` = `"hasAnyAuthority('admin', 'rh')"`
> - `IS_AUTHENTICATED` = `"isAuthenticated()"`

| # | Controller | Origem do Método | HTTP + Rota | `@PreAuthorize` Aplicado | Justificativa Funcional & Evidência Angular |
| :-: | :--- | :--- | :--- | :--- | :--- |
| **1** | `UsuarioController` | Próprio | `GET /api/v1/usuarios/searchFilter` | `HAS_ADMIN` (classe) | Listagem de usuários restrita ao menu `@if (authStore.isAdmin())` (`sidebar.component.ts:71`). |
| 1 | `UsuarioController` | Próprio | `GET /api/v1/usuarios/servidores-disponiveis` | `HAS_ADMIN` (classe) | Combo usado somente no modal `UsuarioFormComponent` de criação de contas (`admin`). |
| 1 | `UsuarioController` | Próprio | `POST /api/v1/usuarios/{id}/reset-password` | `HAS_ADMIN` (classe + método + service) | **Crítico (OWASP A01):** gera senha temporária e retorna no JSON; blindado também com `onlyAdminMakeChange`. |
| 1 | `UsuarioController` | Próprio | `PATCH /api/v1/usuarios/{id}` | `HAS_ADMIN` (classe + método + service) | **Crítico (OWASP A01):** altera `permissions`/`activated`; impede escalamento de privilégio. |
| 1 | `UsuarioController` | Herdado (`BaseController`) | `POST`, `GET`, `GET /select`, `GET /{id}`, `PUT /{id}`, `DELETE /{id}` | `HAS_ADMIN` (herdado da classe) | Fecha CRUD completo e `/select` de contas de acesso exclusivamente a administradores. |
| **2** | `AuditController` | Próprio | `GET /api/v1/auditoria/searchAuditFilter` | `HAS_ADMIN` (classe) | Logs forenses de auditoria visíveis apenas para `admin` (`sidebar.component.ts:316`). |
| **3** | `DashboardController` | Próprio | `GET /api/v1/dashboards/servidores-resumo` | `IS_AUTHENTICATED` (classe) | Rota `/home` carregada no login de **todos** os usuários (`auth.store.ts:128`); retorna só agregados (sem PII). |
| **4** | `ServidorController` | Herdado (`BaseController`) | `POST /api/v1/servidores` | `HAS_ADMIN_OR_RH` (classe) | Cadastro de servidores disponível para `admin` e `rh` (`authStore.canEdit()`). |
| 4 | `ServidorController` | Herdado (`BaseController`) | `PUT /api/v1/servidores/{id}` | `HAS_ADMIN_OR_RH` (classe) | Atualização cadastral restrita a `admin` e `rh`. |
| 4 | `ServidorController` | Herdado (`BaseController`) | `DELETE /api/v1/servidores/{id}` | `HAS_ADMIN_OR_RH` (classe) | Soft delete (desligamento) restrito a `admin` e `rh`. |
| 4 | `ServidorController` | Herdado (`BaseController`) | `GET /api/v1/servidores`, `GET /{id}`, `GET /select` | `HAS_ADMIN_OR_RH` (classe) | Dados cadastrais completos contêm PII/LGPD (CPF, endereço, filiação, telefone). |
| 4 | `ServidorController` | Próprio | `GET /api/v1/servidores/searchFilter` | `HAS_ADMIN_OR_RH` *(ver nota Passo 15)* | Consulta paginada de servidores ativos com PII. Requer guarda de 3 linhas no `ServidoresStore` do Angular. |
| 4 | `ServidorController` | Próprio | `GET /api/v1/servidores/excluded`, `GET /excluded/{id}`, `GET /searchExcluded` | `HAS_ADMIN_OR_RH` *(ver nota Passo 15)* | Dados de servidores desligados com PII/LGPD. |
| 4 | `ServidorController` | Próprio | `PATCH /api/v1/servidores/{id}/reactivate` | `HAS_ADMIN_OR_RH` (classe) | Readmissão de servidor restrita a `admin` e `rh` (`servidor-table.component.ts:210`). |
| 4 | `ServidorController` | Próprio | `GET /aniversariantes`, `GET /folha-ponto`, `GET /vinculos`, `GET /sistemas` | `HAS_ADMIN_OR_RH` (classe) | Todos os 4 relatórios de RH ficam sob `@if (authStore.canEdit())` (`sidebar.component.ts:325`). |
| 4 | `ServidorController` | Próprio | `POST /api/v1/servidores/{servidorId}/photo` | `HAS_ADMIN_OR_RH` (classe) | Upload de foto de perfil ocorre no `ServidorFormComponent` (`admin` e `rh`). |
| 4 | `ServidorController` | Próprio | `GET /api/v1/servidores/{servidorId}/photo` | `IS_AUTHENTICATED` (**override no método**) | `HeaderComponent` (`header.component.ts:207`) carrega a foto do usuário logado para **todos** os perfis. |
| **5** | `ServidorDocumentoController` | Próprio (5 rotas) | `POST /{servidorId}/documents`, `GET /{servidorId}/documents`, `GET /documents/{documentId}/link`, `DELETE /documents/{documentId}`, `DELETE /documents/batch` | `HAS_ADMIN_OR_RH` (classe) | Documentos PDF pessoais (LGPD); acessível somente na aba Documentos do `ServidorFormComponent` (`admin` e `rh`). |
| **6** | `CargoController` | Herdado (`BaseNameController`) | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/cadastros/cargos` protegida por `roleGuard` (`admin`) em `app.routes.ts:85-86`. |
| 6 | `CargoController` | Override (`BaseController`) | `GET /api/v1/cargos/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido no boot pelo `DominioService` (`dominio.service.ts:35`) e combos de `rh`. |
| **7** | `SetorController` | Herdado (`BaseNameController`) | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/cadastros/setores` protegida por `roleGuard` (`admin`) em `app.routes.ts:93-94`. |
| 7 | `SetorController` | Override (`BaseController`) | `GET /api/v1/setores/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido pelo `DominioService` (`dominio.service.ts:45`) e `FolhaPontoModalComponent`. |
| **8** | `VinculoController` | Herdado (`BaseNameController`) | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/cadastros/vinculos` protegida por `roleGuard` (`admin`) em `app.routes.ts:101-102`. |
| 8 | `VinculoController` | Override (`BaseController`) | `GET /api/v1/vinculos/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido pelo `DominioService` (`dominio.service.ts:55`). |
| **9** | `SistemaController` | Herdado (`BaseNameController`) | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/permissoes/sistemas` protegida por `roleGuard` (`admin`) em `app.routes.ts:130-131`. |
| 9 | `SistemaController` | Override (`BaseController`) | `GET /api/v1/sistemas/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido pelo `DominioService` (`dominio.service.ts:65`) e `SistemasVinculadosModalComponent`. |
| **10** | `ProcuradorController` | Herdado (`BaseNameController`) | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/permissoes/procuradores` protegida por `roleGuard` (`admin`) em `app.routes.ts:122-123`. |
| 10 | `ProcuradorController` | Override + Próprio | `GET /api/v1/procuradores/select` e `GET /api/v1/procuradores/select-combo` | `IS_AUTHENTICATED` (**override + método**) | `/select-combo` consumido pelo `DominioService` (`dominio.service.ts:75`) e `CertificadosVinculadosModalComponent`. |
| **11** | `StatusController` | Herdado + Próprio | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/cadastros/status` protegida por `roleGuard` (`admin`) em `app.routes.ts:109-110`. |
| 11 | `StatusController` | Override (`BaseController`) | `GET /api/v1/status/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido pelo `DominioService` (`dominio.service.ts:95`). |
| **12** | `AliasController` | Herdado + Próprio | `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN` (classe) | Tela `/permissoes/alias` protegida por `roleGuard` (`admin`) em `app.routes.ts:138-139`. |
| 12 | `AliasController` | Override (`BaseController`) | `GET /api/v1/alias/select` | `IS_AUTHENTICATED` (**override explícito**) | Consumido pelo `DominioService` (`dominio.service.ts:105`). |
| **13** | `FeriadoController` | Herdado + Próprio | `POST`, `PUT /{id}`, `PATCH /{id}/status`, `DELETE /{id}`, `GET`, `GET /{id}`, `GET /searchFilter` | `HAS_ADMIN_OR_RH` (classe) | Gestão de feriados da Folha de Ponto (`feriado-display.page.ts:51`), função operacional de `admin` e `rh`. |
| 13 | `FeriadoController` | Override + Próprio | `GET /api/v1/feriados/select` e `GET /api/v1/feriados/ativos` | `IS_AUTHENTICATED` (**override + método**) | Feriados ativos são dados públicos de calendário usados na Folha de Ponto (`relatorios.store.ts:111`). |

> **Nota técnica sobre herança no Spring Security 7 (`@EnableMethodSecurity`):**  
> Quando `@PreAuthorize` é declarada no nível da classe concreta (ex.: `CargoController`), o `PreAuthorizeAuthorizationManager` intercepta **tanto os métodos declarados na classe quanto os métodos públicos herdados de `BaseController`/`BaseNameController`** (`create`, `findAll`, `findById`, `update`, `delete`, `findByNome`). Quando um método específico é sobrescrito na subclasse com sua própria anotação `@PreAuthorize` (ex.: `findAllSelect()`), a anotação de **método** prevalece sobre a anotação de **classe**. Além disso, como `GlobalExceptionHandler` não captura `Exception.class` nem `AccessDeniedException`, falhas de `@PreAuthorize` fluem diretamente para o `ExceptionTranslationFilter` do Spring Security, retornando HTTP **`403 Forbidden`** para usuários autenticados sem permissão e **`401 Unauthorized`** para anônimos.

---

## 3. Passos de Execução Incremental com Códigos Completos

---

### Passo 1 — [F-01] Revisão do Javadoc de Segredo em `TokenService` e Rotação Operacional

> **Status no *working tree*:** O segredo literal `"P@uloP@tN@nda131105"` já foi removido localmente das linhas 40–42. Contudo, o comentário inserido afirma que o método valida entropia mínima de 256 bits — o que só será implementado na Fase 1 (`F-15`), pois hoje `buildHmacAlgorithm()` ainda aplica SHA-256. Ajuste o Javadoc para refletir o comportamento real sem expor segredos e execute o procedimento operacional de rotação.

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/security/TokenService.java`
- **Tipo do artefato:** `Security / Service`
- **Classe:** `TokenService`
- **Métodos afetados:** Javadoc de `getHmacAlgorithm()` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 36 a 46`

```java
    // O Algorithm é pré-computado uma única vez (memoização) e reutilizado em todas as
    // chamadas — antes era reconstruído a cada request, desperdiçando CPU/byte[].
    private volatile Algorithm cachedAlgorithm;

    // [FASE-0][F-01][INÍCIO REFATORAÇÃO] — Documentação limpa sem credenciais expostas e fiel ao comportamento atual (validação fail-fast de entropia prevista na Fase 1 / F-15)
    /**
     * Retorna a instância memoizada do algoritmo HMAC-SHA256 derivada da chave configurada
     * em {@code api.security.token.secret} (injetada via variável de ambiente {@code JWT_SECRET}).
     * <p>
     * Nunca armazene valores reais de segredo em comentários, código-fonte ou arquivos versionados.
     */
    // [FASE-0][F-01][FIM REFATORAÇÃO]
    private Algorithm getHmacAlgorithm() {
        Algorithm algorithm = cachedAlgorithm;
```

#### Procedimento Operacional Obrigatório (F-01 — Gestão de Segredos e Histórico Git)

1. **Gerar novo segredo criptográfico forte (>= 256 bits / 32 bytes aleatórios):**
   ```powershell
   # PowerShell (gera 48 bytes aleatórios em Base64 = 384 bits de entropia)
   $bytes = New-Object byte[] 48
   [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
   [Convert]::ToBase64String($bytes)
   ```
2. **Rotacionar `JWT_SECRET`** em todos os ambientes (`.env` local, Docker Compose de homologação e produção) que já utilizaram a chave antiga.
   - *Efeito esperado:* sessões ativas serão invalidadas e o `authInterceptor` do `cad-pgm-front` redirecionará os usuários para `/auth/login` com aviso `"Sua sessão expirou. Faça login novamente"`.
3. **Expurgar o segredo do histórico Git** (o commit `e242062` e anteriores ainda contêm a string no histórico) caso o repositório seja compartilhado ou hospedado em servidor Git corporativo/remoto:
   ```bash
   # Instalar git-filter-repo (https://github.com/newren/git-filter-repo)
   # Criar arquivo replacements.txt com: literal:P@uloP@tN@nda131105==>[REDACTED_SECRET]
   git filter-repo --replace-text replacements.txt --force
   # Coordenar com a equipe antes do push --force e remover replacements.txt após concluir
   ```

---

### Passo 2 — [F-02] Padronização Final da Chave SpEL em `DescricaoCaracteristicaService`

> **Status no *working tree*:** O bug HTTP 500 (`toLowerCase` sem `()`) já foi corrigido na linha 61 (`#descricao.trim().toLowerCase()`). Como ajuste de higiene na Fase 0, padronize o ramo falso de `: null` para `: ''`, alinhando com `CargoService`, `SetorService`, `SalaService` e `ServidorService` (evitando `null` dentro de chaves compostas `SimpleKey`).

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/inventario/service/DescricaoCaracteristicaService.java`
- **Tipo do artefato:** `Service`
- **Classe:** `DescricaoCaracteristicaService`
- **Métodos afetados:** `listarComFiltros(Integer, String, Boolean, Pageable)` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 58 a 68`

```java
    @Transactional(readOnly = true)
    // [FASE-0][F-02][INÍCIO REFATORAÇÃO] — Garante invocação válida .toLowerCase() na SpEL e normaliza ramo vazio para '' (padrão dos demais services)
    @Cacheable(value = CacheNames.INVENTARIO_AUXILIARES_PAGINADO,
            key = "{'caracteristicas', #tipoMovelId, #descricao != null && !#descricao.isBlank() ? " +
                    "#descricao.trim().toLowerCase() : '', #ativo, #pageable.pageNumber, " +
                    "#pageable.pageSize, #pageable.sort.toString()}")
    // [FASE-0][F-02][FIM REFATORAÇÃO]
    public Page<DescricaoCaracteristicaResponseDTO> listarComFiltros(
            Integer tipoMovelId,
            String descricao,
            Boolean ativo,
            Pageable pageable
    ) {
```

---

### Passo 3 — [F-03 + F-04 + F-05 + F-06] Endurecimento dos Arquivos YAML (`application.yml`, `application-dev.yml`, `application-prod.yml`)

#### 3.1. `application.yml`

- **Caminho completo do arquivo:** `src/main/resources/application.yml`
- **Tipo do artefato:** `YAML (Configuração Base)`
- **Chaves afetadas:** `spring.jpa.properties.hibernate.format_sql` (remoção da base), `spring.data.web.pageable` (confirmação), `management.endpoint.health` (`when_authorized`) `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 9 a 40`

```yaml
  jpa:
    open-in-view: false
    # [FASE-0][F-03][INÍCIO REFATORAÇÃO] — Removido hibernate.format_sql: true da configuração base para evitar overhead de formatação SQL em produção (movido para application-dev.yml)
#    properties:
#      hibernate:
#        generate_statistics: true
    # [FASE-0][F-03][FIM REFATORAÇÃO]
  flyway:
    enabled: true
    baseline-on-migrate: true
    baseline-version: 1
  servlet:
    multipart:
      max-file-size: 1536KB    # Exatos 1.5 MB (1.5 * 1024)
      max-request-size: 20480KB # Tamanho total da requisição 20MB
  # [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Trava global de paginação (compatível com o maior pageSize=100 usado na tela de Auditoria do cad-pgm-front)
  data:
    web:
      pageable:
        default-page-size: 20
        max-page-size: 100
  # [FASE-0][F-06][FIM REFATORAÇÃO]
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
      # [FASE-0][F-05][INÍCIO REFATORAÇÃO] — Impede exposição de detalhes de BD/disco/MinIO para chamadas anônimas em /actuator/health
      show-details: when_authorized
      show-components: when_authorized
      # [FASE-0][F-05][FIM REFATORAÇÃO]
```

#### 3.2. `application-dev.yml`

- **Caminho completo do arquivo:** `src/main/resources/application-dev.yml`
- **Tipo do artefato:** `YAML (Perfil Dev)`
- **Chaves afetadas:** `spring.jpa.properties.hibernate.format_sql`, `app.frontend.urls` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 7 a 11` e `Linhas 31 a 34`

```yaml
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: true
    # [FASE-0][F-03][INÍCIO REFATORAÇÃO] — SQL formatado habilitado exclusivamente no perfil de desenvolvimento
    properties:
      hibernate:
        format_sql: true
    # [FASE-0][F-03][FIM REFATORAÇÃO]
  mail:
```

```yaml
app:
  frontend:
    # [FASE-0][F-04][INÍCIO REFATORAÇÃO] — Sintaxe Spring (${VAR:default}) sem hífen Bash; http://localhost:4200 primeiro para ser a origem primária segura no reset de senha (F-14)
    urls: ${FRONTEND_URLS:http://localhost:4200,http://localhost:8081}
    # [FASE-0][F-04][FIM REFATORAÇÃO]
  mail:
```

#### 3.3. `application-prod.yml` (Verificação e Confirmação)

- **Caminho completo do arquivo:** `src/main/resources/application-prod.yml`
- **Tipo do artefato:** `YAML (Perfil Prod)`
- **Chaves afetadas:** `spring.jpa.show-sql` (linha 14), `app.frontend.urls` (linha 37), `management.endpoint.health` (linhas 59–63) `[JÁ APLICADO — CONFIRMAR]`
- **Localização exata no arquivo original:** `Linhas 11 a 15` e `Linhas 35 a 38`

```yaml
  jpa:
    hibernate:
      ddl-auto: validate
    # [FASE-0][F-03][INÍCIO REFATORAÇÃO] — Desativa SQL em stdout (evita pinning em Virtual Threads via PrintStream sincronizado e vazamento de schema)
    show-sql: false
    # [FASE-0][F-03][FIM REFATORAÇÃO]
```

```yaml
app:
  frontend:
    # [FASE-0][F-04][INÍCIO REFATORAÇÃO] — Fail-fast em produção: exige FRONTEND_URLS no ambiente (sem fallback localhost ou IP LAN)
    urls: ${FRONTEND_URLS}
    # [FASE-0][F-04][FIM REFATORAÇÃO]
```

> [!IMPORTANT]
> **Pré-requisito de Deploy em Produção (F-04):** Confirme que a variável `FRONTEND_URLS` está explicitamente definida no Docker Compose / `.env` de produção (ex.: `FRONTEND_URLS=https://cadpgm.natal.rn.gov.br`), sem espaços estranhos e com a URL principal do Angular em primeiro lugar (usada como origem primária no F-14). Sem ela, a aplicação falhará corretamente no startup (*fail-fast*).

---

### Passo 4 — [F-05] Correção dos 2 Bugs Ativos do Actuator em `SecurityConfig`

> **Atenção:** No estado atual do *working tree*, `SecurityConfig.java:64` tem o typo `"/actuator/health/readness"` (sem o `i`) e `SecurityConfig.java:66` está sem a barra inicial (`"actuator/**"`). Ambos devem ser corrigidos imediatamente!

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/config/SecurityConfig.java`
- **Tipo do artefato:** `Config / Security`
- **Classe:** `SecurityConfig`
- **Métodos afetados:** `securityFilterChain(HttpSecurity)` `[REFATORADO]` (e limpeza de import não utilizado na linha 7)
- **Localização exata no arquivo original:** `Linhas 3 a 8` e `Linhas 59 a 70`

```java
import br.gov.rn.natal.cadpgmapi.security.SecurityFilter;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
// [FASE-0][F-05][INÍCIO REFATORAÇÃO] — Removido import não utilizado org.springframework.boot.CommandLineRunner
// [FASE-0][F-05][FIM REFATORAÇÃO]
import org.springframework.context.annotation.Bean;
```

```java
                        // Liberar as rotas do Swagger para podermos testar a API
                        .requestMatchers(HttpMethod.GET,
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html"
                        ).permitAll()
                        // [FASE-0][F-05][INÍCIO REFATORAÇÃO] — Corrige typo '/readiness' e barra inicial em '/actuator/**'; restringe métricas/threaddump/info a ADMIN
                        // Probes de disponibilidade públicos (sem detalhes internos via show-details: when_authorized)
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/liveness",
                                "/actuator/health/readiness"
                        ).permitAll()
                        .requestMatchers("/actuator/**").hasAuthority(SecurityRoles.ADMIN)
                        // [FASE-0][F-05][FIM REFATORAÇÃO]
                        .requestMatchers("/error").permitAll()
                        // O resto da boate inteira: Só entra quem tem pulseira (autenticado)
                        .anyRequest().authenticated()
```

---

### Passo 5 — [F-06] Ajustes de Validação de Senha (Limite BCrypt 72 bytes) nos DTOs

#### 5.1. `ResetPasswordRequestDTO` (Corrigir mensagem contraditória residual)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/dto/response/email/ResetPasswordRequestDTO.java`
- **Tipo do artefato:** `DTO (record)`
- **Record:** `ResetPasswordRequestDTO` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 6 a 13`

```java
public record ResetPasswordRequestDTO(
        @NotBlank(message = "O token é obrigatório")
        String token,

        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Alinha mensagem de validação aos limites reais (8 a 72 caracteres / limite BCrypt)
        @NotBlank(message = "A nova senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        String newPassword
        // [FASE-0][F-06][FIM REFATORAÇÃO]
) {}
```

#### 5.2. `ForceChangePasswordRequestDTO` (Confirmar estado atual)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/auth/dto/request/ForceChangePasswordRequestDTO.java`
- **Tipo do artefato:** `DTO (record)`
- **Record:** `ForceChangePasswordRequestDTO` `[JÁ APLICADO — CONFIRMAR]`
- **Localização exata no arquivo original:** `Linhas 6 a 11`

```java
public record ForceChangePasswordRequestDTO(
        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Exige mínimo de 8 e teto de 72 caracteres (limite efetivo do BCrypt)
        @NotBlank(message = "A Senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        String newPassword
        // [FASE-0][F-06][FIM REFATORAÇÃO]
) {
}
```

#### 5.3. `UsuarioRequestDTO` (Alinhar criação/edição com senha ao padrão 8–72)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/dto/request/UsuarioRequestDTO.java`
- **Tipo do artefato:** `DTO (record)`
- **Record:** `UsuarioRequestDTO` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 19 a 23`

```java
        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Uniformiza política de senha (8 a 72 caracteres); compatível com 'pgm@1234' (8 chars) enviado pelo cad-pgm-front
        @Schema(description = "Senha do usuário", example = "Senha@123")
        @NotBlank(message = "A Senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        String password,
        // [FASE-0][F-06][FIM REFATORAÇÃO]
```

#### 5.4. `UsuarioRegisterRequestDTO` (Consistência até remoção na Fase 1 / F-12)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/dto/request/UsuarioRegisterRequestDTO.java`
- **Tipo do artefato:** `DTO (record)`
- **Record:** `UsuarioRegisterRequestDTO` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 25 a 29`

```java
        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Alinha teto BCrypt (72) e mínimo (8) até remoção definitiva da classe órfã na Fase 1 (F-12)
        @Schema(description = "Senha do usuário", example = "Senha@123")
        @NotBlank(message = "A Senha é obrigatória")
        @Size(min = 8, max = 72, message = "A senha deve ter entre 8 e 72 caracteres")
        String password
        // [FASE-0][F-06][FIM REFATORAÇÃO]
) {
}
```

#### 5.5. `LoginRequestDTO` (Proteção contra DoS de BCrypt sem quebrar contas legadas)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/auth/dto/request/LoginRequestDTO.java`
- **Tipo do artefato:** `DTO (record)`
- **Record:** `LoginRequestDTO` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 1 a 12`

```java
package br.gov.rn.natal.cadpgmapi.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
// [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Import de @Size para limitar tamanho máximo no login (sem exigir min=8 para não travar senhas legadas)
import jakarta.validation.constraints.Size;
// [FASE-0][F-06][FIM REFATORAÇÃO]

public record LoginRequestDTO(
        @NotBlank(message = "O Login é obrigatório")
        @Size(max = 30, message = "O Login deve ter no máximo 30 caracteres")
        String userName,

        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Apenas teto max=72 (previne CPU DoS no BCrypt sem bloquear usuários legados com senhas de 6-7 caracteres)
        @NotBlank(message = "A senha é obrigatória")
        @Size(max = 72, message = "A senha deve ter no máximo 72 caracteres")
        String password
        // [FASE-0][F-06][FIM REFATORAÇÃO]
) {
}
```

---

### Passo 6 — [F-06] Alinhamento da Trava de Paginação em `BaseController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/generic/BaseController.java`
- **Tipo do artefato:** `Controller (Abstrato)`
- **Classe:** `BaseController`
- **Métodos afetados:** `findAll(Pageable)` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 58 a 70`

```java
    public Page<Res> findAll(@ParameterObject Pageable rawPageable) {
        // 1. Extraímos a página e o tamanho de forma segura (com fallback para 0 e 20)
        int page = rawPageable.isPaged() ? rawPageable.getPageNumber() : 0;
        int size = rawPageable.isPaged() ? rawPageable.getPageSize() : 20;

        // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Alinha trava manual ao teto global spring.data.web.pageable.max-page-size (100)
        // 2. TRAVA DE SEGURANÇA ABSOLUTA
        if (size > 100 || size < 1) {
            size = 20; // Força 20 se vier um número acima do teto global ou negativo
        }
        // [FASE-0][F-06][FIM REFATORAÇÃO]
        if (page < 0) {
            page = 0;
        }
```

> **Nota sobre `@Valid` nos endpoints (F-06):** A varredura em todos os 26 controllers do projeto confirmou que todos os `@RequestBody` já possuem `@Valid` no *working tree* (incluindo `ServidorController.reactivate` na linha 226 e `ServidorDocumentoController.deleteDocumentsInBatch` na linha 113). A evolução do `@Valid` em `List<Integer>` de `ServidorDocumentoController` (`@Validated` + `@NotEmpty List<@NotNull @Positive Integer>`) será consolidada junto com o `@PreAuthorize` no **Passo 14** para evitar editar o mesmo arquivo duas vezes.

---

### Passo 7 — [F-14] Blindagem contra *Origin Header Injection*, Enumeração de E-mails e Retenção de Transação SMTP em `PasswordResetService`

> **Verificação crítica de JPA (`open-in-view: false`):** Confirmamos em `UsuarioRepository.java:36-43` que `findByEmail(String)` executa `LEFT JOIN FETCH u.servidor s LEFT JOIN FETCH u.permissions`. Logo, ao remover `@Transactional` de `requestEmailRecovery`, a consulta executa em transação curta própria do repositório (< 5 ms), libera imediatamente a conexão HikariCP de volta ao pool **antes** da chamada SMTP, e **não há risco de `LazyInitializationException`** ao invocar `user.getEmail()`!

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/service/email/PasswordResetService.java`
- **Tipo do artefato:** `Service`
- **Classe:** `PasswordResetService`
- **Métodos afetados:** Construtor `[NOVO]`, `requestEmailRecovery(String, String)` `[REFATORADO]`, `buildRecoveryUrl(String, String)` `[REFATORADO]`, `resolveSafeOrigin(String)` `[NOVO]`, `normalizeOrigin(String)` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 1 a 57`

```java
package br.gov.rn.natal.cadpgmapi.service.email;

import br.gov.rn.natal.cadpgmapi.audit.AuditContextHolder;
import br.gov.rn.natal.cadpgmapi.audit.annotations.Auditable;
import br.gov.rn.natal.cadpgmapi.audit.enums.AuditAction;
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
// [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Removido ResourceNotFoundException (não lança mais 404) e adicionados imports para allowlist, log e Optional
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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
// [FASE-0][F-14][FIM REFATORAÇÃO]

@Service
// [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Construtor explícito para injetar, normalizar e validar fail-fast a allowlist app.frontend.urls
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final UsuarioRepository usuarioRepository;
    private final EmailService emailService;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final List<String> allowedFrontendOrigins;
    private final String primaryFrontendUrl;

    public PasswordResetService(
            UsuarioRepository usuarioRepository,
            EmailService emailService,
            TokenService tokenService,
            PasswordEncoder passwordEncoder,
            ApplicationEventPublisher eventPublisher,
            @Value("${app.frontend.urls}") List<String> configuredFrontendUrls
    ) {
        this.usuarioRepository = usuarioRepository;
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

    // SEM @Transactional: findByEmail já usa LEFT JOIN FETCH em servidor/permissions em transação própria do repositório,
    // liberando a conexão JDBC do HikariCP antes da chamada síncrona SMTP.
    @Auditable(action = AuditAction.PASSWORD_RECOVERY, entity = "Segurança")
    public void requestEmailRecovery(String email, String origin) {
        Optional<Usuario> userOpt = usuarioRepository.findByEmail(email.trim());

        // Retorno silencioso (AuthController devolve 200 OK genérico) — previne enumeração de e-mails
        if (userOpt.isEmpty()) {
            AuditContextHolder.setEntityName("Segurança");
            AuditContextHolder.setFriendlyId("N/A");
            AuditContextHolder.setLogDetalhes("Solicitação de recuperação ignorada: e-mail não localizado na base.");
            return;
        }

        Usuario user = userOpt.get();

        // Alimenta os detalhes da auditoria antes do envio
        AuditContextHolder.setEntityName("Usuário");
        AuditContextHolder.setFriendlyId(user.getUsername());
        AuditContextHolder.setLogDetalhes("Link para recuperação de senha enviado para o e-mail: " + user.getEmail());

        // Delega a geração para o TokenService (Stateless)
        String token = tokenService.generatePasswordRecoveryToken(user);

        // Monta a URL validando estritamente a origem contra a allowlist app.frontend.urls
        String frontendUrl = buildRecoveryUrl(token, origin);
        emailService.sendEmailRecovery(user.getEmail(), frontendUrl);
    }

    private String buildRecoveryUrl(String token, String origin) {
        String safeOrigin = resolveSafeOrigin(origin);
        return safeOrigin + "/auth/redefinir-senha?token=" + token;
    }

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
    // [FASE-0][F-14][FIM REFATORAÇÃO]

    @Transactional
    @Auditable(action = AuditAction.PASSWORD_RESET, entity = "Segurança")
    public void resetPassword(String token, String newPassword) {
```

> **Nota sobre `AuthController.java`:** Não exige alteração! As linhas `70–81` de `AuthController.java` já recebem `Origin` (`required = false`), delegam para `passwordResetService.requestEmailRecovery(dto.email(), origin)` e retornam HTTP `200 OK` com `"Se o e-mail existir em nossa base, um link de recuperação foi enviado."`.

---

### Passo 8 — [F-14] HTML Escaping nos E-mails Institucionais em `EmailService`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/service/email/EmailService.java`
- **Tipo do artefato:** `Service`
- **Classe:** `EmailService`
- **Métodos afetados:** `sendEmailRecovery(String, String)` `[REFATORADO]`, `enviarEmailCertificadosAVencer(List<ProcuradorResponseDTO>)` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 12 a 16`, `Linhas 35 a 64` e `Linhas 131 a 150`

```java
import org.springframework.stereotype.Service;
// [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Imports para HTML escaping (Spring HtmlUtils) e nulabilidade segura
import org.springframework.web.util.HtmlUtils;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
// [FASE-0][F-14][FIM REFATORAÇÃO]
```

```java
    public void sendEmailRecovery(String recipient, String link) {
        // [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Validação defensiva de protocolo HTTP(S) e HTML escaping no link
        if (link == null || (!link.startsWith("https://") && !link.startsWith("http://"))) {
            throw new BusinessException("URL de recuperação inválida.");
        }
        String safeLink = HtmlUtils.htmlEscape(link);
        // [FASE-0][F-14][FIM REFATORAÇÃO]

        try {
            // 1. Cria a mensagem MIME (que suporta HTML)
            MimeMessage message = mailSender.createMimeMessage();

            // 2. O Helper facilita a montagem do e-mail. O "true" indica multipart, e setamos o padrão UTF-8 para acentuação.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(remetente);
            helper.setTo(recipient);
            helper.setSubject("Recuperação de Senha - PGM TI");

            // 3. Monta o corpo do e-mail em HTML com o botão estilizado
            String htmlMsg = "<div style='font-family: Arial, sans-serif; color: #333333; line-height: 1.6; max-width: 600px; margin: 0 padding 0;'>"
                    + "<div style='text-align: left; margin-bottom: 25px;'>"
                    + "  <img src='cid:logoPgm' alt='Logomarca PGM' style='max-width: 250px; height: auto;' />"
                    + "</div>"
                    + "<h2>Recuperação de Senha</h2>"
                    + "<p>Você solicitou a recuperação da sua senha.</p>"
                    + "<p>Clique no botão abaixo para redefinir sua senha de acesso:</p>"
                    + "<div style='margin: 25px 0;'>"
                    // [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Interpolação segura com link escapado
                    + "  <a href='" + safeLink + "' "
                    // [FASE-0][F-14][FIM REFATORAÇÃO]
                    + "     style='background-color: #007BFF; color: #FFFFFF; padding: 12px 25px; "
```

```java
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");

            for (ProcuradorResponseDTO p : procuradores) {
                // [FASE-0][F-14][INÍCIO REFATORAÇÃO] — Escapa todos os campos dinâmicos antes de injetar no HTML do e-mail
                String dataFormatada = p.dataExpiracao() != null ? p.dataExpiracao().format(formatter) : "N/D";
                String nomeSeguro = HtmlUtils.htmlEscape(Objects.toString(p.nome(), ""));
                String tipoSeguro = HtmlUtils.htmlEscape(Objects.toString(p.tipoCertificado(), "N/D"));
                String dataSegura = HtmlUtils.htmlEscape(dataFormatada);

                htlmMsg = htlmMsg
                        + "<tr>"
                        + "<td style='border: 1px solid #dddddd; padding: 8px;'>"
                        + nomeSeguro
                        + "</td>"
                        + "<td style='border: 1px solid #dddddd; padding: 8px; text-align: center;'>"
                        + tipoSeguro
                        + "</td>"
                        + "<td style='border: 1px solid #dddddd; padding: 8px; text-align: right; color: #FF2C2C; font-weight: bold;'>"
                        + dataSegura
                        + "</td>"
                        + "</tr>";
                // [FASE-0][F-14][FIM REFATORAÇÃO]
            }
```

---

### Passo 9 — [F-13] Padronização de Todas as Constantes de Perfil em `SecurityRoles` (e `ChamadoManutencaoService`)

#### 9.1. `SecurityRoles.java`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/security/SecurityRoles.java`
- **Tipo do artefato:** `Security (Constantes)`
- **Classe:** `SecurityRoles` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 1 a 16`

```java
package br.gov.rn.natal.cadpgmapi.security;

public final class SecurityRoles {

    private SecurityRoles() {
        // Classe utilitária - não instanciável
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Padroniza todas as 9 roles reais do sistema + expressões SpEL compile-time para @PreAuthorize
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

    // Expressões SpEL constantes em tempo de compilação (evitam magic strings e overhead de T(...) no @PreAuthorize)
    public static final String HAS_ADMIN = "hasAuthority('" + ADMIN + "')";
    public static final String HAS_ADMIN_OR_RH = "hasAnyAuthority('" + ADMIN + "', '" + RH + "')";
    public static final String HAS_ADMIN_OR_DAGLC = "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "')";
    public static final String HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO =
            "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "', '" + ALMOXARIFADO + "')";
    public static final String HAS_GESTAO_MANUTENCAO =
            "hasAnyAuthority('" + ADMIN + "', '" + ADMIN_DAGLC + "') or hasAllAuthorities('" + ALMOXARIFADO + "', '" + TRAMITADOR + "')";
    public static final String IS_AUTHENTICATED = "isAuthenticated()";
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 9.2. `ChamadoManutencaoService.java` (Eliminação de *magic string* `"admin-daglc"`)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/manutencao/service/ChamadoManutencaoService.java`
- **Tipo do artefato:** `Service`
- **Classe:** `ChamadoManutencaoService`
- **Campo afetado:** `PERFIS_VISAO_IRRESTRITA_FILHA` `[REFATORADO]` (import `SecurityRoles` já existe na linha 21!)
- **Localização exata no arquivo original:** `Linhas 40 a 46`

```java
@Service
@RequiredArgsConstructor
public class ChamadoManutencaoService {
    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Substitui magic strings por constantes de SecurityRoles
    private static final Set<String> PERFIS_VISAO_IRRESTRITA_FILHA = Set.of(
            SecurityRoles.ADMIN,
            SecurityRoles.ADMIN_DAGLC
    );
    // [FASE-0][F-13][FIM REFATORAÇÃO]

    private final ChamadoManutencaoRepository chamadoRepository;
```

> **Opcional (Padronização DRY em `manutencao/` e `inventario/` sem alterar regras existentes):** Com `HAS_ADMIN_OR_DAGLC`, `HAS_ADMIN_OR_DAGLC_OR_ALMOXARIFADO` e `HAS_GESTAO_MANUTENCAO` agora disponíveis em `SecurityRoles`, as magic strings `'admin-daglc'` em `CatalogoManutencaoController` (9 métodos), `ChamadoManutencaoController` (7 métodos), `RequisicaoEcidadeController` (1 método), `SalaController` (4 métodos), `DescricaoCaracteristicaController` (3 métodos), `InventarioController` (6 métodos) e `TipoMovelController` (3 métodos) podem ser substituídas pelas novas constantes no mesmo commit ou na Fase 2 (F-20), sem qualquer alteração de comportamento.

---

### Passo 10 — [F-13] Blindagem de Defesa em Profundidade em `UsuarioService`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/service/UsuarioService.java`
- **Tipo do artefato:** `Service`
- **Classe:** `UsuarioService`
- **Métodos afetados:** `updateProfile` `[REFATORADO]`, `resetPasswordByAdmin` `[REFATORADO]`, `beforeCreate` `[REFATORADO]`, `beforeUpdate` `[REFATORADO]`, `beforeSave` `[REFATORADO]`, `beforeDelete` `[REFATORADO]`, `onlyAdminMakeChange` `[REFATORADO]`, `requireAdminAuthority` `[NOVO]`, `hasAdminAuthority` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 18 a 44`, `Linhas 70 a 163`, `Linhas 222 a 320` e `Linhas 334 a 357`

```java
import br.gov.rn.natal.cadpgmapi.exception.BusinessException;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports de ForbiddenException, SecurityRoles e GrantedAuthority para defesa em profundidade
import br.gov.rn.natal.cadpgmapi.exception.ForbiddenException;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import br.gov.rn.natal.cadpgmapi.mapper.UsuarioMapper;
```

```java
import org.springframework.security.core.Authentication;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Import de GrantedAuthority para checagem de autoridade na camada de serviço
import org.springframework.security.core.GrantedAuthority;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import org.springframework.security.core.context.SecurityContextHolder;
```

```java
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Usuário")
    public UsuarioResponseDTO updateProfile(Integer id, UsuarioUpdateDTO dto) {
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Exige privilégio ADMIN na camada de serviço (defesa em profundidade)
        requireAdminAuthority();
        // [FASE-0][F-13][FIM REFATORAÇÃO]

        // Busca o usuário atual no banco
        Usuario existingUsuario = usuarioRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado."));

        // TRAVA: Impede reativação se o servidor estiver com status 'excluído'
        if (existingUsuario.getServidor() != null && existingUsuario.getServidor().isExcluded() && dto.activated()) {
            throw new BusinessException(
                    "O servidor vinculado encontra-se com cadastro <strong>excluído/desligado</strong>. " +
                            "Não é permitido reativar o seu perfil de acesso."
            );
        }

        if (!existingUsuario.getUsername().equalsIgnoreCase(dto.userName().trim())) {
            usuarioRepository.findByUserName(dto.userName().trim()).ifPresent(u -> {
                if (!u.getId().equals(id)) {
                    throw new BusinessException("Este login (<strong>" + dto.userName() + "</strong>) já está em uso.");
                }
            });
        }

        // Só o próprio Administrador Geral pode alterar os dados dele
        onlyAdminMakeChange(existingUsuario);

        // 1. Tira o SNAPSHOT ANTIGO usando o mapper genérico do pai
        UsuarioResponseDTO oldSnapshot = mapper.toDto(existingUsuario);

        existingUsuario.setUserName(dto.userName().trim());
        existingUsuario.setActivated(dto.activated());
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Bloqueia alteração de permissions por não-admins e evita sobrescrever com null ou Set imutável
        if (dto.permissions() != null) {
            if (!hasAdminAuthority()) {
                throw new ForbiddenException("Apenas administradores podem alterar permissões de usuário.");
            }
            existingUsuario.setPermissions(new HashSet<>(dto.permissions()));
        }
        // [FASE-0][F-13][FIM REFATORAÇÃO]
        existingUsuario.setForcePasswordChange(dto.forcePasswordChange());
```

```java
    @Transactional
    @Auditable(action = AuditAction.UPDATE, entity = "Usuário")
    public AdminResetPasswordResponseDTO resetPasswordByAdmin(Integer id) {
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Exige privilégio ADMIN e protege o Super Admin 'pgmnet' contra reset por terceiros
        requireAdminAuthority();

        Usuario existingUsuario = repository.findById(id)
                .orElseThrow(() -> new BusinessException("Usuário não encontrado"));

        onlyAdminMakeChange(existingUsuario);
        // [FASE-0][F-13][FIM REFATORAÇÃO]

        // TRAVA: Bloqueia geração de senha provisória para usuário cujo servidor foi desligado
        if (existingUsuario.getServidor() != null && existingUsuario.getServidor().isExcluded()) {
```

```java
    @Override
    protected void beforeCreate(UsuarioRequestDTO dto) {
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Defesa em profundidade na criação de usuários
        requireAdminAuthority();
        // [FASE-0][F-13][FIM REFATORAÇÃO]
        if (ADMIN_USERNAME.equalsIgnoreCase(dto.userName())) {
```

```java
    @Override
    protected void beforeUpdate(UsuarioRequestDTO dto, Usuario entity) {
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Defesa em profundidade na atualização completa (PUT) de usuários
        requireAdminAuthority();
        // [FASE-0][F-13][FIM REFATORAÇÃO]
        onlyAdminMakeChange(entity);
```

```java
        // Só injeta a permissão "guest" se a lista estiver vazia (novo usuário sem permissões)
        if (entity.getPermissions() == null || entity.getPermissions().isEmpty()) {
            // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Substitui magic string "guest" por SecurityRoles.GUEST
            entity.setPermissions(new HashSet<>(Set.of(SecurityRoles.GUEST)));
            // [FASE-0][F-13][FIM REFATORAÇÃO]
        }
```

```java
    @Override
    protected void beforeDelete(Usuario entity) {
        if (entity == null) return;
        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Defesa em profundidade na exclusão de usuários
        requireAdminAuthority();
        // [FASE-0][F-13][FIM REFATORAÇÃO]

        String loggedUser = getLoggedUser();
```

```java
    // Method utilitário que impede outro usuário de alterar os dados do Administrador Geral
    private void onlyAdminMakeChange(Usuario existingUsuario) {
        String loggedUser = getLoggedUser();
        String targetUser = existingUsuario.getUsername().trim();

        // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Lança ForbiddenException (HTTP 403) ao tentar alterar/resetar a conta 'pgmnet' por outro usuário
        if (ADMIN_USERNAME.equalsIgnoreCase(targetUser)) {
            if (!ADMIN_USERNAME.equalsIgnoreCase(loggedUser)) {
                throw new ForbiddenException("ACESSO NEGADO: Apenas o próprio Administrador Geral pode alterar ou resetar os seus dados.");
            }
        }
    }

    private void requireAdminAuthority() {
        if (!hasAdminAuthority()) {
            throw new ForbiddenException("Acesso negado: operação restrita a administradores do sistema.");
        }
    }

    private boolean hasAdminAuthority() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(SecurityRoles.ADMIN::equalsIgnoreCase);
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

---

### Passo 11 — [F-13] Proteção de `UsuarioController`, `AuditController` e `DashboardController` (3 de 13 Controllers)

#### 11.1. `UsuarioController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/UsuarioController.java`
- **Tipo do artefato:** `Controller` (estende `BaseController`)
- **Classe:** `UsuarioController`
- **Métodos afetados:** Nível de classe (cobre todos os 6 métodos herdados de `BaseController` + 4 métodos próprios) + anotação explícita em `resetSenhaAdmin` e `updateProfile` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 10 a 28` e `Linhas 64 a 81`

```java
import br.gov.rn.natal.cadpgmapi.entity.Usuario;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports de SecurityRoles e @PreAuthorize
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import br.gov.rn.natal.cadpgmapi.service.UsuarioService;
```

```java
@RestController
@RequestMapping("/api/v1/usuarios")
@Tag(name = "Usuários", description = "API de gestão de Usuários do sistema")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Restringe todas as rotas de Usuários (próprias e herdadas de BaseController, incluindo POST/PUT/DELETE/GET/select) exclusivamente a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class UsuarioController extends BaseController<Usuario, UsuarioRequestDTO, UsuarioResponseDTO, Integer> {
```

```java
    @PostMapping("/{id}/reset-password")
    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Declaração explícita no endpoint crítico de reset de senha administrativa
    @PreAuthorize(SecurityRoles.HAS_ADMIN)
    // [FASE-0][F-13][FIM REFATORAÇÃO]
    @Operation(summary = "Admin: Resetar senha de um usuário",
            description = "Gera uma senha aleatória e força troca no próximo login."
    )
    public ResponseEntity<AdminResetPasswordResponseDTO> resetSenhaAdmin(@PathVariable Integer id) {
        return ResponseEntity.ok(usuarioService.resetPasswordByAdmin(id));
    }

    @PatchMapping("/{id}")
    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Declaração explícita no endpoint de atualização de perfil/permissões
    @PreAuthorize(SecurityRoles.HAS_ADMIN)
    // [FASE-0][F-13][FIM REFATORAÇÃO]
    @Operation(summary = "Atualizar Perfil do Usuário",
            description = "Atualiza os dados cadastrais do usuário sem modificar a senha.")
    public ResponseEntity<UsuarioResponseDTO> updateProfile(
            @PathVariable Integer id,
            @Valid @RequestBody UsuarioUpdateDTO dto) {

        return ResponseEntity.ok(usuarioService.updateProfile(id, dto));
    }
}
```

#### 11.2. `AuditController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/audit/controllers/AuditController.java`
- **Tipo do artefato:** `Controller`
- **Classe:** `AuditController`
- **Métodos afetados:** Nível de classe + `getAuditLogs` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 5 a 25`

```java
import br.gov.rn.natal.cadpgmapi.audit.services.AuditService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports de SecurityRoles e @PreAuthorize
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
```

```java
@RestController
@RequestMapping("/api/v1/auditoria")
@Tag(name = "Auditoria", description = "API de Gestão de Auditoria")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Logs de auditoria restritos exclusivamente ao perfil ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class AuditController {
```

#### 11.3. `DashboardController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/dashboard/controller/DashboardController.java`
- **Tipo do artefato:** `Controller`
- **Classe:** `DashboardController`
- **Métodos afetados:** Nível de classe (`getResumoGeral`) `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 4 a 16`

```java
import br.gov.rn.natal.cadpgmapi.dashboard.service.DashboardService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports de SecurityRoles e @PreAuthorize
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
```

```java
@RestController
@RequestMapping("/api/v1/dashboards")
@Tag(name = "Dashboards", description = "Endpoints para indicadores e gráficos gerenciais")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Declaração explícita: rota /home carregada por todo usuário autenticado após login (retorna apenas totais agregados sem PII)
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class DashboardController {
```

---

### Passo 12 — [F-13] Proteção dos 7 Controllers de Tabelas Auxiliares com Override Explícito de `/select` (10 de 13 Controllers)

> **Padrão Arquitetural Aplicado:** `@PreAuthorize(SecurityRoles.HAS_ADMIN)` no nível da classe fecha **automaticamente** `POST`, `PUT /{id}`, `DELETE /{id}`, `GET`, `GET /{id}` e `GET /searchFilter` (próprios e herdados de `BaseController`/`BaseNameController`), enquanto o **override explícito** de `findAllSelect()` (`GET /select`) com `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` garante funcionamento ininterrupto do `DominioService` e de todos os combos do `cad-pgm-front`.

#### 12.1. `CargoController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/CargoController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `CargoController`
- **Métodos afetados:** Nível de classe `[REFATORADO]`, override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 7 a 30`

```java
import br.gov.rn.natal.cadpgmapi.service.CargoService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em CargoController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cargos")
@Tag(name = "Cargos", description = "API de gestão de cargos")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Cargos restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class CargoController extends BaseNameController<Cargo, CargoRequestDTO, CargoResponseDTO, Integer> {

    // Construtor
    public CargoController(CargoService service) {
        super(service);

    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(CargoResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService (cad-pgm-front)
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<CargoResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.2. `SetorController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/SetorController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `SetorController`
- **Métodos afetados:** Nível de classe `[REFATORADO]`, override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 7 a 31`

```java
import br.gov.rn.natal.cadpgmapi.service.SetorService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em SetorController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/setores")
@Tag(name = "Setores", description = "API de gestão de setores")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Setores restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class SetorController extends BaseNameController<Setor, SetorRequestDTO, SetorResponseDTO, Integer> {

    // Construtor
    public SetorController(SetorService service) {
        super(service);
    }

    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(SetorResponseDTO dto) {
        return dto.id();
    }

    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService e Folha de Ponto
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<SetorResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.3. `VinculoController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/VinculoController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `VinculoController`
- **Métodos afetados:** Nível de classe `[REFATORADO]`, override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 8 a 30`

```java
import br.gov.rn.natal.cadpgmapi.service.VinculoService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em VinculoController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/vinculos")
@Tag(name = "Vínculos", description = "API de gestão de vínculos")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Vínculos restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class VinculoController extends BaseNameController<Vinculo, VinculoRequestDTO, VinculoResponseDTO, Integer> {
    // Construtor
    public VinculoController(VinculoService service) {
        super(service);
    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(VinculoResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<VinculoResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.4. `SistemaController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/SistemaController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `SistemaController`
- **Métodos afetados:** Nível de classe `[REFATORADO]`, override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 7 a 29`

```java
import br.gov.rn.natal.cadpgmapi.service.SistemaService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em SistemaController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sistemas")
@Tag(name = "Sistemas", description = "API de gestão de sistemas")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Sistemas restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class SistemaController extends BaseNameController<Sistema, SistemaRequestDTO, SistemaResponseDTO, Integer> {
    // Construtor
    public SistemaController(SistemaService service) {
        super(service);

    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(SistemaResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService e Relatório de Sistemas Vinculados
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<SistemaResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.5. `ProcuradorController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/ProcuradorController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `ProcuradorController`
- **Métodos afetados:** Nível de classe `[REFATORADO]`, override `findAllSelect()` `[NOVO]`, `getProcuradoresSelect()` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 8 a 45`

```java
import br.gov.rn.natal.cadpgmapi.service.ProcuradorService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em ProcuradorController
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/procuradores")
@Tag(name = "Procuradores", description = "API de gestão de procuradores")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Procuradores/Certificados restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class ProcuradorController extends BaseNameController<
        Procurador, ProcuradorRequestDTO, ProcuradorResponseDTO, Integer> {

    private final ProcuradorService procuradorService;

    // Construtor
    public ProcuradorController(ProcuradorService service, ProcuradorService procuradorService) {
        super(service);
        this.procuradorService = procuradorService;
    }
    // Implementação obrigatória do método abstrato do pai!
    @Override
    protected Integer getIdFromDto(ProcuradorResponseDTO dto) {
        return dto.id();
    }
    @Override
    protected String getDefaultSortProperty() {
        return "nome";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select e /select-combo para combos no DominioService e Relatório de Certificados
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<ProcuradorResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }

    @GetMapping("/select-combo")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(summary = "Buscar lista de procuradores resumida",
            description = "Retorna lista de procuradores com ID e Nome para preenchimento de combos")
    public List<ProcuradorSelectDTO> getProcuradoresSelect() {
        return procuradorService.listarProcuradoresSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.6. `StatusController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/StatusController.java`
- **Tipo do artefato:** `Controller` (estende `BaseController`)
- **Classe:** `StatusController`
- **Métodos afetados:** Nível de classe `[REFATORADO]` (protege herdados + `/searchFilter`), override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 7 a 45`

```java
import br.gov.rn.natal.cadpgmapi.service.StatusService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em StatusController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/status")
@Tag(name = "Status", description = "API de gestão de Status")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Status restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class StatusController extends BaseController<Status, StatusRequestDTO, StatusResponseDTO, Integer> {
```

```java
    // O ENDPOINT DE FILTRO CUSTOMIZADO SÓ DELE
    @GetMapping("/searchFilter")
    @Operation(summary = "Buscar Status por nome com paginação")
    public Page<StatusResponseDTO> findByEmail(
            @RequestParam(required = false) String descricao,
            @ParameterObject Pageable pageable) {

        return statusService.findByFilterDescricao(descricao, pageable);
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<StatusResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

#### 12.7. `AliasController`

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/AliasController.java`
- **Tipo do artefato:** `Controller` (estende `BaseController`)
- **Classe:** `AliasController`
- **Métodos afetados:** Nível de classe `[REFATORADO]` (protege herdados + `/searchFilter`), override `findAllSelect()` `[NOVO]`
- **Localização exata no arquivo original:** `Linhas 7 a 45`

```java
import br.gov.rn.natal.cadpgmapi.service.AliasService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em AliasController e override de /select
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import java.util.List;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/alias")
@Tag(name = "Alias", description = "API de gestão de alias para email")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — CRUD e pesquisa administrativa de Aliases de E-mail restritos a ADMIN
@PreAuthorize(SecurityRoles.HAS_ADMIN)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class AliasController extends BaseController<Alias, AliasRequestDTO, AliasResponseDTO, Integer> {
```

```java
    // O ENDPOINT DE FILTRO CUSTOMIZADO SÓ DELE
    @GetMapping("/searchFilter")
    @Operation(summary = "Buscar Alias por email com paginação")
    public Page<AliasResponseDTO> findByEmail(
            @RequestParam(required = false) String email,
            @ParameterObject Pageable pageable) {

        return aliasService.findByFilterEmail(email, pageable);
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera /select para preenchimento de combos no DominioService
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<AliasResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]
}
```

---

### Passo 13 — [F-13] Proteção de `FeriadoController` (11 de 13 Controllers)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/FeriadoController.java`
- **Tipo do artefato:** `Controller` (estende `BaseNameController`)
- **Classe:** `FeriadoController`
- **Métodos afetados:** Nível de classe `[REFATORADO]` (`admin` e `rh`), override `findAllSelect()` `[NOVO]`, `getAtivos(Integer)` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 8 a 58`

```java
import br.gov.rn.natal.cadpgmapi.service.FeriadoService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports para RBAC em FeriadoController
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/feriados")
@Tag(name = "Feriados", description = "API de gestão de feriados e pontos facultativos para a Folha de Ponto")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Gestão (CRUD, status e pesquisa paginada) de feriados restrita a ADMIN e RH
@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class FeriadoController extends BaseNameController<Feriado, FeriadoRequestDTO, FeriadoResponseDTO, Integer> {
    private final FeriadoService feriadoService;

    public FeriadoController(FeriadoService service) {
        super(service);
        this.feriadoService = service;
    }

    @Override
    protected Integer getIdFromDto(FeriadoResponseDTO dto) {
        return dto.id();
    }

    @Override
    protected String getDefaultSortProperty() {
        return "data";
    }

    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Leitura pública de feriados ativos/select liberada para qualquer usuário autenticado (sem PII)
    @Override
    @GetMapping("/select")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public List<FeriadoResponseDTO> findAllSelect() {
        return super.findAllSelect();
    }

    @GetMapping("/ativos")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @Operation(
            summary = "Buscar feriados ativos para a folha de ponto",
            description = "Retorna feriados com ativo=true, opcionalmente filtrados por mês"
    )
    public ResponseEntity<List<FeriadoResponseDTO>> getAtivos(
            @RequestParam(required = false) Integer mes) {
        return ResponseEntity.ok(feriadoService.findAtivos(mes));
    }
    // [FASE-0][F-13][FIM REFATORAÇÃO]

    @PatchMapping("/{id}/status")
    @Operation(
            summary = "Alternar status do checkbox de inclusão na folha de ponto",
            description = "Atualiza o campo ativo do feriado"
    )
    public ResponseEntity<FeriadoResponseDTO> toggleStatus(
            @PathVariable Integer id,
            @Valid @RequestBody FeriadoStatusPatchDTO dto) {
        return ResponseEntity.ok(feriadoService.toggleStatus(id, dto.ativo()));
    }
}
```

---

### Passo 14 — [F-13 + F-06] Proteção RBAC e Validação de Lote em `ServidorDocumentoController` (12 de 13 Controllers)

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/load_pdf/controllers/ServidorDocumentoController.java`
- **Tipo do artefato:** `Controller`
- **Classe:** `ServidorDocumentoController`
- **Métodos afetados:** Nível de classe (5 endpoints de documentos PDF) `[REFATORADO]`, `deleteDocumentsInBatch(List<Integer>)` `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 7 a 30` e `Linhas 106 a 123`

```java
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
// [FASE-0][F-13][F-06][INÍCIO REFATORAÇÃO] — Imports de SecurityRoles, @PreAuthorize e Bean Validation de lista (@Validated, @NotEmpty, @NotNull, @Positive)
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
// [FASE-0][F-13][F-06][FIM REFATORAÇÃO]
import org.springframework.http.HttpStatus;
```

```java
@RestController
@RequestMapping("/api/v1/servidores")
@Tag(name = "Documentos", description = "API de Gestão de Arquivos PDF")
// [FASE-0][F-13][F-06][INÍCIO REFATORAÇÃO] — Documentos pessoais de RH (LGPD) restritos a ADMIN e RH; @Validated habilita validação declarativa de elementos em List<Integer>
@Validated
@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
// [FASE-0][F-13][F-06][FIM REFATORAÇÃO]
public class ServidorDocumentoController {
```

```java
    /**
     * 5. EXCLUSÃO EM LOTE: Apaga os registros e os arquivos do MinIO
     * DELETE /api/v1/servidores/documents/batch
     */
    @DeleteMapping("/documents/batch")
    @Operation(summary = "Remove lote com um ou mais arquivos PDF vinculados ao Servidor",
            description = "Remove lote com um ou mais arquivos PDF")
    // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — Validação real da lista e de cada ID (evita lista vazia, nulos ou IDs negativos/zero; ConstraintViolationException -> HTTP 400)
    public ResponseEntity<Void> deleteDocumentsInBatch(
            @Valid @RequestBody
            @NotEmpty(message = "Nenhum documento foi selecionado para exclusão.")
            List<@NotNull(message = "ID do documento não pode ser nulo.")
                 @Positive(message = "ID do documento deve ser um número positivo.") Integer> documentsIds
    ) {
    // [FASE-0][F-06][FIM REFATORAÇÃO]

        if (documentsIds == null || documentsIds.isEmpty()) {
            throw new BusinessException("Nenhum documento foi selecionado para exclusão.");
        }

        orquestradorService.deleteDocumentsInBatch(documentsIds);

        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
```

---

### Passo 15 — [F-13 + F-06] Proteção de `ServidorController` (13 de 13 Controllers)

> [!CAUTION]
> **Leitura Obrigatória Antes de Aplicar este Passo (`ServidoresStore` no `cad-pgm-front`):**
> Como comprovado na Seção 1.3, o `cad-pgm-front` atualmente invoca `GET /api/v1/servidores/searchFilter` e `GET /api/v1/servidores/searchExcluded` automaticamente dentro de `ServidoresStore.onInit()` (`src/app/features/servidor/store/servidor.store.ts:444-446`) quando **qualquer** usuário faz login (porque `MainLayoutComponent` injeta `ServidoresStore`).
>
> Escolha explicitamente uma das duas opções de rollout:
> - **Opção A (Recomendada — Segurança LGPD Integral):** Aplicar o código abaixo na íntegra (`@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)` na classe + `IS_AUTHENTICATED` apenas em `exibirFotoPerfil`) **em deploy coordenado** com um micro-PR de 3 linhas no `cad-pgm-front`:
>   ```ts
>   // Referência futura para cad-pgm-front/src/app/features/servidor/store/servidor.store.ts:443-447
>   if (authStore.canEdit()) {
>     store.loadServidores(store.queryParams);
>     store.loadExcludedServidores(store.excludedQueryParams);
>     store.loadTotalPendentes();
>   }
>   ```
> - **Opção B (Transição Backend-Only caso não possa publicar o `cad-pgm-front` hoje):** Aplicar o código abaixo adicionando temporariamente `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` **somente** em `findByFilters` (`/searchFilter`) e `searchExcluded` (`/searchExcluded`) — mantendo `POST`, `PUT`, `DELETE`, `PATCH /reactivate`, `POST /photo`, `GET /`, `GET /{id}`, `GET /select`, `GET /excluded`, `GET /excluded/{id}` e os 4 relatórios bloqueados em `HAS_ADMIN_OR_RH` — e remover a anotação temporária dessas 2 rotas assim que o micro-PR do Angular subir!

- **Caminho completo do arquivo:** `src/main/java/br/gov/rn/natal/cadpgmapi/controller/ServidorController.java`
- **Tipo do artefato:** `Controller` (estende `BaseController`)
- **Classe:** `ServidorController`
- **Métodos afetados:** Nível de classe (todos os 6 métodos herdados de `BaseController` + 10 métodos próprios de RH) `[REFATORADO]`, `reactivate` (`@Valid` confirmado), `exibirFotoPerfil` (`IS_AUTHENTICATED`) `[REFATORADO]`
- **Localização exata no arquivo original:** `Linhas 8 a 48` e `Linhas 220 a 260`

```java
import br.gov.rn.natal.cadpgmapi.load_pdf.services.DocumentoStorageService;
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Imports de SecurityRoles e @PreAuthorize
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
// [FASE-0][F-13][FIM REFATORAÇÃO]
import br.gov.rn.natal.cadpgmapi.service.ServidorService;
```

```java
@RestController
@RequestMapping("/api/v1/servidores")
@Tag(name = "Servidores", description = "API de Gestão de Servidores")
// [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Restringe gestão, dados pessoais (PII/LGPD) e relatórios de Servidores a ADMIN e RH
// (Atenção: se o micro-PR de 3 linhas no ServidoresStore do cad-pgm-front ainda não estiver em produção,
//  veja Opção B de transição descrita no Passo 15 para /searchFilter e /searchExcluded.)
@PreAuthorize(SecurityRoles.HAS_ADMIN_OR_RH)
// [FASE-0][F-13][FIM REFATORAÇÃO]
public class ServidorController extends BaseController<
        Servidor, ServidorRequestDTO, ServidorResponseDTO, Integer> {
```

```java
    // Muda o status de um Servidor de DESLIGADO para ATIVO (READMISSÃO)
    // Usamos PATCH, pois é uma alteração parcial/específica
    @PatchMapping("/{id}/reactivate")
    @Operation(summary = "Reativa o cadastro que está com status excluído",
            description = "Inverte o fluxo do 'Soft Delete'")
    // [FASE-0][F-06][INÍCIO REFATORAÇÃO] — @Valid obrigatório no payload de readmissão (já presente no working tree; confirmado aqui)
    public ResponseEntity<ServidorResponseDTO> reactivate(
            @PathVariable Integer id,
            @Valid @RequestBody ServidorRequestDTO dto) {
    // [FASE-0][F-06][FIM REFATORAÇÃO]
        return ResponseEntity.ok(service.reactivate(id, dto));
    }

    // Busca a foto do Servidor ATIVO OU DESLIGADO
    @GetMapping(value = "/{servidorId}/photo")
    // [FASE-0][F-13][INÍCIO REFATORAÇÃO] — Libera foto de avatar para qualquer usuário autenticado (HeaderComponent carrega a foto do usuário logado no login)
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    // [FASE-0][F-13][FIM REFATORAÇÃO]
    @Operation(summary = "Busca a foto de perfil do Servidor ativo ou desligado",
            description = "Exibe a foto do Servidor ativo ou desligado no formulário de cadastro")
    public ResponseEntity<InputStreamResource> exibirFotoPerfil(
            @PathVariable Integer servidorId
    ) throws IOException {
```

---

## 4. Checklist de Verificação, Smoke Tests (cURL / HTTP) e Plano de Rollback

### 4.1. Build, Compilação e Validação de Expressões SpEL

Execute após **cada commit atômico** (no diretório `cad-pgm-api`):

```powershell
# Windows (PowerShell)
.\mvnw.cmd clean compile test
```

```bash
# Linux / macOS / CI
./mvnw clean compile test
```

#### Checklist de Validação Estática Pós-Aplicação
- [ ] Zero ocorrências do segredo antigo no working tree (`git grep "P@uloP"` retorna vazio).
- [ ] Zero ocorrências de sintaxe Bash `${FRONTEND_URLS:-` nos `.yml`.
- [ ] `application.yml` não contém `format_sql: true` nem `show-details: always`.
- [ ] `SecurityConfig.java` contém `"/actuator/health/readiness"` (com `i`) e `"/actuator/**"` (com `/` inicial).
- [ ] Todos os **13 controllers** possuem `@PreAuthorize` explícito (verificável com `git grep "@PreAuthorize"`).
- [ ] Subida local com perfil `dev` (`SPRING_PROFILES_ACTIVE=dev`) sem exceção de SpEL ou `PatternParseException`.
- [ ] Teste de *fail-fast* do perfil `prod`: subir sem `FRONTEND_URLS` deve falhar imediatamente na inicialização.

---

### 4.2. Smoke Tests (cURL / HTTP) para Validar Todas as 8 Falhas

Defina primeiro os tokens de teste em variáveis de ambiente (ajuste a URL base para `http://localhost:8081` em dev):

```bash
BASE_URL="http://localhost:8081"

# 1. Obter token de usuário comum (ex.: perfil 'manutencao' ou 'guest', NÃO admin)
TOKEN_COMUM=$(curl -s -X POST "$BASE_URL/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"userName":"usuario_comum","password":"<SENHA_COMUM>"}' | jq -r '.token')

# 2. Obter token de perfil RH (sem 'admin')
TOKEN_RH=$(curl -s -X POST "$BASE_URL/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"userName":"usuario_rh","password":"<SENHA_RH>"}' | jq -r '.token')

# 3. Obter token de Administrador (ex.: outro admin que NÃO é 'pgmnet', e também 'pgmnet')
TOKEN_ADMIN=$(curl -s -X POST "$BASE_URL/api/v1/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"userName":"admin_secundario","password":"<SENHA_ADMIN>"}' | jq -r '.token')
```

| Caso de Teste | Item | Comando cURL | Resultado Esperado |
| :--- | :---: | :--- | :--- |
| **1. Exploit Reset de Senha do `pgmnet` por usuário comum** | **F-13** | `curl -i -X POST "$BASE_URL/api/v1/usuarios/1/reset-password" -H "Authorization: Bearer $TOKEN_COMUM"` | **`HTTP 403 Forbidden`** (bloqueado no controller e no service). |
| **2. Reset de Senha do `pgmnet` por outro `admin`** | **F-13** | `curl -i -X POST "$BASE_URL/api/v1/usuarios/1/reset-password" -H "Authorization: Bearer $TOKEN_ADMIN"` | **`HTTP 403 Forbidden`** (`onlyAdminMakeChange` protege o Super Admin). |
| **3. Auto-escalamento de privilégio (`PATCH /usuarios/{id}`)** | **F-13** | `curl -i -X PATCH "$BASE_URL/api/v1/usuarios/2" -H "Authorization: Bearer $TOKEN_COMUM" -H "Content-Type: application/json" -d '{"userName":"usuario_comum","activated":true,"permissions":["admin"],"forcePasswordChange":false}'` | **`HTTP 403 Forbidden`**. |
| **4. Leitura de Auditoria por usuário comum** | **F-13** | `curl -i "$BASE_URL/api/v1/auditoria/searchAuditFilter?page=0&size=10" -H "Authorization: Bearer $TOKEN_COMUM"` | **`HTTP 403 Forbidden`**. |
| **5. Escrita em Tabela Auxiliar por não-admin** | **F-13** | `curl -i -X POST "$BASE_URL/api/v1/cargos" -H "Authorization: Bearer $TOKEN_COMUM" -H "Content-Type: application/json" -d '{"nome":"Cargo Teste"}'` | **`HTTP 403 Forbidden`** (herdado de `BaseController` protegido pela classe). |
| **6. Combo `/select` com usuário comum (Anti-Breaking Front)** | **F-13** | `curl -i "$BASE_URL/api/v1/cargos/select" -H "Authorization: Bearer $TOKEN_COMUM"` e `curl -i "$BASE_URL/api/v1/procuradores/select-combo" -H "Authorization: Bearer $TOKEN_COMUM"` | **`HTTP 200 OK`** com lista JSON (combos do `DominioService` preservados!). |
| **7. Dashboard `/home` e Foto de Perfil com usuário comum** | **F-13** | `curl -i "$BASE_URL/api/v1/dashboards/servidores-resumo" -H "Authorization: Bearer $TOKEN_COMUM"` e `curl -i "$BASE_URL/api/v1/servidores/<ID>/photo" -H "Authorization: Bearer $TOKEN_COMUM"` | **`HTTP 200 OK`** (ou `404` se servidor sem foto — **nunca `403`**). |
| **8. Documentos PDF de Servidor (RH permitido, Comum bloqueado)** | **F-13** | `curl -i "$BASE_URL/api/v1/servidores/1/documents" -H "Authorization: Bearer $TOKEN_COMUM"` vs `-H "Authorization: Bearer $TOKEN_RH"` | Comum: **`HTTP 403 Forbidden`**; RH: **`HTTP 200 OK`**. |
| **9. *Origin Header Injection* no `/forgot-password`** | **F-14** | `curl -i -X POST "$BASE_URL/api/v1/auth/forgot-password" -H "Origin: https://evil.com" -H "Content-Type: application/json" -d '{"email":"email_valido@natal.rn.gov.br"}'` | **`HTTP 200 OK`** + log `WARN` no servidor + link no e-mail usando a **origem primária segura** (nunca `evil.com`!). |
| **10. Anti-Enumeração de E-mails no `/forgot-password`** | **F-14** | `curl -i -X POST "$BASE_URL/api/v1/auth/forgot-password" -H "Content-Type: application/json" -d '{"email":"nao.existe.teste@natal.rn.gov.br"}'` | **`HTTP 200 OK`** com mensagem genérica idêntica (nunca `404`!). |
| **11. Bug SpEL em `DescricaoCaracteristica`** | **F-02** | `curl -i "$BASE_URL/api/v1/inventario/caracteristicas?descricao=madeira&page=0&size=10" -H "Authorization: Bearer $TOKEN_ADMIN"` | **`HTTP 200 OK`** (antes lançava `HTTP 500 SpelEvaluationException`). |
| **12. Exposição do Actuator (Anônimo vs Admin)** | **F-05** | `curl -i "$BASE_URL/actuator/threaddump"` e `curl -i "$BASE_URL/actuator/metrics"` vs `curl -i "$BASE_URL/actuator/health/readiness"` e `curl -i "$BASE_URL/actuator/health"` | `/threaddump` e `/metrics`: **`401`/`403`** para anônimo e comum (`200` apenas para `admin`); `/health` e `/health/readiness`: **`200 OK`** com `{"status":"UP"}` sem `components`/`details` para anônimo. |
| **13. Validação de Senha (mín 8 / máx 72 BCrypt)** | **F-06** | `curl -i -X POST "$BASE_URL/api/v1/auth/reset-password" -H "Content-Type: application/json" -d '{"token":"abc","newPassword":"1234567"}'` (7 chars) e com 73 chars | **`HTTP 400 Bad Request`** com mensagem `"A senha deve ter entre 8 e 72 caracteres"`. |
| **14. Limite Global de Paginação (`max-page-size: 100`)** | **F-06** | `curl -s "$BASE_URL/api/v1/auditoria/searchAuditFilter?page=0&size=5000" -H "Authorization: Bearer $TOKEN_ADMIN" \| jq '.page.size'` | Retorna **`100`** (nunca `5000`!). |
| **15. Exclusão em lote vazia ou com ID inválido** | **F-06** | `curl -i -X DELETE "$BASE_URL/api/v1/servidores/documents/batch" -H "Authorization: Bearer $TOKEN_RH" -H "Content-Type: application/json" -d '[]'` e `-d '[-1]'` | **`HTTP 400 Bad Request`** (validação `@NotEmpty`/`@Positive`). |
| **16. Logs SQL desligados em Prod** | **F-03** | Subir container com `SPRING_PROFILES_ACTIVE=prod` e executar 1 GET | Zero linhas `Hibernate: select ...` no `docker logs`. |

---

### 4.3. Plano de Rollback Granular (Por Etapa / Em Caso de `403` Inesperado no Frontend)

Como o plano está fatiado em **7 commits atômicos independentes**, qualquer regressão pode ser revertida de forma cirúrgica sem desfazer as demais correções críticas:

1. **Rollback por Commit (Git):**
   ```bash
   # Exemplo: reverter apenas o commit de ServidorController (Commit 7) mantendo F-01..F-06, F-14 e F-13 (Usuários/Auditoria/Auxiliares)
   git revert <HASH_DO_COMMIT>
   ```

2. **Mitigação Rápida se um Perfil Legítimo no `cad-pgm-front` Receber `403 Forbidden`:**
   - **Sintoma:** Usuário com perfil operacional (ex.: `manutencao`, `almoxarifado`, `tramitador`, `admin-daglc`, `contab`, `gabinete`) recebe toast *"Você não tem permissão para realizar esta operação"* ao entrar no `/home` ou abrir uma tela legítima.
   - **Diagnóstico em 10 segundos (DevTools -> Aba Network):** Filtre por status `403` e identifique a URL exata bloqueada:
     - **Se for `GET /api/v1/servidores/searchFilter` ou `GET /api/v1/servidores/searchExcluded`:** significa que o backend foi implantado antes do micro-PR de 3 linhas no `ServidoresStore` do `cad-pgm-front`. Aplique temporariamente a **Opção B do Passo 15** (anotar apenas esses dois métodos `GET` com `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` até publicar o frontend).
     - **Se for `GET /api/v1/{auxiliar}/select` ou `/select-combo`:** verifique se o override explícito `findAllSelect()` com `@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)` foi mantido no controller correspondente (Passo 12).
     - **Se for `GET /api/v1/feriados/...` para um usuário não-RH que clicou em *Configurações > Feriados*:** comportamento **esperado** de segurança (apenas `admin` e `rh` devem gerenciar feriados); oculte o menu no frontend trocando `@if (!authStore.isContab())` por `@if (authStore.canEdit())` em `header.component.ts:117`.
     - **Se for `GET /api/v1/servidores/{id}` para perfil `gabinete`:** confirme com o PO/negócio se `gabinete` possui permissão formal de visualização de servidores; em caso positivo, crie em `SecurityRoles` a constante `HAS_ADMIN_RH_OR_GABINETE = "hasAnyAuthority('" + ADMIN + "', '" + RH + "', '" + GABINETE + "')"` e aplique **apenas** nos endpoints de leitura (`GET`), nunca em escrita (`POST`/`PUT`/`PATCH`/`DELETE`).

3. **Rollback de Emergência de `FRONTEND_URLS` em Produção (F-04):**
   - Se o container de produção falhar no startup com `Could not resolve placeholder 'FRONTEND_URLS'`, **não** recoloque `localhost` ou `192.168.1.9` no `application-prod.yml`; defina imediatamente a variável `FRONTEND_URLS=https://<dominio-oficial-pgm>` no `.env`/orquestrador e reinicie o serviço.
