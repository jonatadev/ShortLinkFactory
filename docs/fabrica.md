# Fábrica de software

Este repositório simula uma fábrica de software em que agentes de IA pegam issues, escrevem a
correção com teste e abrem PRs. Os testes são o critério de aceite: nada entra sem provar que
funciona.

```mermaid
sequenceDiagram
    autonumber
    actor H as Humano
    participant GH as GitHub
    participant WF as agente-dev.yml
    participant C as Claude Code
    participant CI as Verificações
    H->>GH: label agente:pronto na issue
    GH->>WF: dispara o workflow
    WF->>GH: label agente:em-andamento
    WF->>C: claude -p (prompt dev.md + issue)
    loop até o teste passar
        C->>C: teste que falha → correção → mvn verify
    end
    alt mudança pronta
        C-->>WF: arquivos alterados + .agente/pr.md
        WF->>WF: commit + guardas locais
        WF->>GH: push agente/issue-N e PR (label agente)
        GH->>CI: mvn verify, guardas, prova, Gitleaks, Lean
        CI-->>H: tudo verde: revisão e merge
    else sem solução segura
        C-->>WF: .agente/sem-mudanca.md
        WF->>GH: comentário + label precisa-humano
    end
```

## Fases

| Fase | Conteúdo | Status |
|------|----------|--------|
| 1 | Agente dev por label, prova vermelho→verde, guardas | ✅ |
| — | Medição: banco de bugs ([Evals](evals.md)) e [Especificação formal](formal.md) | ✅ |
| 2 | Proteção da `main` (✅), agente reage ao CI e agente revisor | 🟡 |
| 3 | Runner self-hosted: deploy em staging, smoke test e revert automático | ⏳ |
| 4 | Gerador de demanda (cron), métricas e auto-merge opcional | ⏳ |

Os próximos passos, em ordem, estão no [Roadmap](roadmap.md).

## Peças da Fase 1

### Agente dev: `.github/workflows/agente-dev.yml` → `scripts/agente-dev.sh`

Quando uma issue recebe a label `agente:pronto`:

1. Confere o limite de PRs de agente abertos (`MAX_WIP`) e se a issue já tem PR.
2. Troca a label para `agente:em-andamento` e comenta na issue.
3. Cria a branch `agente/issue-<n>` a partir da `main`.
4. Roda o Claude Code em modo headless (`claude -p`) com o prompt de
   [`.github/agentes/dev.md`](https://github.com/jonatadev/ShortLinkFactory/blob/main/.github/agentes/dev.md) mais o texto da issue.
   - Ferramentas liberadas: leitura e edição de arquivos, `mvn`, e `git status`, `diff` e `log`.
   - **Sem** acesso à rede, sem `git push`, sem o token do GitHub e sem as variáveis que geram
     tokens OIDC. O texto da issue é tratado como não confiável.
5. Se o agente decidir que não deve mudar nada, ele escreve `.agente/sem-mudanca.md`. A
   justificativa vira um comentário na issue, que recebe a label `precisa-humano`.
6. Caso contrário, o script commita, roda as **guardas** localmente e, se passarem, faz o push
   e abre o PR com label `agente`, a descrição escrita pelo agente (`.agente/pr.md`), turnos e custo.
7. Qualquer falha devolve a issue com `precisa-humano` e o link da execução.

Para rodar localmente, sem Actions (precisa de `gh` autenticado e do `claude` instalado):

```bash
ISSUE=1 scripts/agente-dev.sh
```

### Prova vermelho→verde: `scripts/prova-vermelho-verde.sh`

Implementa a regra de ouro: *toda correção precisa vir com um teste que falhava antes e passa depois*.

- Se o PR muda `src/main`, ele precisa adicionar ou alterar arquivos em `src/test`.
- **Vermelho:** os testes do PR rodam contra o código da base e **precisam falhar** (ou não
  compilar, no caso de API nova).
- **Verde:** os mesmos testes rodam com a mudança e precisam passar.
- PRs com a label `refatoracao` pulam a prova. Depois de adicionar a label, rode o job de novo.

### Guardas: `scripts/guardas.sh`

Barram atalhos para "fazer o build passar":

- `cobertura.minima` não pode cair e a regra `check` do JaCoCo não pode sumir;
- nenhum arquivo de teste apagado, nenhum `@Disabled*` novo, e o número de testes não diminui;
- PRs de agente (branch `agente/*`) não podem tocar em `.github/`, `scripts/`, `evals/`, `formal/`
  (nem nos vetores e no teste de conformidade) nem `CLAUDE.md`.

Os dois scripts rodam localmente:

```bash
scripts/guardas.sh origin/main
AGENTE=true scripts/guardas.sh origin/main
scripts/prova-vermelho-verde.sh origin/main
```

### Gitleaks

O job `Gitleaks` do CI procura segredos (chaves de API, tokens, senhas) no código **e em todo o
histórico do git**, em cada PR e em cada push na `main`. Um segredo apagado num commit posterior
continua exposto no histórico, por isso a varredura é completa. Se o Gitleaks encontrar algo, o
job falha e comenta no PR a linha suspeita. Nesse caso, **revogue o segredo** antes de corrigir o
código: num repositório público, ele já deve ser considerado vazado.

### Proteção da `main`

A `main` só recebe mudanças por PR, com os checks `mvn verify`, `Guardas`,
`Prova vermelho→verde`, `Gitleaks` e `Provas Lean` (a especificação formal em `formal/`) passando. Force push e exclusão da branch estão bloqueados.

## Labels

```mermaid
stateDiagram-v2
    state "agente:pronto" as pronto
    state "agente:em-andamento" as andamento
    state "agente:pr-aberto" as pr
    state "precisa-humano" as humano
    [*] --> pronto: humano libera a issue
    pronto --> andamento: workflow começa
    andamento --> pr: PR aberto
    andamento --> humano: recusa, desistência ou erro
    humano --> pronto: humano esclarece a issue
    pr --> [*]: merge
```

| Label | Significado |
|-------|-------------|
| `bug`, `feature`, `refatoracao` | tipo da issue ou do PR |
| `agente:pronto` | issue liberada para o agente (gatilho) |
| `agente:em-andamento` | agente trabalhando |
| `agente:pr-aberto` | agente abriu PR |
| `agente` | PR aberto por agente |
| `precisa-humano` | o agente desistiu ou recusou, e alguém precisa decidir |

## Configuração (uma vez)

Os segredos ficam no GitHub e quem configura é você. O agente nunca os vê.

1. **Credencial do Claude.** São três modos, escolhidos pela variável do repositório
   `AGENTE_CREDENCIAL`:

   | Modo | Quem paga | O que configurar |
   |------|-----------|------------------|
   | `wif` | crédito da API (Console) | regra de federação + variáveis, sem segredo guardado |
   | `chave` | crédito da API (Console) | secret `ANTHROPIC_API_KEY` |
   | `assinatura` | limites da sua assinatura Pro/Max, sem crédito | secret `CLAUDE_CODE_OAUTH_TOKEN` |

   ```bash
   gh variable set AGENTE_CREDENCIAL --body assinatura   # ou wif / chave
   ```
   Sem a variável, vale o primeiro modo configurado na ordem `wif`, `chave`, `assinatura`. O agente
   recebe **só** a credencial do modo escolhido: as outras teriam precedência no Claude Code (a
   `ANTHROPIC_API_KEY` vence o WIF e o token da assinatura).

   **Assinatura (sem crédito na API).** Gere um token de longa duração ligado à sua assinatura:
   ```bash
   claude setup-token                          # abre o navegador e mostra o token
   gh secret set CLAUDE_CODE_OAUTH_TOKEN       # cole o token quando pedir
   ```
   O agente consome os mesmos limites de uso que você usa no Claude Code. Se o token vazar,
   revogue-o em claude.ai e gere outro.


   **WIF (`wif`): API paga, sem nenhuma chave guardada.**
   A cada execução, o GitHub emite um token OIDC assinado ("sou o `agente-dev.yml` da `main`
   deste repositório") e a Anthropic o troca por um token de acesso que vale no máximo ~10 minutos.
   No Claude Console, em *Workload identity → Connect workload → GitHub Actions*:

   | Peça | Configuração |
   |------|--------------|
   | Emissor | `github-actions`, `https://token.actions.githubusercontent.com`, OIDC discovery |
   | Subject pattern | `repo:jonatadev@9356143/ShortLinkFactory@1489215029:ref:refs/heads/main` (formato imutável do GitHub: `dono@id/repo@id`; confira com `gh api repos/jonatadev/ShortLinkFactory/actions/oidc/customization/sub`) |
   | Claims | `repository_owner_id` = `9356143`; `job_workflow_ref` = `jonatadev/ShortLinkFactory/.github/workflows/agente-dev.yml@refs/heads/main`. **Não** adicione `event_name` como claim (o assistente sugere `push`, que o agente nunca usa): o CEL abaixo já cobre o evento |
   | CEL | `claims.event_name in ["issues", "workflow_dispatch"]` |
   | Escopo / duração | `workspace:inference` / 10 minutos |
   | Alvo | service account `agente-dev`, membro do workspace escolhido |

   Depois, guarde os IDs como **variáveis** do repositório (não são segredos):
   ```bash
   gh variable set ANTHROPIC_FEDERATION_RULE_ID --body fdrl_...
   gh variable set ANTHROPIC_ORGANIZATION_ID --body <uuid-da-organizacao>
   gh variable set ANTHROPIC_WORKSPACE_ID --body wrkspc_...   # obrigatória só se a regra cobrir vários workspaces
   ```
   O passo *Credencial do Claude via WIF* (`scripts/wif-anthropic.sh`) testa a troca, ativa um perfil
   de federação que o Claude Code lê e renova o token do GitHub a cada 2 minutos em segundo plano.
   Se falhar, o motivo aparece em *Workload identity → History* no Console.
   O WIF só funciona em execuções do workflow que está na `main`: a regra exige isso.

   **Chave (`chave`): API paga, chave guardada como secret.**
   ```bash
   gh secret set ANTHROPIC_API_KEY            # chave da API (Claude Console)
   ```

   Nos modos `wif` e `chave`, a organização do Console precisa ter crédito. Sem ele, a API responde
   `HTTP 400: Credit balance is too low` e o agente devolve a issue com esse motivo.
2. **`FABRICA_TOKEN`:** PAT *fine-grained* restrito a este repositório, com permissão de
   *Contents*, *Issues* e *Pull requests* em *Read and write*. Ele é necessário porque PRs
   abertos com o `GITHUB_TOKEN` padrão **não disparam** outros workflows, e o CI não rodaria.
   ```bash
   gh secret set FABRICA_TOKEN
   ```
3. **Ajustes opcionais (variáveis do repositório):**
   ```bash
   gh variable set AGENTE_MODELO --body claude-sonnet-5-5
   gh variable set AGENTE_MAX_TURNS --body 40
   gh variable set AGENTE_MAX_WIP --body 2
   ```

## Como usar

1. Abra uma issue pelos templates *Bug* ou *Funcionalidade*.
2. Quando ela estiver clara, adicione a label `agente:pronto`.
3. Acompanhe a execução em *Actions → Agente dev* e o PR que for aberto.
4. Revise e faça o merge (por enquanto, sempre humano).
