# Estatísticas contam cliques da noite no dia seguinte

Um clique feito às 22:30 de 9 de março, horário de Brasília, aparece nas estatísticas por dia como
sendo de **10 de março**.

## Como reproduzir

1. Crie um link e acesse-o às `2026-03-10T01:30:00Z` (22:30 do dia 9 em São Paulo).
2. `GET /api/links/{codigo}/stats` → `cliquesPorDia` traz `{"data": "2026-03-10", "cliques": 1}`.

## Esperado

Pela regra 7, os cliques por dia usam o fuso `America/Sao_Paulo`: o clique deve contar para
`2026-03-09`.
