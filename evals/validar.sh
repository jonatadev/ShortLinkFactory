#!/usr/bin/env bash
# Confere se cada caso do banco de bugs é válido, sem chamar o Claude (só Maven):
#   1. com o bug, a suíte do projeto passa (mvn verify): o bug não é óbvio pelo CI;
#   2. com o bug, os testes ocultos falham: eles realmente detectam o problema;
#   3. com a correção (código atual, ou solucao.patch nas funcionalidades), os ocultos passam.
#
# Uso: evals/validar.sh [caso ...]      (sem argumentos: todos os casos)
source "$(dirname "$0")/lib.sh"

TMP="${EVAL_TMP:-$(mktemp -d)}"
falhas=0
linhas=()

for caso in $(listar_casos "$@"); do
  log "Validando $caso"
  ocultos=$(testes_ocultos "$caso")
  com_bug="$TMP/$caso-bug"; com_solucao="$TMP/$caso-solucao"
  r1="✅"; r2="✅"; r3="✅"

  preparar_espaco "$caso" "$com_bug" bug
  if ! mvn_em "$com_bug" "$TMP/$caso-1-suite.log" verify; then
    r1="❌"; echo "   suíte falhou com o bug: $TMP/$caso-1-suite.log" >&2
  fi
  copiar_ocultos "$caso" "$com_bug"
  if mvn_em "$com_bug" "$TMP/$caso-2-oculto-bug.log" test -Dtest="$ocultos"; then
    r2="❌"; echo "   os testes ocultos passaram com o bug: não detectam nada" >&2
  fi

  preparar_espaco "$caso" "$com_solucao" solucao
  copiar_ocultos "$caso" "$com_solucao"
  if ! mvn_em "$com_solucao" "$TMP/$caso-3-oculto-solucao.log" test -Dtest="$ocultos"; then
    r3="❌"; echo "   os testes ocultos falharam com a correção: $TMP/$caso-3-oculto-solucao.log" >&2
  fi

  [[ "$r1$r2$r3" == "✅✅✅" ]] || falhas=$((falhas + 1))
  linhas+=("| \`$caso\` | $r1 | $r2 | $r3 |")
  [[ "$r1$r2$r3" == "✅✅✅" ]] && rm -rf "$com_bug" "$com_solucao"
done

echo
echo "| Caso | Suíte verde com o bug | Oculto falha com o bug | Oculto passa com a correção |"
echo "|------|:-:|:-:|:-:|"
printf '%s\n' "${linhas[@]}"
echo
if [[ $falhas -gt 0 ]]; then
  echo "$falhas caso(s) inválido(s). Logs em $TMP"
  exit 1
fi
echo "Todos os casos são válidos."
