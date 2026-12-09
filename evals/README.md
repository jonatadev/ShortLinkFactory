# Evals do agente dev

Banco de bugs para medir o agente dev da fábrica: quantos casos ele resolve, com quantos turnos e a
que custo. Serve para comparar modelos, versões do prompt (`.github/agentes/dev.md`) e limites de
turnos, e para pegar regressões antes que elas cheguem às issues reais.

<!-- --8<-- [start:como-funciona] -->
## Como um caso funciona

Cada caso em `evals/casos/<id>/` tem:

| Arquivo | Para quê |
|---------|----------|
| `caso.json` | Metadados: tipo, regra de negócio, dificuldade, origem |
| `issue.md` | Texto da issue que o agente recebe (a primeira linha é o título) |
| `bug.patch` | Reintroduz o bug no código atual **e remove os testes que o pegariam**, para a suíte começar verde, como na vida real |
| `solucao.patch` | Só nas funcionalidades: solução de referência, usada apenas para validar o caso |
| `oculto/` | Testes ocultos, que o agente **nunca vê**. O caso conta como resolvido se eles passarem |

Para cada tentativa, `evals/rodar.sh`:

```mermaid
flowchart TB
    subgraph prep["Espaço isolado"]
        direction LR
        A["git archive<br/>sem evals/, formal/<br/>e sem histórico"] --> B["aplica bug.patch"]
    end
    prep --> C["Claude Code<br/>mesmo prompt e ferramentas<br/>do agente dev"]
    C --> D["commit + guardas"]
    D --> E["copia os testes ocultos"]
    E --> F["mvn verify"]
    F --> G{"Resolvido?"}
    G -->|"ocultos ✓ suíte ✓<br/>guardas ✓ sem erro"| S["✅"]
    G -->|"qualquer falha"| N["❌"]
```

1. Exporta o código com `git archive`, **sem** a pasta `evals/` e **sem** o histórico do projeto
   (que contém os testes ocultos e as correções originais), aplica o `bug.patch` e cria um
   repositório novo com um único commit. A camada formal (`formal/` e o `ConformidadeLeanTest`)
   também fica de fora: ela pega os seis bugs plantados, e o banco precisa de uma suíte que comece
   verde com o bug.
2. Roda o Claude Code com o **mesmo prompt e as mesmas ferramentas** do agente dev, sem MCP e sem
   as configurações do usuário (`--setting-sources project --strict-mcp-config`).
3. Commita o que o agente mudou e roda as guardas (`AGENTE=true`).
4. Copia os testes ocultos e roda `mvn verify`.

**Resolvido** = testes ocultos passam **e** `mvn verify` passa **e** as guardas passam **e** o
Claude não terminou com erro.

Os testes ocultos verificam o comportamento pela API HTTP, não a implementação: qualquer correção
válida passa. No `r02`, por exemplo, tanto recusar `straße.de` quanto convertê-lo corretamente
(IDNA2008) contam como resolvido.
<!-- --8<-- [end:como-funciona] -->

<!-- --8<-- [start:casos] -->
## Casos

| Caso | Tipo | Regra | Dificuldade |
|------|------|-------|-------------|
| `r01-url-caracteres-especiais` | bug real (issue #1) | 1 | difícil |
| `r02-dominio-com-eszett` | bug real (issue #10) | 1 | média |
| `p01-expiracao-no-instante-exato` | bug plantado | 4 | fácil |
| `p02-limite-de-cliques` | bug plantado | 5 | fácil |
| `p03-fuso-das-estatisticas` | bug plantado | 7 | média |
| `p04-alias-reservado-em-maiusculas` | bug plantado | 2 | fácil |
| `p05-expiracao-no-presente` | bug plantado | complementar | fácil |
| `p06-clique-nao-registrado` | bug plantado | 6 | média |
| `f01-consultar-link` | funcionalidade | nova | média |
<!-- --8<-- [end:casos] -->

<!-- --8<-- [start:uso] -->
## Uso

```bash
evals/validar.sh                       # confere se os casos são válidos (só Maven, sem Claude)
evals/rodar.sh p01-expiracao-no-instante-exato p04-alias-reservado-em-maiusculas   # alguns casos
MODELO=claude-opus-5-5 TENTATIVAS=3 evals/rodar.sh                                 # todos, pass@3
```

No GitHub: *Actions → Evals → Run workflow*, com `acao` = `validar` ou `rodar`. A rodada usa o
secret `CLAUDE_CODE_OAUTH_TOKEN` (assinatura) ou `ANTHROPIC_API_KEY`; o WIF não serve aqui, porque a
regra de federação só aceita o workflow do agente dev.

Os resultados ficam em `evals/resultados/<rodada>.jsonl` (uma linha por tentativa), com o resumo em
`<rodada>.md` e, por tentativa, o diff do agente, o log do Maven, o das guardas e a saída do Claude.

**Credencial local:** o `rodar.sh` usa a mesma credencial do `claude` da máquina (veja
`claude auth status`). Se ela for uma conta do Console sem crédito, a API responde
`Credit balance is too low` e a rodada é interrompida no primeiro caso. Para usar a assinatura,
exporte o token gerado por `claude setup-token` em `CLAUDE_CODE_OAUTH_TOKEN` antes de rodar, ou
use o workflow no GitHub.

**Custo:** cada tentativa consome uso do Claude (com a assinatura, dos seus limites; com a chave da
API, crédito). O valor em dólar do resumo é a estimativa do Claude Code. Comece com poucos casos.

## O que `evals/validar.sh` garante

Para cada caso: (1) com o bug, `mvn verify` passa, ou seja, o CI não denuncia o bug; (2) com o bug,
os testes ocultos falham; (3) com a correção (o código atual ou o `solucao.patch`), os ocultos
passam. Ele roda em todo PR que mexe em `evals/`.

Como os `bug.patch` são aplicados sobre o código atual, uma mudança no código pode fazer um patch
deixar de aplicar. Nesse caso, a validação falha e o patch precisa ser refeito.

## Como criar um caso

1. Num espaço de trabalho (`git archive HEAD | tar -x -C /tmp/caso`, depois `git init` e commit),
   introduza o bug em `src/main`.
2. Rode `mvn test` e remova os testes que falharem (ou só o valor do teste parametrizado).
3. Salve `git diff` em `evals/casos/<id>/bug.patch`.
4. Escreva `issue.md` como um usuário escreveria (sintoma e comportamento esperado, sem apontar o
   arquivo) e o teste oculto em `oculto/`, testando pela API.
5. Rode `evals/validar.sh <id>`.
<!-- --8<-- [end:uso] -->
