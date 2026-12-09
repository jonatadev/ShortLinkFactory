#!/usr/bin/env bash
# Funções comuns do banco de bugs (evals/validar.sh e evals/rodar.sh).
#
# Formato de um caso (evals/casos/<id>/):
#   caso.json      metadados: id, titulo, tipo (bug-real | bug-plantado | funcionalidade), regra, dificuldade
#   issue.md       texto da issue entregue ao agente; a primeira linha "# ..." é o título
#   bug.patch      (opcional) aplicado sobre o código atual para reintroduzir o bug; também
#                  remove os testes que o pegariam, para a suíte começar verde, como na vida real
#   solucao.patch  (opcional, para funcionalidades) solução de referência, usada só na validação
#   oculto/        testes ocultos, com o caminho relativo à raiz do repositório. O agente nunca os vê:
#                  são copiados depois que ele termina, e o caso conta como resolvido se passarem.
set -euo pipefail

RAIZ="$(git rev-parse --show-toplevel)"
CASOS="$RAIZ/evals/casos"

log() { printf '\n==> %s\n' "$*" >&2; }

# Lista os ids dos casos (todos ou os informados).
listar_casos() {
  if [[ $# -gt 0 ]]; then printf '%s\n' "$@"; else ls "$CASOS"; fi
}

titulo_do_caso() { head -n1 "$CASOS/$1/issue.md" | sed -E 's/^#[[:space:]]*//'; }
corpo_do_caso() { tail -n +2 "$CASOS/$1/issue.md" | sed '/./,$!d'; }

# Classes dos testes ocultos, no formato aceito por -Dtest (A,B).
testes_ocultos() {
  (cd "$CASOS/$1/oculto" && find . -name '*Test.java' -printf '%f\n' | sed 's/\.java$//' | paste -sd, -)
}

# Cria em $2 um espaço de trabalho isolado para o caso $1, a partir do HEAD:
#   - exporta os arquivos versionados com git archive (sem o histórico do projeto, que contém
#     os testes ocultos e as correções originais) e remove evals/;
#   - aplica bug.patch (MODO=bug, padrão) ou solucao.patch (MODO=solucao);
#   - inicia um repositório git novo com um único commit "estado inicial".
preparar_espaco() {
  local caso="$1" destino="$2" modo="${3:-bug}"
  rm -rf "$destino"; mkdir -p "$destino"
  git -C "$RAIZ" archive HEAD | tar -x -C "$destino"
  # Sem evals/ (testes ocultos) e sem a camada formal: o ConformidadeLeanTest pega os bugs
  # plantados, e a premissa do banco é que a suíte começa verde com o bug.
  rm -rf "$destino/evals" "$destino/formal" "$destino/src/test/resources/conformidade" \
    "$destino/src/test/java/com/jonatas/shortlinkfactory/service/ConformidadeLeanTest.java"
  (
    cd "$destino"
    git init -q -b main
    git config user.email "eval@shortlinkfactory.local"
    git config user.name "eval"
    local patch=""
    [[ "$modo" == "bug" && -f "$CASOS/$caso/bug.patch" ]] && patch="$CASOS/$caso/bug.patch"
    [[ "$modo" == "solucao" && -f "$CASOS/$caso/solucao.patch" ]] && patch="$CASOS/$caso/solucao.patch"
    if [[ -n "$patch" ]]; then git apply --whitespace=nowarn "$patch"; fi
    git add -A
    git commit -q -m "estado inicial"
  )
}

# Copia os testes ocultos do caso para o espaço de trabalho.
copiar_ocultos() {
  cp -r "$CASOS/$1/oculto/." "$2/"
}

# Roda o Maven no espaço de trabalho; devolve o código de saída e guarda o log.
mvn_em() {
  local dir="$1" logf="$2"; shift 2
  (cd "$dir" && mvn -B -q "$@") > "$logf" 2>&1
}
