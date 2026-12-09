# Endpoint para consultar um link sem redirecionar

Hoje não há como ver os dados de um link sem acessá-lo, e o acesso conta como clique.

## Proposta

`GET /api/links/{codigo}`:

- `200` com o mesmo corpo da criação: `codigo`, `urlCurta`, `urlOriginal`, `criadoEm`, `expiraEm`
  e `limiteCliques`.
- `404` com `ProblemDetail` (`type` = `urn:shortlinkfactory:erro:link-nao-encontrado`) para código
  inexistente.
- **Não** conta clique e funciona também para links expirados ou com o limite atingido.
- Atualize a tabela de endpoints do README.
