# CLAUDE.md

Guia para agentes (e humanos) que trabalham neste repositório. Leia antes de mudar código.

## Regra de ouro

**Toda correção precisa vir com um teste que falhava antes e passa depois.**

Fluxo esperado para um bug:
1. Escreva o teste que reproduz o problema e confirme que ele **falha**.
2. Corrija o código.
3. Confirme que o teste **passa** e que `mvn verify` continua verde.
4. No PR, cite o nome do teste que comprova a correção.

Funcionalidades novas também chegam com testes. Não apague nem enfraqueça um teste
existente para fazer o build passar. Se uma regra de negócio mudou de verdade, atualize o
teste **e** a tabela de regras no README no mesmo PR. Se a regra tem especificação formal
(regras 2, 4, 5, 6 e 7), atualize também o modelo, os teoremas e os vetores em `formal/`
(veja `formal/README.md`); essa parte é de humanos.

## Comandos

```bash
mvn verify                                   # build completo: testes + cobertura (é o que o CI roda)
mvn test -Dtest=ShortLinkServiceTest         # uma classe
mvn test -Dtest='ShortLinkServiceTest$Redirecionamento'   # um grupo @Nested
docker compose up -d --build                 # staging local (app + PostgreSQL) em :8080
scripts/smoke-test.sh                        # verificação pós-deploy do staging
docker compose down -v                       # derruba o staging
scripts/guardas.sh origin/main               # guardas da fábrica contra a main
scripts/prova-vermelho-verde.sh origin/main  # prova vermelho→verde contra a main
evals/validar.sh                             # confere os casos do banco de bugs (sem Claude)
cd formal && lake build --wfail              # prova os teoremas das regras (Lean 4, via elan)
cd formal && lake exe vetores > ../src/test/resources/conformidade/vetores.json  # regenera os vetores
```

Relatórios: `target/surefire-reports/` (testes) e `target/site/jacoco/index.html` (cobertura).

## Arquitetura e convenções

- Camadas simples: `web` (controllers) → `service` (regras) → `repository` (Spring Data JPA).
  Sem hexagonal, sem MapStruct, sem módulos extras.
- **Regras de negócio ficam no `ShortLinkService`** (e em métodos de domínio do `ShortLink`),
  nunca nos controllers. Os controllers só convertem HTTP ↔ DTO.
- DTOs são `record`s no pacote `dto`.
- **Tempo**: nunca use `Instant.now()`, `LocalDate.now()` etc. sem argumento. Use sempre o
  `Clock` injetado (`Instant.now(clock)`). Nos testes unitários use `Clock.fixed`; nos de
  integração, o bean `RelogioDeTeste` (`definir` / `avancar`).
- Fuso das estatísticas: `ShortLinkService.FUSO_ESTATISTICAS` (`America/Sao_Paulo`).
  Datas são armazenadas como `Instant` (UTC).
- **Erros**: lance uma exceção do pacote `service` e mapeie no `GlobalExceptionHandler`, que
  responde com `ProblemDetail` (`application/problem+json`):
  - `RequisicaoInvalidaException` e subclasses → 400
  - `LinkNaoEncontradoException` → 404
  - `AliasDuplicadoException` → 409
  - `LinkIndisponivelException` e subclasses (expirado ou limite atingido) → 410
- Nomes de domínio em português (`codigo`, `urlOriginal`, `expiraEm`...). Mantenha o padrão.
- Esquema do banco gerado pelo Hibernate (`ddl-auto`). Não há migrations por enquanto.

## Testes

- Unitários do service: `src/test/java/.../service/ShortLinkServiceTest.java`, organizados
  em classes `@Nested`, uma por regra (Regra 1 a 7). Coloque novos casos no grupo da regra
  correspondente e cubra as bordas (instante exato, último valor permitido, primeiro valor
  inválido).
- Integração: `src/test/java/.../web/LinkApiIntegrationTest.java` (MockMvc + H2). Use-os
  para status HTTP, formato do JSON e ProblemDetail.
- Os testes usam `src/test/resources/application.yml` (H2), que substitui o de `main`.
- Cobertura mínima de 80% (linhas e branches) em `service` e `domain`, verificada pelo JaCoCo
  no `mvn verify`. Não reduza `cobertura.minima` no `pom.xml`.

## Verificações automáticas dos PRs

Além do `mvn verify`, todo PR passa por (detalhes em `docs/fabrica.md`):

- **Prova vermelho→verde** (`scripts/prova-vermelho-verde.sh`): se `src/main` mudou, os testes
  alterados no PR precisam **falhar** contra o código da base e **passar** com a mudança. PRs
  só de refatoração usam a label `refatoracao`.
- **Guardas** (`scripts/guardas.sh`): `cobertura.minima` não cai, nenhum teste é apagado ou
  recebe `@Disabled`, e o número de testes não diminui.
- **Gitleaks**: nenhum segredo (chave, token, senha) no código nem no histórico. Nunca commite
  credenciais, nem em testes ou exemplos: use placeholders como `fdrl_...` ou `sk-ant-...`.
- **Arquivos reservados a humanos**: PRs de agente (branch `agente/*`) não podem alterar
  `.github/`, `scripts/`, `evals/`, `formal/` (com os vetores e o `ConformidadeLeanTest`) nem `CLAUDE.md`.

## Antes de abrir um PR

- [ ] `mvn verify` verde localmente
- [ ] teste novo que falhava antes da mudança (se for correção); confira com
      `scripts/prova-vermelho-verde.sh origin/main`
- [ ] `scripts/guardas.sh origin/main` sem violações
- [ ] README atualizado se uma regra ou endpoint mudou
- [ ] mudanças de infraestrutura validadas com `scripts/smoke-test.sh`
