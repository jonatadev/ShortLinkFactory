---
title: Visão geral
---

# ShortLinkFactory

--8<-- "README.md:visao-geral"

## Como a fábrica funciona

```mermaid
flowchart LR
    I[Issue] -->|label agente:pronto| A[Agente dev<br/>Claude Code]
    A -->|branch agente/issue-N| P[Pull request]
    P --> CI{CI}
    CI -->|mvn verify| R[Revisão humana]
    CI -->|guardas| R
    CI -->|prova vermelho→verde| R
    CI -->|Gitleaks| R
    R -->|merge| M[main]
    A -.->|sem solução| H[precisa-humano]
```

Os testes são o critério de aceite: um PR só entra se o teste novo **falhava** antes da
correção e **passa** depois. Os detalhes estão em [Fábrica de software](fabrica.md).

## Por onde começar

| Quero... | Página |
|----------|--------|
| Entender o que o encurtador faz | [Regras de negócio](regras.md) |
| Chamar a API | [API](api.md) |
| Rodar localmente ou em staging | [Como executar](executar.md) |
| Configurar ou usar o agente | [Fábrica de software](fabrica.md) |
| Mudar o código | [Contribuindo](contribuindo.md) |
