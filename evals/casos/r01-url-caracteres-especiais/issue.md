# URLs válidas com | ou { } na query, ou com domínio acentuado, são rejeitadas com 400

Algumas URLs que funcionam normalmente no navegador não podem ser encurtadas: a API responde
`400 Requisição inválida`.

## Como reproduzir

```bash
curl -i -X POST localhost:8080/api/links -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/busca?filtro=a|b"}'
```

O mesmo acontece com:

- `https://example.com/produtos?ids={1,2}`
- `https://münchen.de/` (domínio com acento)

## Esperado

- A criação responde `201`, e a URL original é guardada como foi enviada.
- O acesso ao link curto (`GET /{codigo}`) responde `302`. O cabeçalho `Location` precisa ser uma
  URI válida (ASCII), como exige o HTTP, e apontar para o mesmo endereço: mesmo host e mesma query.
- URLs sem `http`/`https`, sem host ou com espaços continuam rejeitadas com `400`.
