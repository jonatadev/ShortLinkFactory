# Estatísticas mostram o total de cliques, mas a lista por dia vem vazia

Depois de acessar um link duas vezes, `GET /api/links/{codigo}/stats` responde
`"totalCliques": 2`, mas `"cliquesPorDia": []`.

## Esperado

Pela regra 6, cada redirecionamento incrementa o contador **e registra o clique**. A lista
`cliquesPorDia` deve trazer `{"data": "<dia>", "cliques": 2}`.
