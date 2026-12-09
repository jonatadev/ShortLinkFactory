# Especificação formal em Lean 4

As regras de negócio do ShortLinkFactory escritas em [Lean 4](https://lean-lang.org), com
**teoremas provados**: eles valem para qualquer link, instante e sequência de acessos, não só para
os exemplos dos testes.

<!-- --8<-- [start:como-funciona] -->
## Como funciona

```mermaid
flowchart LR
    M["Modelo<br/>ShortLink/Modelo.lean"] --> T["Teoremas<br/>ShortLink/Teoremas.lean"]
    M --> G["lake exe vetores<br/>Main.lean"]
    G --> V["vetores.json<br/>src/test/resources/conformidade"]
    V --> J["ConformidadeLeanTest<br/>(mvn verify)"]
    J --> S["ShortLinkService<br/>(Java)"]
```

1. **Modelo** (`ShortLink/Modelo.lean`): espelho do `ShortLink` e do `ShortLinkService`, com as
   verificações na mesma ordem do Java.
2. **Teoremas** (`ShortLink/Teoremas.lean`): `lake build --wfail` só termina se todas as provas
   fecharem. Um `sorry` ou um aviso também derrubam o build.
3. **Conformidade**: provar o modelo não adianta se o Java fizer outra coisa. Por isso,
   `lake exe vetores` roda o modelo sobre 310 entradas com semente fixa, concentradas nas bordas
   (o instante exato da expiração, o último clique permitido, a virada do dia em São Paulo, aliases
   em maiúsculas), e grava o JSON. O `ConformidadeLeanTest` reproduz cada entrada no
   `ShortLinkService` e exige as mesmas respostas.
<!-- --8<-- [end:como-funciona] -->

<!-- --8<-- [start:teoremas] -->
## O que está provado

| Regra | Teorema | Em palavras |
|-------|---------|-------------|
| 2 | `reservado_ignora_maiusculas` | "API", "Api" e "api" são tratados igual |
| 4 | `expira_no_instante_exato` | no instante exato de `expiraEm` o link já está expirado |
| 4 | `nao_expira_antes` | um milissegundo antes, não |
| 4 | `expirado_nao_registra_cliques` | depois de expirar, nenhum acesso registra clique |
| 4 e 5 | `expiracao_tem_prioridade` | expirado **e** sem cliques disponíveis responde "expirado" |
| 5 | `nunca_passa_do_limite` | o contador nunca passa do limite, em qualquer sequência de acessos |
| 5 | `redirecionamentos_com_limite` | com limite `n`, exatamente `min(n − cliques, k)` de `k` acessos redirecionam |
| 6 | `contador_igual_aos_cliques_gravados` | o contador sobe exatamente um por clique gravado |
| 6 | `cliques_gravados_sao_os_redirecionamentos` | há um clique gravado por redirecionamento, e só por eles |
| 6 | `recusa_nao_muda_o_link` | um acesso recusado não muda nada |
| 7 | `virada_do_dia` | o dia muda às 03:00 UTC, que é a meia-noite em São Paulo |
| 7 | `soma_por_dia_igual_ao_total` | nenhum clique se perde nem conta duas vezes no agrupamento por dia |
| complementar | `criado_valido_nao_nasce_expirado` | um link criado com `expiraEm` válido não nasce expirado |

**Simplificações:**
- o fuso `America/Sao_Paulo` é modelado como UTC−3 fixo, o que vale desde 2019, quando o horário
  de verão acabou; os vetores usam datas de 2026;
- a Regra 1 (validação e codificação de URLs e domínios IDN) fica de fora, por ser cara de
  formalizar;
- não há Mathlib, para o build continuar em segundos.

**O que já foi medido:**
- Aplicando ao Java os seis bugs plantados do [banco de bugs](https://github.com/jonatadev/ShortLinkFactory/tree/main/evals) (`p01` a `p06`),
  o `ConformidadeLeanTest` falha em todos, com 7 a 143 vetores reprovados por bug.
- Introduzir no modelo o bug do `p01` (`<` no lugar de `≤` na expiração) derruba quatro teoremas.
<!-- --8<-- [end:teoremas] -->

<!-- --8<-- [start:uso] -->
## Uso

Instale o Lean com o [elan](https://github.com/leanprover/elan). O projeto fixa a versão em
`formal/lean-toolchain`. Depois, rode:

```bash
cd formal
lake build --wfail                                                     # prova os teoremas
lake exe vetores > ../src/test/resources/conformidade/vetores.json     # regenera os vetores
cd .. && mvn test -Dtest=ConformidadeLeanTest                          # confere o Java
```

O workflow **Formal** faz as duas primeiras etapas em todo PR e falha se os vetores versionados
divergirem do modelo. A terceira roda no `mvn verify` do CI.

**Mudou uma regra de negócio?** No mesmo PR:
1. atualize o modelo;
2. ajuste ou acrescente o teorema;
3. regenere os vetores;
4. mude o Java;
5. atualize a tabela de regras no README.

`formal/`, os vetores e o `ConformidadeLeanTest` são reservados a humanos. O agente dev não pode
alterá-los, para não poder enfraquecer a especificação.
<!-- --8<-- [end:uso] -->
