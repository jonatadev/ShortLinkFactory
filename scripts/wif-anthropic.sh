#!/usr/bin/env bash
# Autentica o Claude Code na API da Anthropic via Workload Identity Federation (WIF),
# dentro de um job do GitHub Actions. Nenhuma chave de API fica guardada no repositório.
#
# O que faz:
#   1. Pede ao GitHub um token OIDC (audience https://api.anthropic.com) e o grava num arquivo.
#   2. Testa a troca desse token na Anthropic, para falhar cedo com uma mensagem clara.
#   3. Escreve um perfil de federação em ~/.config/anthropic/configs/<perfil>.json e o ativa.
#      O Claude Code lê esse perfil e faz a troca sozinho, renovando quando o token expira.
#   4. Deixa um processo em segundo plano renovando o token do GitHub a cada WIF_RENOVAR_A_CADA
#      segundos, porque:
#        - o token do GitHub vale ~5 min e o da Anthropic no máximo o dobro do tempo restante dele;
#        - cada token do GitHub só pode ser trocado uma vez (proteção contra replay).
#
# Requisitos: job com "permissions: id-token: write", curl e jq.
# Variáveis: ANTHROPIC_FEDERATION_RULE_ID, ANTHROPIC_ORGANIZATION_ID (obrigatórias),
#            ANTHROPIC_WORKSPACE_ID (obrigatória só se a regra cobrir vários workspaces),
#            WIF_PERFIL (padrão: fabrica), WIF_RENOVAR_A_CADA (padrão: 120 segundos).

set -euo pipefail

: "${ACTIONS_ID_TOKEN_REQUEST_URL:?o job precisa de 'permissions: id-token: write'}"
: "${ACTIONS_ID_TOKEN_REQUEST_TOKEN:?o job precisa de 'permissions: id-token: write'}"
: "${ANTHROPIC_FEDERATION_RULE_ID:?defina a variável do repositório ANTHROPIC_FEDERATION_RULE_ID}"
: "${ANTHROPIC_ORGANIZATION_ID:?defina a variável do repositório ANTHROPIC_ORGANIZATION_ID}"

AUDIENCE="https://api.anthropic.com"
DIR="${ANTHROPIC_CONFIG_DIR:-$HOME/.config/anthropic}"
PERFIL="${WIF_PERFIL:-fabrica}"
JWT="$DIR/github-oidc.jwt"
INTERVALO="${WIF_RENOVAR_A_CADA:-120}"
WORKSPACE="${ANTHROPIC_WORKSPACE_ID:-}"

mkdir -p "$DIR/configs"
chmod 700 "$DIR"

# Grava o token num arquivo temporário e troca de uma vez (mv), para o Claude Code nunca ler um arquivo pela metade.
buscar_jwt() {
  local tmp="$JWT.tmp"
  curl -fsS --retry 3 \
    -H "Authorization: Bearer ${ACTIONS_ID_TOKEN_REQUEST_TOKEN}" \
    "${ACTIONS_ID_TOKEN_REQUEST_URL}&audience=${AUDIENCE}" \
    | jq -r '.value // empty' > "$tmp"
  [[ -s "$tmp" ]] || { echo "token OIDC vazio" >&2; return 1; }
  chmod 600 "$tmp"
  mv -f "$tmp" "$JWT"
}

echo "==> Pedindo token OIDC ao GitHub"
buscar_jwt

echo "==> Testando a troca na Anthropic"
corpo=$(jq -n \
  --arg assertion "$(cat "$JWT")" \
  --arg regra "$ANTHROPIC_FEDERATION_RULE_ID" \
  --arg org "$ANTHROPIC_ORGANIZATION_ID" \
  --arg ws "$WORKSPACE" \
  '{grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion: $assertion, federation_rule_id: $regra, organization_id: $org}
   + (if $ws != "" then {workspace_id: $ws} else {} end)')
resposta=$(curl -sS -w '\n%{http_code}' https://api.anthropic.com/v1/oauth/token \
  -H 'content-type: application/json' -d "$corpo")
status=$(tail -n1 <<<"$resposta")
if [[ "$status" != "200" ]]; then
  echo "::error::A troca de token WIF falhou (HTTP ${status}). Veja o motivo em Console > Workload identity > History."
  head -n -1 <<<"$resposta" | jq -c '.error // .' >&2 || true
  # Os claims não são segredo e são o que a regra compara: mostrar ajuda a achar a divergência.
  # (O token em si não é exibido; ele já foi usado e vale poucos minutos.)
  echo "Claims do token do GitHub (compare com a regra de federação):" >&2
  jq -rR 'split(".")[1] | gsub("-";"+") | gsub("_";"/") | @base64d | fromjson
          | {iss, sub, aud, event_name, ref, job_workflow_ref, repository_owner, repository_owner_id, repository_id}' \
    < "$JWT" >&2 || true
  exit 1
fi
head -n -1 <<<"$resposta" | jq -r '"    OK: escopo \(.scope), expira em \(.expires_in)s"'

# O token acabou de ser usado no teste e não pode ser trocado de novo: busca outro para o Claude Code.
buscar_jwt

echo "==> Escrevendo o perfil de federação '${PERFIL}'"
jq -n \
  --arg regra "$ANTHROPIC_FEDERATION_RULE_ID" \
  --arg org "$ANTHROPIC_ORGANIZATION_ID" \
  --arg ws "$WORKSPACE" \
  --arg jwt "$JWT" \
  '{version: "1.0",
    authentication: {type: "oidc_federation", federation_rule_id: $regra,
                     identity_token: {source: "file", path: $jwt}},
    organization_id: $org,
    base_url: "https://api.anthropic.com"}
   + (if $ws != "" then {workspace_id: $ws} else {} end)' > "$DIR/configs/${PERFIL}.json"
echo "$PERFIL" > "$DIR/active_config"

echo "==> Renovando o token do GitHub a cada ${INTERVALO}s em segundo plano"
nohup bash -c "
  JWT='$JWT'; AUDIENCE='$AUDIENCE'
  $(declare -f buscar_jwt)
  while sleep '$INTERVALO'; do buscar_jwt || echo \"\$(date -u +%T) falha ao renovar\" >&2; done
" > "$DIR/renovacao.log" 2>&1 &

if [[ -n "${GITHUB_ENV:-}" ]]; then
  echo "ANTHROPIC_PROFILE=${PERFIL}" >> "$GITHUB_ENV"
fi
echo "WIF pronto: perfil '${PERFIL}' ativo."
