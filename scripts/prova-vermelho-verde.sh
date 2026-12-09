#!/usr/bin/env bash
# Prova vermelho→verde: transforma a regra de ouro do CLAUDE.md em verificação automática.
#
#   "Toda correção precisa vir com um teste que falhava antes e passa depois."
#
# 1. Se o PR muda src/main, precisa adicionar ou alterar testes em src/test.
# 2. VERMELHO: os testes do PR, rodando contra o código da base (sem a mudança), precisam FALHAR.
# 3. VERDE: os mesmos testes, rodando com a mudança, precisam PASSAR.
#
# Uso:
#   scripts/prova-vermelho-verde.sh <base> [head]
#   scripts/prova-vermelho-verde.sh origin/main          # compara a branch atual com a main
#
# Variáveis:
#   PULAR_PROVA=true   pula as etapas 2 e 3 (PRs com label "refatoracao", que não mudam comportamento)

set -euo pipefail

BASE_REF="${1:?uso: $0 <base> [head]}"
HEAD_REF="${2:-HEAD}"

HEAD_SHA=$(git rev-parse "$HEAD_REF")
BASE_SHA=$(git merge-base "$BASE_REF" "$HEAD_SHA")

erro()  { echo "::error::$*"; }
aviso() { echo "::notice::$*"; }

main_alterado=$(git diff --name-only "$BASE_SHA" "$HEAD_SHA" -- src/main)
if [[ -z "$main_alterado" ]]; then
  aviso "Nenhuma mudança em src/main: não há comportamento a provar."
  exit 0
fi

if [[ "${PULAR_PROVA:-false}" == "true" ]]; then
  aviso "PULAR_PROVA=true (refatoração sem mudança de comportamento): prova pulada. A suíte completa ainda roda no mvn verify."
  exit 0
fi

testes_alterados=$(git diff --name-only --diff-filter=AM "$BASE_SHA" "$HEAD_SHA" -- src/test/java)
if [[ -z "$testes_alterados" ]]; then
  erro "src/main mudou, mas nenhum teste foi adicionado ou alterado. Toda correção precisa vir com um teste (CLAUDE.md). Se for só refatoração, use a label 'refatoracao'."
  exit 1
fi

echo "Testes alterados no PR:"
sed 's/^/  - /' <<<"$testes_alterados"

# Classes de teste a rodar (Foo.java -> Foo*, para incluir as classes @Nested Foo$Bar).
filtro=$(grep -E 'Test\.java$' <<<"$testes_alterados" | xargs -r -n1 basename | sed 's/\.java$/*/' | paste -sd, - || true)
args_teste=(-B -q -Djacoco.skip=true)
if [[ -n "$filtro" ]]; then
  args_teste+=("-Dtest=$filtro" -Dsurefire.failIfNoSpecifiedTests=false)
  echo "Filtro de testes: $filtro"
else
  echo "Só arquivos auxiliares de teste mudaram: rodando a suíte inteira."
fi

# --- VERMELHO: código da base + testes do PR ---
dir_base=$(mktemp -d)
limpar() { git worktree remove --force "$dir_base" >/dev/null 2>&1 || rm -rf "$dir_base"; }
trap limpar EXIT

git worktree add --detach --quiet "$dir_base" "$BASE_SHA"
# shellcheck disable=SC2086
git -C "$dir_base" checkout "$HEAD_SHA" -- $testes_alterados

echo
echo "==> VERMELHO: rodando os testes do PR contra a base ($(git rev-parse --short "$BASE_SHA"))"
log_vermelho="$dir_base/vermelho.log"
if (cd "$dir_base" && mvn "${args_teste[@]}" test >"$log_vermelho" 2>&1); then
  erro "Os testes do PR PASSAM sem a mudança em src/main: eles não provam a correção. Escreva um teste que reproduza o problema."
  exit 1
fi

relatorios="$dir_base/target/surefire-reports"
if compgen -G "$relatorios/TEST-*.xml" >/dev/null; then
  echo "    Falharam sem a mudança (esperado):"
  awk '
    match($0, /<testcase name="[^"]*" classname="[^"]*"/) {
      split(substr($0, RSTART, RLENGTH), p, "\"")
      atual = p[4] " > " p[2]
    }
    /<(failure|error)[ >]/ && atual != "" { print "      - " atual; atual = "" }
  ' "$relatorios"/TEST-*.xml || true
else
  # Sem relatórios = os testes nem compilaram contra a base (ex.: usam API nova). Também conta como vermelho.
  echo "    Os testes do PR não compilam contra a base (API nova): conta como vermelho."
  grep -E '\[ERROR\].*\.java' "$log_vermelho" | head -5 | sed 's/^/      /' || true
fi

# --- VERDE: código do PR + testes do PR ---
echo
echo "==> VERDE: rodando os mesmos testes com a mudança ($(git rev-parse --short "$HEAD_SHA"))"
dir_head=$(mktemp -d)
limpar() {
  git worktree remove --force "$dir_base" >/dev/null 2>&1 || rm -rf "$dir_base"
  git worktree remove --force "$dir_head" >/dev/null 2>&1 || rm -rf "$dir_head"
}
git worktree add --detach --quiet "$dir_head" "$HEAD_SHA"
if ! (cd "$dir_head" && mvn "${args_teste[@]}" test >"$dir_head/verde.log" 2>&1); then
  erro "Os testes do PR FALHAM com a mudança. Últimas linhas:"
  tail -30 "$dir_head/verde.log"
  exit 1
fi
echo "    Passaram."

echo
echo "PROVA VERMELHO→VERDE OK"
