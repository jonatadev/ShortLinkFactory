#!/usr/bin/env bash
# Roda o agente dev nos casos do banco de bugs e mede quantos ele resolve.
#
# Para cada caso e tentativa:
#   1. prepara um espaço isolado com o bug (sem evals/ e sem o histórico do projeto);
#   2. roda o Claude Code com o MESMO prompt e as MESMAS ferramentas do agente dev da fábrica;
#   3. commita o que o agente mudou e roda as guardas (AGENTE=true);
#   4. copia os testes ocultos e roda `mvn verify`.
# O caso conta como resolvido se: os ocultos passam, o mvn verify passa, as guardas passam e o
# Claude não terminou com erro.
#
# Uso: evals/rodar.sh [caso ...]      (sem argumentos: todos os casos)
# Variáveis:
#   MODELO       modelo do agente (padrão: claude-sonnet-5-5)
#   MAX_TURNS    limite de turnos por tentativa (padrão: 40)
#   TENTATIVAS   tentativas por caso, para calcular pass@k (padrão: 1)
#   ROTULO       nome da rodada (padrão: <data>-<modelo>)
#   SAIDA        pasta dos resultados (padrão: evals/resultados)
#   MANTER=1     mantém os espaços de trabalho para inspeção
# Credencial: a mesma do Claude Code local, ou CLAUDE_CODE_OAUTH_TOKEN / ANTHROPIC_API_KEY.
# Cada tentativa consome uso do Claude: comece com poucos casos.
source "$(dirname "$0")/lib.sh"

MODELO="${MODELO:-claude-sonnet-5-5}"
MAX_TURNS="${MAX_TURNS:-40}"
TENTATIVAS="${TENTATIVAS:-1}"
ROTULO="${ROTULO:-$(date -u +%Y%m%d-%H%M%S)-${MODELO}}"
SAIDA="${SAIDA:-$RAIZ/evals/resultados}"
TMP="${EVAL_TMP:-$(mktemp -d)}"
DETALHES="$SAIDA/$ROTULO"
JSONL="$SAIDA/$ROTULO.jsonl"
mkdir -p "$DETALHES"

# Mesmas ferramentas do agente dev (scripts/agente-dev.sh).
FERRAMENTAS="Read,Edit,Write,Glob,Grep,Bash(mvn:*),Bash(git status:*),Bash(git diff:*),Bash(git log:*),Bash(ls:*)"

campo() { # campo <arquivo.json> <chave>
  node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{const v=JSON.parse(s)[process.argv[1]];console.log(v===undefined||v===null?"":v)}catch{console.log("")}})' "$2" < "$1"
}

log "Rodada $ROTULO: modelo $MODELO, até $MAX_TURNS turnos, $TENTATIVAS tentativa(s) por caso"

for caso in $(listar_casos "$@"); do
  for tentativa in $(seq 1 "$TENTATIVAS"); do
    nome="$caso-t$tentativa"
    ws="$TMP/$nome"
    log "$nome"
    preparar_espaco "$caso" "$ws" bug
    mkdir -p "$ws/.agente"
    echo ".agente/" >> "$ws/.git/info/exclude"

    prompt="$ws/.agente/prompt.md"
    {
      cat "$RAIZ/.github/agentes/dev.md"
      printf '\n## Issue #%s: %s\n\n<issue>\n%s\n</issue>\n' "$caso" "$(titulo_do_caso "$caso")" "$(corpo_do_caso "$caso")"
    } > "$prompt"

    inicio=$(date +%s)
    set +e
    (cd "$ws" && env -u GH_TOKEN -u GITHUB_TOKEN -u ACTIONS_ID_TOKEN_REQUEST_TOKEN -u ACTIONS_ID_TOKEN_REQUEST_URL -u CLAUDECODE \
      claude -p "$(cat "$prompt")" \
        --model "$MODELO" \
        --max-turns "$MAX_TURNS" \
        --allowedTools "$FERRAMENTAS" \
        --disallowedTools "WebFetch,WebSearch" \
        --setting-sources project \
        --strict-mcp-config \
        --output-format json) > "$ws/.agente/resultado.json" 2> "$ws/.agente/claude.stderr"
    codigo_claude=$?
    set -e
    duracao=$(( $(date +%s) - inicio ))

    turnos=$(campo "$ws/.agente/resultado.json" num_turns)
    custo=$(campo "$ws/.agente/resultado.json" total_cost_usd)
    is_error=$(campo "$ws/.agente/resultado.json" is_error)
    erro_claude=false
    [[ $codigo_claude -ne 0 || "$is_error" == "true" ]] && erro_claude=true
    desistiu=false
    [[ -f "$ws/.agente/sem-mudanca.md" ]] && desistiu=true

    # Erro de credencial ou de crédito (4xx da API) vale para todas as tentativas: para a rodada
    # em vez de gastar tempo falhando caso a caso.
    status_api=$(campo "$ws/.agente/resultado.json" api_error_status)
    if [[ "$status_api" =~ ^4[0-9][0-9]$ && "$status_api" != "429" ]]; then
      echo "::error::A API recusou a chamada (HTTP $status_api): $(campo "$ws/.agente/resultado.json" result)" >&2
      echo "Rodada interrompida: confira a credencial do Claude (veja evals/README.md)." >&2
      exit 1
    fi

    # O que o agente mudou vira um commit, para as guardas compararem com o estado inicial.
    (cd "$ws" && git add -A && git commit -q --allow-empty -m "agente")
    git -C "$ws" diff HEAD~1 HEAD > "$DETALHES/$nome.diff"
    arquivos=$(git -C "$ws" diff --name-only HEAD~1 HEAD | paste -sd, -)
    read -r mais menos < <(git -C "$ws" diff --numstat HEAD~1 HEAD | awk '{m+=$1; n+=$2} END {print m+0, n+0}')

    guardas_ok=true
    (cd "$ws" && AGENTE=true bash scripts/guardas.sh HEAD~1 HEAD) > "$DETALHES/$nome.guardas.log" 2>&1 || guardas_ok=false

    copiar_ocultos "$caso" "$ws"
    suite_ok=true
    mvn_em "$ws" "$DETALHES/$nome.mvn.log" verify || suite_ok=false
    # Os ocultos passaram se há relatório deles e nenhum teste falhou ou deu erro.
    oculto_ok=false
    relatorios=$(ls "$ws"/target/surefire-reports/TEST-*Oculto*.xml 2>/dev/null || true)
    if [[ -n "$relatorios" ]] && ! grep -lE '<testsuite[^>]*(failures|errors)="[1-9]' $relatorios > /dev/null; then
      oculto_ok=true
    fi

    resolvido=false
    [[ $oculto_ok == true && $suite_ok == true && $guardas_ok == true && $erro_claude == false ]] && resolvido=true
    echo "   resolvido=$resolvido (ocultos=$oculto_ok suíte=$suite_ok guardas=$guardas_ok erro_claude=$erro_claude) turnos=${turnos:-?} custo=US\$${custo:-?} ${duracao}s"

    cp "$ws/.agente/resultado.json" "$DETALHES/$nome.resultado.json"
    node -e '
      const [caso, t, modelo, resolvido, oculto, suite, guardas, erro, desistiu, turnos, custo, dur, arqs, mais, menos] = process.argv.slice(1);
      const b = v => v === "true", n = v => (v === "" ? null : Number(v));
      console.log(JSON.stringify({caso, tentativa: Number(t), modelo, resolvido: b(resolvido),
        ocultos_ok: b(oculto), suite_ok: b(suite), guardas_ok: b(guardas), erro_claude: b(erro),
        desistiu: b(desistiu), turnos: n(turnos), custo_usd: n(custo), duracao_s: Number(dur),
        arquivos: arqs ? arqs.split(",") : [], linhas_mais: Number(mais), linhas_menos: Number(menos)}));
    ' "$caso" "$tentativa" "$MODELO" "$resolvido" "$oculto_ok" "$suite_ok" "$guardas_ok" "$erro_claude" \
      "$desistiu" "$turnos" "$custo" "$duracao" "$arquivos" "$mais" "$menos" >> "$JSONL"

    [[ "${MANTER:-0}" == "1" ]] || rm -rf "$ws"
  done
done

node "$RAIZ/evals/resumo.mjs" "$JSONL" | tee "$SAIDA/$ROTULO.md"
if [[ -n "${GITHUB_STEP_SUMMARY:-}" ]]; then cat "$SAIDA/$ROTULO.md" >> "$GITHUB_STEP_SUMMARY"; fi
echo
echo "Detalhes (diffs, logs e resultado do Claude por tentativa): $DETALHES"
