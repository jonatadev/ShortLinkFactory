# Link pode ser criado já expirado

Se `expiraEm` for exatamente o instante atual, o link é criado (`201`), mas já nasce expirado: o
primeiro acesso responde `410`.

## Esperado

Pelas regras complementares do README, `expiraEm`, quando informado, deve estar **no futuro**.
`expiraEm` igual ao instante atual responde `400` (`requisicao-invalida`). Um instante depois
(por exemplo, +1 segundo) continua válido.
