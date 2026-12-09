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
    end
    S->>DB: travarParaAtualizar(link): SELECT ... FOR UPDATE
    Note over S,DB: espera outros cliques no mesmo link e relê totalCliques
    alt agora ≥ expiraEm (Regra 4)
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

## Cliques simultâneos

As regras 5 e 6 valem também quando vários usuários acessam o mesmo link ao mesmo tempo:

- **Nenhum clique se perde:** cada redirecionamento bem-sucedido soma exatamente 1 ao
  `totalCliques` e grava o seu `Clique`.
- **O limite continua exato:** com `limiteCliques = N`, só os N primeiros acessos redirecionam
  (`302`); os demais recebem `410`, nunca um `409`.

Para isso, depois do `findByCodigo` o `ShortLinkService` chama
`ShortLinkRepository#travarParaAtualizar`, que trava a linha do link até o fim da transação
(`SELECT ... FOR UPDATE`) e relê o contador do banco. Acessos ao **mesmo** link são processados
um de cada vez; links diferentes não se bloqueiam. O `@Version` do `ShortLink` fica como rede de
segurança.

A semântica é a mesma da execução sequencial descrita pelo modelo em Lean: a trava só garante
que a execução concorrente equivale a alguma ordem sequencial dos acessos. Os testes
`cliquesSimultaneosRedirecionamTodosEContamTodos` e `cliquesSimultaneosRespeitamOLimite`
(`LinkApiIntegrationTest`) disparam 20 acessos simultâneos para verificar isso.
