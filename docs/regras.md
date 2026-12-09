# Regras de negócio

Cada regra tem um grupo `@Nested` em `ShortLinkServiceTest`, com os casos de borda (instante
exato, último valor permitido, primeiro valor inválido).

--8<-- "README.md:regras"

## Ciclo de vida de um link

```mermaid
stateDiagram-v2
    state "Ativo" as Ativo
    state "Limite atingido" as Limite
    state "Expirado" as Expirado
    Ativo : GET → 302 e conta 1 clique
    Limite : GET → 410 (limite atingido)
    Expirado : GET → 410 (expirado), para sempre
    [*] --> Ativo: POST /api/links → 201
    Ativo --> Limite: totalCliques = limiteCliques
    Ativo --> Expirado: agora ≥ expiraEm
    Limite --> Expirado: agora ≥ expiraEm
```

A expiração é definitiva e tem prioridade: um link expirado **e** sem cliques responde
"expirado". Isso está provado em Lean (`expiracao_tem_prioridade`), veja
[Especificação formal](formal.md).

## Redirecionamento passo a passo

```mermaid
sequenceDiagram
    autonumber
    actor U as Usuário
    participant RC as RedirectController
    participant S as ShortLinkService
    participant DB as Banco
    U->>RC: GET /{codigo}
    RC->>S: resolverParaRedirecionamento(codigo)
    S->>DB: findByCodigo(codigo)
    alt código não existe
        S-->>U: 404 link-nao-encontrado
    else agora ≥ expiraEm (Regra 4)
        S-->>U: 410 link-indisponivel (expirado)
    else totalCliques ≥ limiteCliques (Regra 5)
        S-->>U: 410 link-indisponivel (limite atingido)
    else disponível
        S->>DB: totalCliques + 1 e grava o Clique (Regra 6)
        S-->>RC: URL de destino, já codificada (Regra 1)
        RC-->>U: 302 Location
    end
```

Os erros saem como exceções do `ShortLinkService` e viram `ProblemDetail` no
`GlobalExceptionHandler`.
