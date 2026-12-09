# Domínio com ß redireciona para outro domínio

Um link criado para `https://straße.de/` redireciona para `https://strasse.de/`, que é **outro
domínio**. O usuário que clica no link curto vai parar num site diferente do que foi cadastrado.

## Como reproduzir

```bash
curl -i -X POST localhost:8080/api/links -H 'Content-Type: application/json' \
  -d '{"url":"https://straße.de/"}'
# 201 { "codigo": "abc123", ... }

curl -i localhost:8080/abc123
# 302  Location: https://strasse.de/
```

## Esperado

O link curto nunca pode levar a um domínio diferente do cadastrado. Para hosts com `ß`, a API deve
**recusar** a URL com `400` ou **redirecionar para o domínio correto** (`xn--strae-oqa.de`, pela
IDNA2008). Outros domínios acentuados continuam funcionando, por exemplo
`https://münchen.de/` → `https://xn--mnchen-3ya.de/`, e `ß` fora do host (no caminho ou na query)
continua aceito.
