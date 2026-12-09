# Fábrica de software

Este repositório simula uma fábrica de software em que agentes de IA pegam issues, escrevem a
correção com teste e abrem PRs. Os testes são o critério de aceite: nada entra sem provar que
funciona.

```
Issue ──label agente:pronto──► Agente dev ──► PR ──► CI: mvn verify
                                                        Guardas
                                                        Prova vermelho→verde
                                                   ──► revisão e merge (humano, por enquanto)
```

## Fases

| Fase | Conteúdo | Status |
|------|----------|--------|
| 1 | Agente dev por label, prova vermelho→verde, guardas | ✅ |
| 2 | Agente revisor e branch protection | ⏳ |
| 3 | Runner self-hosted: deploy em staging, smoke test e revert automático | ⏳ |
| 4 | Gerador de demanda (cron), métricas e auto-merge opcional | ⏳ |

## Peças da Fase 1

### Agente dev: `.github/workflows/agente-dev.yml` → `scripts/agente-dev.sh`

Quando uma issue recebe a label `agente:pronto`:

1. Confere o limite de PRs de agente abertos (`MAX_WIP`) e se a issue já tem PR.
2. Troca a label para `agente:em-andamento` e comenta na issue.
3. Cria a branch `agente/issue-<n>` a partir da `main`.
4. Roda o Claude Code em modo headless (`claude -p`) com o prompt de
   [`.github/agentes/dev.md`](../.github/agentes/dev.md) mais o texto da issue.
   - Ferramentas liberadas: leitura e edição de arquivos, `mvn`, e `git status`, `diff` e `log`.
   - **Sem** acesso à rede, sem `git push` e sem o token do GitHub. O texto da issue é tratado
     como não confiável.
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
- PRs de agente (branch `agente/*`) não podem tocar em `.github/`, `scripts/` nem `CLAUDE.md`.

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
`Prova vermelho→verde` e `Gitleaks` passando. Force push e exclusão da branch estão bloqueados.

## Labels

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

1. **Credencial do Claude.** Use uma das duas:
   ```bash
   gh secret set ANTHROPIC_API_KEY            # chave da API (console.anthropic.com)
   gh secret set CLAUDE_CODE_OAUTH_TOKEN      # ou token da assinatura: gere com `claude setup-token`
   ```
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
