#!/usr/bin/env bash
# Agente desenvolvedor da fábrica: pega uma issue, roda o Claude Code em modo headless
# para implementar a correção com teste, e abre o PR.
#
# Roda no GitHub Actions (.github/workflows/agente-dev.yml) ou localmente:
#   ISSUE=12 scripts/agente-dev.sh
#
# Requisitos: git, gh (autenticado), node, claude (Claude Code CLI), mvn.
#
# Variáveis:
#   ISSUE            número da issue (obrigatória)
#   GH_TOKEN         token usado pelo gh e pelo push (no Actions: secret FABRICA_TOKEN)
#   AGENTE_MODELO    modelo do Claude (padrão: claude-sonnet-5-5)
#   MAX_TURNS        limite de turnos do agente (padrão: 40)
#   MAX_WIP          máximo de PRs de agente abertos ao mesmo tempo (padrão: 2)
#   RUN_URL          link da execução, citado nos comentários
#   AUTENTICACAO     credencial do Claude: wif (perfil de scripts/wif-anthropic.sh), chave
#                    (ANTHROPIC_API_KEY) ou assinatura (CLAUDE_CODE_OAUTH_TOKEN)

set -euo pipefail
cd "$(dirname "$0")/.."

ISSUE="${ISSUE:?defina ISSUE com o número da issue}"
AGENTE_MODELO="${AGENTE_MODELO:-claude-sonnet-5-5}"
MAX_TURNS="${MAX_TURNS:-40}"
MAX_WIP="${MAX_WIP:-2}"
RUN_URL="${RUN_URL:-execução local}"
REPO="${GITHUB_REPOSITORY:-$(gh repo view --json nameWithOwner -q .nameWithOwner)}"
BRANCH="agente/issue-${ISSUE}"
DIR_AGENTE=".agente"

log() { printf '\n==> %s\n' "$*"; }

# No Actions o checkout não guarda credenciais (para o agente não alcançá-las),
# então fetch e push usam o token explicitamente.
remoto() {
  if [[ -n "${GH_TOKEN:-}" ]]; then echo "https://x-access-token:${GH_TOKEN}@github.com/${REPO}.git"; else echo origin; fi
}

comentar() { gh issue comment "$ISSUE" --repo "$REPO" --body "$1" >/dev/null; }

rotular() { # rotular <adicionar> [remover...]
  local args=(--add-label "$1"); shift
  for r in "$@"; do args+=(--remove-label "$r"); done
  gh issue edit "$ISSUE" --repo "$REPO" "${args[@]}" >/dev/null
}

devolver_para_humano() {
  rotular "precisa-humano" "agente:em-andamento" "agente:pronto" || true
  comentar "🤖 **Agente dev** não concluiu: $1

Execução: ${RUN_URL}" || true
}

finalizado=false
on_exit() {
  local codigo=$?
  if [[ $codigo -ne 0 && $finalizado == false ]]; then
    devolver_para_humano "erro inesperado (código ${codigo}). Veja os logs."
  fi
}
trap on_exit EXIT

# ---------------------------------------------------------------- 1. Issue
log "Lendo a issue #${ISSUE}"
estado=$(gh issue view "$ISSUE" --repo "$REPO" --json state -q .state)
if [[ "$estado" != "OPEN" ]]; then
  echo "Issue #${ISSUE} está ${estado}; nada a fazer."
  finalizado=true; exit 0
fi
titulo=$(gh issue view "$ISSUE" --repo "$REPO" --json title -q .title)
corpo=$(gh issue view "$ISSUE" --repo "$REPO" --json body -q .body)
labels=$(gh issue view "$ISSUE" --repo "$REPO" --json labels -q '[.labels[].name] | join(",")')
echo "Título: ${titulo}"
echo "Labels: ${labels}"

case ",${labels}," in
  *,bug,*)         tipo="fix";   label_pr="bug" ;;
  *,feature,*)     tipo="feat";  label_pr="feature" ;;
  *,refatoracao,*) tipo="refactor"; label_pr="refatoracao" ;;
  *)               tipo="fix";   label_pr="" ;;
esac

# ---------------------------------------------------------------- 2. Limites
abertos=$(gh pr list --repo "$REPO" --label agente --state open --json number -q length)
if (( abertos >= MAX_WIP )); then
  comentar "🤖 **Agente dev**: fila cheia (${abertos} PRs de agente abertos, limite ${MAX_WIP}). A issue continua com \`agente:pronto\`; rode o workflow *Agente dev* de novo quando houver vaga."
  finalizado=true; exit 0
fi
pr_existente=$(gh pr list --repo "$REPO" --head "$BRANCH" --state open --json url -q '.[0].url // empty')
if [[ -n "$pr_existente" ]]; then
  comentar "🤖 **Agente dev**: já existe um PR aberto para esta issue: ${pr_existente}"
  finalizado=true; exit 0
fi

rotular "agente:em-andamento" "agente:pronto"
comentar "🤖 **Agente dev** começou a trabalhar nesta issue (modelo \`${AGENTE_MODELO}\`, até ${MAX_TURNS} turnos).

Execução: ${RUN_URL}"

# ---------------------------------------------------------------- 3. Branch
log "Preparando a branch ${BRANCH}"
git fetch -q "$(remoto)" +refs/heads/main:refs/remotes/origin/main
git checkout -q -B "$BRANCH" origin/main
rm -rf "$DIR_AGENTE"; mkdir -p "$DIR_AGENTE"

prompt="$DIR_AGENTE/prompt.md"
{
  cat .github/agentes/dev.md
  printf '\n## Issue #%s: %s\n\n<issue>\n%s\n</issue>\n' "$ISSUE" "$titulo" "$corpo"
} > "$prompt"

# ---------------------------------------------------------------- 4. Claude Code
log "Rodando o agente"
ferramentas="Read,Edit,Write,Glob,Grep,Bash(mvn:*),Bash(git status:*),Bash(git diff:*),Bash(git log:*),Bash(ls:*)"
resultado="$DIR_AGENTE/resultado.json"
# O agente não recebe credenciais de que não precisa (a issue é texto não confiável):
# - nem o token do GitHub, nem as variáveis que permitem gerar tokens OIDC novos;
# - só a credencial da Anthropic do modo escolhido: as outras tirariam a precedência dela
#   (ANTHROPIC_API_KEY vence o perfil WIF e o CLAUDE_CODE_OAUTH_TOKEN), e variável vazia também
#   ocupa o lugar na ordem de credenciais.
remover_env=(-u GH_TOKEN -u GITHUB_TOKEN -u ACTIONS_ID_TOKEN_REQUEST_TOKEN -u ACTIONS_ID_TOKEN_REQUEST_URL)
case "${AUTENTICACAO:-}" in
  wif)        manter="" ;;
  chave)      manter="ANTHROPIC_API_KEY" ;;
  assinatura) manter="CLAUDE_CODE_OAUTH_TOKEN" ;;
  *)          manter="*" ;;   # execução local sem modo definido: mantém as que tiverem valor
esac
for var in ANTHROPIC_API_KEY ANTHROPIC_AUTH_TOKEN CLAUDE_CODE_OAUTH_TOKEN; do
  if [[ -z "${!var:-}" || ( "$manter" != "*" && "$var" != "$manter" ) ]]; then
    remover_env+=(-u "$var")
  fi
done
echo "Credencial do Claude: ${AUTENTICACAO:-local}"
set +e
env "${remover_env[@]}" claude -p "$(cat "$prompt")" \
  --model "$AGENTE_MODELO" \
  --max-turns "$MAX_TURNS" \
  --allowedTools "$ferramentas" \
  --disallowedTools "WebFetch,WebSearch" \
  --output-format json > "$resultado"
codigo_claude=$?
set -e

metrica() {
  node -e 'let s="";process.stdin.on("data",d=>s+=d).on("end",()=>{try{const v=JSON.parse(s)[process.argv[1]];console.log(v===undefined?"?":v)}catch{console.log("?")}})' "$1" < "$resultado"
}
turnos=$(metrica num_turns)
custo=$(metrica total_cost_usd)
situacao=$(metrica subtype)
com_erro=$(metrica is_error)
echo "Claude terminou: código=${codigo_claude} situação=${situacao} erro=${com_erro} turnos=${turnos} custo=US\$${custo}"
rodape="<sub>🤖 Agente dev · modelo \`${AGENTE_MODELO}\` · ${turnos} turnos · US\$ ${custo} · [execução](${RUN_URL})</sub>"

# ---------------------------------------------------------------- 5. Resultado
# Erro do Claude (API recusou, limite de turnos, CLI falhou): o "subtype" pode vir "success" mesmo
# assim, então valem is_error e o código de saída. Mudanças parciais são descartadas e o job fica
# vermelho, para a falha não passar despercebida.
if [[ "$codigo_claude" -ne 0 || "$com_erro" == "true" ]]; then
  status_api=$(metrica api_error_status)
  # "result" traz a mensagem de erro. Uma linha, sem crases e curta: ela vai para um bloco de código.
  motivo=$(metrica result | tr '\n`' '  ' | cut -c1-300)
  [[ "$status_api" != "?" ]] && motivo="HTTP ${status_api}: ${motivo}"
  echo "::error::Claude falhou: ${motivo}"
  git checkout -q -- . && git clean -qfd -e "$DIR_AGENTE"
  finalizado=true
  devolver_para_humano "o Claude terminou com erro (${situacao}, código ${codigo_claude}):

\`\`\`
${motivo}
\`\`\`

${rodape}"
  exit 1
fi

if [[ -f "$DIR_AGENTE/sem-mudanca.md" ]]; then
  git checkout -q -- . && git clean -qfd -e "$DIR_AGENTE"
  finalizado=true
  rotular "precisa-humano" "agente:em-andamento"
  comentar "🤖 **Agente dev** decidiu não alterar o código:

$(cat "$DIR_AGENTE/sem-mudanca.md")

${rodape}"
  exit 0
fi

if [[ -z "$(git status --porcelain)" ]]; then
  finalizado=true
  devolver_para_humano "o agente terminou (${situacao}) sem alterar nenhum arquivo.

${rodape}"
  exit 0
fi

log "Commitando"
git add -A
git -c user.name="Agente Dev (fábrica)" -c user.email="agente-dev@users.noreply.github.com" \
  commit -q -m "${tipo}: ${titulo}" -m "Closes #${ISSUE}"
git --no-pager show --stat --oneline HEAD | head -20

log "Guardas locais"
if ! saida_guardas=$(AGENTE=true bash scripts/guardas.sh origin/main HEAD 2>&1); then
  echo "$saida_guardas"
  finalizado=true
  devolver_para_humano "a mudança violou as guardas da fábrica, então o PR não foi aberto:

\`\`\`
${saida_guardas}
\`\`\`

${rodape}"
  exit 0
fi
echo "$saida_guardas"

# ---------------------------------------------------------------- 6. PR
log "Publicando a branch e abrindo o PR"
git push -q --force "$(remoto)" "HEAD:refs/heads/${BRANCH}"

corpo_pr="$DIR_AGENTE/corpo-pr.md"
{
  if [[ -f "$DIR_AGENTE/pr.md" ]]; then cat "$DIR_AGENTE/pr.md"; else echo "_O agente não escreveu a descrição._"; fi
  printf '\n\nCloses #%s\n\n---\n%s\n' "$ISSUE" "$rodape"
} > "$corpo_pr"

args_pr=(--repo "$REPO" --base main --head "$BRANCH" --title "${tipo}: ${titulo}" --body-file "$corpo_pr" --label agente)
[[ -n "$label_pr" ]] && args_pr+=(--label "$label_pr")
url_pr=$(gh pr create "${args_pr[@]}")

finalizado=true
rotular "agente:pr-aberto" "agente:em-andamento"
comentar "🤖 **Agente dev** abriu o PR ${url_pr}. O CI vai rodar \`mvn verify\`, a prova vermelho→verde e as guardas.

${rodape}"
echo "PR: ${url_pr}"
