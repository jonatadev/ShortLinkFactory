# Alias reservado é aceito quando escrito em maiúsculas

`api`, `actuator` e `error` são aliases reservados (regra 2), mas `"alias": "API"` ou
`"alias": "Actuator"` é aceito com `201`.

## Esperado

A checagem de alias reservado não diferencia maiúsculas de minúsculas: `API`, `Actuator`, `ERROR`
etc. respondem `400` (`requisicao-invalida`). Aliases que só começam com essas palavras, como
`apis` ou `errors`, continuam válidos.
