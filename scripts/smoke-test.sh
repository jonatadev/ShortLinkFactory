#!/usr/bin/env bash
# Verificação pós-deploy da fábrica de software.
#
# Sobe o docker compose (staging), cria um link, acessa o redirecionamento
# e confere as estatísticas. Sai com código 0 se tudo estiver certo.
#
# Uso:
#   scripts/smoke-test.sh            # sobe/atualiza o staging e testa (deixa rodando)
#   scripts/smoke-test.sh --down     # derruba o staging ao final
#   SKIP_UP=1 scripts/smoke-test.sh  # testa um ambiente que já está no ar
#
# Variáveis: APP_PORT (padrão 8080), TIMEOUT_SEGUNDOS (padrão 120).

set -euo pipefail

cd "$(dirname "$0")/.."

APP_PORT="${APP_PORT:-8080}"
BASE_URL="http://localhost:${APP_PORT}"
TIMEOUT_SEGUNDOS="${TIMEOUT_SEGUNDOS:-120}"
DERRUBAR=false
[[ "${1:-}" == "--down" ]] && DERRUBAR=true

passo() { printf '\n==> %s\n' "$*"; }
ok()    { printf '    OK: %s\n' "$*"; }

falhar() {
  printf '\n    FALHOU: %s\n' "$*" >&2
  if [[ "${SKIP_UP:-0}" != "1" ]]; then
    echo "---- últimos logs da aplicação ----" >&2
    docker compose logs --tail=50 app >&2 || true
  fi
  exit 1
}

finalizar() {
  if $DERRUBAR; then
    passo "Derrubando o staging"
    docker compose down -v
  fi
}
trap finalizar EXIT

command -v curl >/dev/null || falhar "curl não encontrado"

if [[ "${SKIP_UP:-0}" != "1" ]]; then
  passo "Subindo o staging (docker compose up -d --build)"
  APP_PORT="$APP_PORT" docker compose up -d --build
fi

passo "Aguardando /actuator/health ficar UP (até ${TIMEOUT_SEGUNDOS}s)"
inicio=$(date +%s)
until curl -fsS "${BASE_URL}/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; do
  if (( $(date +%s) - inicio > TIMEOUT_SEGUNDOS )); then
    falhar "a aplicação não ficou saudável em ${TIMEOUT_SEGUNDOS}s"
  fi
  sleep 2
done
ok "aplicação saudável"

ALIAS="smoke-$(date +%s)"
DESTINO="https://example.com/smoke?alias=${ALIAS}"

passo "Criando link com alias ${ALIAS}"
arquivo_corpo=$(mktemp)
resposta=$(curl -sS -o "$arquivo_corpo" -w '%{http_code}' \
  -H 'Content-Type: application/json' \
  -d "{\"url\":\"${DESTINO}\",\"alias\":\"${ALIAS}\"}" \
  "${BASE_URL}/api/links") || falhar "erro de rede ao criar link"
corpo=$(cat "$arquivo_corpo")
rm -f "$arquivo_corpo"
[[ "$resposta" == "201" ]] || falhar "esperado 201 ao criar, veio ${resposta}: ${corpo}"
echo "$corpo" | grep -q "\"codigo\":\"${ALIAS}\"" || falhar "resposta sem o código esperado: ${corpo}"
ok "201 Created"

passo "Acessando o redirecionamento /${ALIAS}"
saida=$(curl -sS -o /dev/null -w '%{http_code} %{redirect_url}' "${BASE_URL}/${ALIAS}") \
  || falhar "erro de rede no redirecionamento"
status="${saida%% *}"
location="${saida#* }"
[[ "$status" == "302" ]] || falhar "esperado 302, veio ${status}"
[[ "$location" == "$DESTINO" ]] || falhar "Location esperado ${DESTINO}, veio ${location}"
ok "302 -> ${location}"

passo "Conferindo estatísticas"
stats=$(curl -fsS "${BASE_URL}/api/links/${ALIAS}/stats") || falhar "erro ao buscar estatísticas"
echo "$stats" | grep -q '"totalCliques":1' || falhar "esperado totalCliques=1: ${stats}"
echo "$stats" | grep -q '"cliquesPorDia":\[{"data":"[0-9-]*","cliques":1}\]' \
  || falhar "cliquesPorDia inesperado: ${stats}"
ok "totalCliques=1 e um dia com 1 clique"

passo "Conferindo erro padronizado (404 com ProblemDetail)"
saida=$(curl -sS -w '\n%{http_code}' "${BASE_URL}/api/links/nao-existe-${ALIAS}/stats")
[[ "$(tail -n1 <<<"$saida")" == "404" ]] || falhar "esperado 404: ${saida}"
grep -q '"title":"Link não encontrado"' <<<"$saida" || falhar "corpo sem ProblemDetail: ${saida}"
ok "404 com ProblemDetail"

printf '\nSMOKE TEST PASSOU\n'
