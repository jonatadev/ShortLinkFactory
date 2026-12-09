---
title: Visão geral
---

# ShortLinkFactory

--8<-- "README.md:visao-geral"

## Como a fábrica funciona

```mermaid
flowchart TB
    I["Issue com a label agente:pronto"] --> T
    subgraph agente["Agente dev · Claude Code no GitHub Actions"]
        direction LR
        T["1 · escreve o teste<br/>que falha"] --> F["2 · corrige o código"]
        F --> V["3 · mvn verify completo<br/>+ revisa o git diff"]
    end
    V -->|"branch agente/issue-N"| P["Pull request"]
    T -.->|"sem solução segura"| H["precisa-humano"]
    P --> C1 & C2 & C3 & C4 & C5
    subgraph checks["Verificações obrigatórias"]
        C1["mvn verify<br/>cobertura ≥ 80%"]
        C2["Prova<br/>vermelho→verde"]
        C3["Guardas"]
        C4["Gitleaks"]
        C5["Provas Lean"]
    end
    C1 & C2 & C3 & C4 & C5 --> R["Revisão humana"]
    R -->|merge| M[("main")]
```

Os testes são o critério de aceite: um PR só entra se o teste novo **falhava** antes da
correção e **passa** depois. Os detalhes estão em [Fábrica de software](fabrica.md).

## Arquitetura

Camadas simples: os controllers só convertem HTTP em DTO, e todas as regras ficam no
`ShortLinkService`, que recebe o relógio (`Clock`) por injeção para os testes controlarem o tempo.

```mermaid
flowchart TB
    cliente(["Cliente HTTP"]) --> web
    subgraph web["web · controllers"]
        LC["LinkController<br/>/api/links"]
        RC["RedirectController<br/>/{codigo}"]
        GEH["GlobalExceptionHandler<br/>erros como ProblemDetail"]
    end
    subgraph service["service · regras de negócio"]
        SLS["ShortLinkService<br/>Regras 1 a 7"]
        GC["GeradorDeCodigoBase62"]
        CLK["Clock injetado"]
    end
    subgraph repository["repository · Spring Data JPA"]
        SLR["ShortLinkRepository"]
        CR["CliqueRepository"]
    end
    LC --> SLS
    RC --> SLS
    SLS --> GC
    SLS --> CLK
    SLS --> SLR
    SLS --> CR
    SLS -. "exceções" .-> GEH
    SLR --> DB[("PostgreSQL 16<br/>H2 nos testes")]
    CR --> DB
```

## Por onde começar

| Quero... | Página |
|----------|--------|
| Entender o que o encurtador faz | [Regras de negócio](regras.md) |
| Chamar a API | [API](api.md) |
| Rodar localmente ou em staging | [Como executar](executar.md) |
| Configurar ou usar o agente | [Fábrica de software](fabrica.md) |
| Medir o agente | [Evals](evals.md) |
| Ver as regras provadas em Lean | [Especificação formal](formal.md) |
| Saber o que vem a seguir | [Roadmap](roadmap.md) |
| Mudar o código | [Contribuindo](contribuindo.md) |
