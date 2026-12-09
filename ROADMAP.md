# Roadmap

Próximos passos do ShortLinkFactory como fábrica de software com agentes de IA. A regra para
priorizar: **medir antes de mudar**. Toda mudança na fábrica (prompt, modelo, guardas) passa
pelo [banco de bugs](https://github.com/jonatadev/ShortLinkFactory/tree/main/evals), e o placar
decide se ela fica.

<!-- --8<-- [start:roadmap] -->
```mermaid
flowchart LR
    F1["Fase 1 ✅<br/>agente dev, prova<br/>vermelho→verde, guardas"] --> M["Medição ✅<br/>evals + especificação<br/>formal em Lean"]
    M --> F2["Fase 2 🟡<br/>CI fechado e<br/>agente revisor"]
    F2 --> F3["Fase 3<br/>staging, smoke test<br/>e revert automático"]
    F3 --> F4["Fase 4<br/>demanda automática,<br/>métricas e auto-merge"]
```

## Já entregue

| Entrega | Onde |
|---------|------|
| Encurtador com 7 regras, ProblemDetail, cobertura ≥ 80% e staging com Docker | código e [README](https://github.com/jonatadev/ShortLinkFactory#readme) |
| Agente dev por label, com WIF, chave da API ou assinatura | `.github/workflows/agente-dev.yml` |
| Prova vermelho→verde, guardas, Gitleaks e proteção da `main` | `scripts/`, `.github/workflows/ci.yml` |
| Site com MkDocs Material, referência OpenAPI e diagramas com zoom | `docs/` |
| Banco de bugs com 9 casos e placar (linha de base: Sonnet 5.5, 8 de 9) | `evals/` |
| Especificação formal em Lean 4: 13 teoremas e 310 vetores de conformidade | `formal/` |
| Prompt do agente com verificação final obrigatória (diff + `mvn verify`) | `.github/agentes/dev.md` |

## Agora

- [ ] **Comparar o prompt novo com a linha de base.** A rodada
  [48314778871](https://github.com/jonatadev/ShortLinkFactory/actions/runs/48314778871) (3
  tentativas por caso) mede a verificação final do agente. Comparar o pass@1, ver se o erro do
  `p06` se repete e registrar o resultado no PR #16.
- [ ] **Linha de base justa.** Rodar o prompt antigo também com 3 tentativas por caso: com uma
  tentativa só, a variação entre rodadas esconde o efeito das mudanças.
- [ ] **Guarda contra edição acidental de testes.** No `p06`, o agente alterou um teste vizinho
  sem querer, e as guardas não pegaram, porque o número de testes não caiu. Alertar quando um
  PR de agente muda linhas de testes existentes, e não só quando apaga testes.
- [ ] **Pequenos ajustes da fábrica:**
    - tirar a label `precisa-humano` quando o agente recomeça uma issue;
    - arredondar o custo no comentário do PR;
    - adicionar uma licença ao repositório, que é público e ainda não tem uma.

## Próximo: Fase 2, fechar o ciclo

- [ ] **Agente reage ao CI.** Quando um check falha no PR do agente, ele recebe o log e tenta
  corrigir, com limite de tentativas. Medir no banco de bugs quanto isso sobe a taxa de acerto.
- [ ] **Agente revisor.** Um segundo agente revisa o PR do agente dev (escopo, testes, convenções
  do `CLAUDE.md`) e comenta. Medir com casos em que a correção passa nos testes mas está errada.
- [ ] **Comparar modelos.** Opus contra Sonnet no mesmo banco de bugs: taxa de acerto, turnos e
  custo por caso resolvido.
- [ ] **Bug conhecido para o agente:** `ẞ` (U+1E9E, eszett maiúsculo) ainda vira outro domínio
  na IDNA2003. Abrir a issue e deixar o agente corrigir.

## Depois

- [ ] **Banco de bugs maior.** Mais casos reais e de funcionalidade, e uma parte guardada só para
  validação, para o prompt não ficar ajustado demais aos casos conhecidos.
- [ ] **Evals periódicos.** Rodada semanal agendada, com o histórico do placar numa página do
  site.
- [ ] **Especificação formal mais ampla.** Modelar a Regra 3 (alias duplicado) e uma parte da
  Regra 1 (o `Location` sempre em ASCII), e gerar testes por propriedade a partir do modelo.
- [ ] **Fase 3: staging de verdade.** Runner self-hosted que faz o deploy do PR mergeado em
  staging, roda o `scripts/smoke-test.sh` e reverte sozinho se ele falhar.
- [ ] **Fase 4: fábrica autônoma.**
    - gerador de demanda (issues sintéticas por cron);
    - métricas de lead time, taxa de merge e custo por issue;
    - auto-merge opcional quando todos os checks e o agente revisor aprovam.
- [ ] **Documentação.** O MkDocs Material chega ao fim do suporte em maio de 2027. Avaliar a
  migração para o Zensical, o sucessor, antes disso.
<!-- --8<-- [end:roadmap] -->

Sugestões e prioridades mudam: abra uma issue ou um PR neste arquivo.
