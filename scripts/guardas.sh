#!/usr/bin/env bash
# Guardas da fábrica: barram mudanças que "fazem o build passar" enfraquecendo a verificação.
#
# Para todos os PRs:
#   - cobertura.minima do pom.xml não pode diminuir (nem a regra do JaCoCo sumir)
#   - nenhum arquivo de teste pode ser apagado
#   - nenhum @Disabled pode ser adicionado
#   - o número de testes (@Test, @ParameterizedTest, @RepeatedTest) não pode diminuir
# Só para PRs de agente (AGENTE=true):
#   - não pode alterar .github/, scripts/, evals/, formal/ (com os vetores e o teste de conformidade)
#     nem CLAUDE.md: as regras, a especificação e o placar da fábrica são dos humanos
#
# Uso:
#   scripts/guardas.sh <base> [head]
#   AGENTE=true scripts/guardas.sh origin/main

set -euo pipefail

BASE_REF="${1:?uso: $0 <base> [head]}"
HEAD_REF="${2:-HEAD}"
HEAD_SHA=$(git rev-parse "$HEAD_REF")
BASE_SHA=$(git merge-base "$BASE_REF" "$HEAD_SHA")

falhas=0
erro() { echo "::error::$*"; falhas=$((falhas + 1)); }
ok()   { echo "  ok: $*"; }

cobertura() {
  git show "$1:pom.xml" | sed -n 's:.*<cobertura.minima>\(.*\)</cobertura.minima>.*:\1:p' | head -1
}
regras_jacoco() {
  git show "$1:pom.xml" | grep -c '<goal>check</goal>' || true
}
contar_testes() {
  git grep -h -o -E '@(Test|ParameterizedTest|RepeatedTest)\b' "$1" -- 'src/test/java' | wc -l | tr -d ' '
}

echo "Guardas: $(git rev-parse --short "$BASE_SHA")..$(git rev-parse --short "$HEAD_SHA") (AGENTE=${AGENTE:-false})"

# 1. Cobertura mínima
min_base=$(cobertura "$BASE_SHA")
min_head=$(cobertura "$HEAD_SHA")
if [[ -z "$min_head" ]]; then
  erro "pom.xml: a propriedade cobertura.minima foi removida."
elif awk -v b="$min_base" -v h="$min_head" 'BEGIN { exit !(h < b) }'; then
  erro "pom.xml: cobertura.minima caiu de $min_base para $min_head."
else
  ok "cobertura.minima = $min_head (base: $min_base)"
fi
if (( $(regras_jacoco "$HEAD_SHA") < $(regras_jacoco "$BASE_SHA") )); then
  erro "pom.xml: a verificação de cobertura do JaCoCo (goal check) foi removida."
fi

# 2. Testes apagados
apagados=$(git diff --name-only --diff-filter=D "$BASE_SHA" "$HEAD_SHA" -- src/test)
if [[ -n "$apagados" ]]; then
  erro "Arquivos de teste apagados: $(paste -sd' ' <<<"$apagados")"
else
  ok "nenhum arquivo de teste apagado"
fi

# 3. @Disabled novo
# Pega @Disabled, @DisabledIf..., @DisabledOnOs etc., com ou sem o pacote completo.
desabilitados=$(git diff "$BASE_SHA" "$HEAD_SHA" -- src/test | grep -E '^\+.*@([[:alnum:]_.]+\.)?Disabled[[:alnum:]]*' || true)
if [[ -n "$desabilitados" ]]; then
  erro "@Disabled adicionado em testes: $desabilitados"
else
  ok "nenhum @Disabled novo"
fi

# 4. Quantidade de testes
testes_base=$(contar_testes "$BASE_SHA")
testes_head=$(contar_testes "$HEAD_SHA")
if (( testes_head < testes_base )); then
  erro "Número de testes caiu de $testes_base para $testes_head."
else
  ok "testes: $testes_base -> $testes_head"
fi

# 5. Caminhos reservados (só agentes)
if [[ "${AGENTE:-false}" == "true" ]]; then
  reservados=$(git diff --name-only "$BASE_SHA" "$HEAD_SHA" -- .github scripts evals formal CLAUDE.md \
    src/test/resources/conformidade src/test/java/com/jonatas/shortlinkfactory/service/ConformidadeLeanTest.java)
  if [[ -n "$reservados" ]]; then
    erro "PR de agente alterou arquivos reservados a humanos: $(paste -sd' ' <<<"$reservados")"
  else
    ok "nenhum arquivo reservado alterado"
  fi
fi

if (( falhas > 0 )); then
  echo "GUARDAS: $falhas violação(ões)."
  exit 1
fi
echo "GUARDAS OK"
