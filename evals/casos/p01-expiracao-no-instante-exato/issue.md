# Link continua redirecionando no instante exato da expiração

Criei um link com `"expiraEm": "2026-03-10T13:00:00Z"`. Às `13:00:00` em ponto, o acesso ainda
redireciona (`302`). Pela regra 4 do README, o link expira quando agora ≥ `expiraEm`.

## Esperado

- Às `13:00:00.000` exatas, `GET /{codigo}` responde `410` (`link-indisponivel`) e o clique não é
  contado.
- Um instante antes (`12:59:59.999`), o acesso continua redirecionando com `302`.
