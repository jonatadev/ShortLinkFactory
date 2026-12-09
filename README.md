# ShortLinkFactory

📖 **Documentação:** https://jonatadev.github.io/ShortLinkFactory/

<!-- --8<-- [start:visao-geral] -->
Encurtador de URLs em Spring Boot que serve de **base para simular uma fábrica de software
com agentes de IA**. O encurtador é propositalmente simples: o que importa é ter regras de
negócio claras e uma suíte de testes confiável, porque são os testes que dizem à fábrica se
uma correção funcionou.

```
issue → agente abre PR → CI (mvn verify) + revisão → deploy em staging local → smoke test
```
<!-- --8<-- [end:visao-geral] -->

## Stack

- Java 21, Spring Boot 3.5, Maven
- Spring Web, Validation, Data JPA, Actuator
- PostgreSQL 16 (staging via docker compose) e H2 (testes)
- JUnit 5, Mockito, MockMvc, AssertJ, JaCoCo

## Regras de negócio

<!-- --8<-- [start:regras] -->
| # | Regra | Resultado |
|---|-------|-----------|
| 1 | A URL original precisa ser absoluta, ter host e usar `http://` ou `https://` (até 2048 caracteres); hosts com `ß`, `ς`, U+200C ou U+200D são recusados (IDNA2003 trocaria o domínio) | `400` se inválida |
| 2 | O código é gerado automaticamente (6 caracteres base62) **ou** informado como alias (3 a 20 caracteres: letras, números e hífen). `api`, `actuator` e `error` são reservados | `400` se o alias for inválido |
| 3 | Alias duplicado é rejeitado | `409 Conflict` |
| 4 | Link expirado (agora ≥ `expiraEm`) não redireciona | `410 Gone` |
| 5 | Link que atingiu o limite de cliques não redireciona | `410 Gone` |
| 6 | Cada redirecionamento bem-sucedido incrementa o contador e registra o clique | — |
| 7 | As estatísticas mostram o total de cliques e os cliques por dia no fuso `America/Sao_Paulo` | — |

Regras complementares: `limiteCliques`, quando informado, deve ser ≥ 1, e `expiraEm`, quando
informado, deve estar no futuro (`400`). Se o link estiver expirado **e** sem cliques
disponíveis, prevalece o erro de expiração.

As regras 2, 4, 5, 6 e 7 têm **especificação formal em Lean 4**, com teoremas provados e um teste
de conformidade que obriga o Java a seguir o modelo: veja [`formal/`](https://github.com/jonatadev/ShortLinkFactory/tree/main/formal).
<!-- --8<-- [end:regras] -->

## Endpoints

<!-- --8<-- [start:endpoints] -->
| Método | Caminho | Resposta |
|--------|---------|----------|
| `POST` | `/api/links` | `201` + `Location` + corpo com `codigo` e `urlCurta` |
| `GET` | `/{codigo}` | `302` para a URL original |
| `GET` | `/api/links/{codigo}/stats` | `200` com as estatísticas |
| `GET` | `/api/openapi` | `200` com a especificação OpenAPI 3.1 |
| `GET` | `/actuator/health` | `200` `{"status":"UP"}` |

Os erros seguem o padrão RFC 9457 (`application/problem+json`):

```json
{
  "type": "urn:shortlinkfactory:erro:alias-duplicado",
  "title": "Alias já existe",
  "status": 409,
  "detail": "O alias \"promo\" já está em uso.",
  "instance": "/api/links"
}
```

### Exemplos

```bash
# criar
curl -i -X POST localhost:8080/api/links \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com","alias":"promo","expiraEm":"2027-01-01T00:00:00Z","limiteCliques":100}'

# redirecionar
curl -i localhost:8080/promo

# estatísticas
curl localhost:8080/api/links/promo/stats
# {"codigo":"promo","urlOriginal":"https://example.com","criadoEm":"...","expiraEm":"...",
#  "limiteCliques":100,"totalCliques":1,"cliquesPorDia":[{"data":"2026-12-08","cliques":1}]}
```
<!-- --8<-- [end:endpoints] -->

## Como rodar

<!-- --8<-- [start:executar] -->
Pré-requisitos: JDK 21+, Maven 3.9+ e Docker.

```bash
mvn verify                      # compila, roda todos os testes e checa a cobertura
docker compose up -d --build    # sobe app + PostgreSQL em http://localhost:8080
scripts/smoke-test.sh           # verificação pós-deploy (sobe o compose se necessário)
scripts/smoke-test.sh --down    # idem, e derruba o ambiente ao final
docker compose down -v          # derruba o staging e apaga os dados
```

Para rodar a aplicação fora do Docker, aponte para um PostgreSQL com as variáveis `DB_URL`,
`DB_USER` e `DB_PASSWORD` e rode `mvn spring-boot:run`. A URL curta usa `APP_BASE_URL`
(padrão `http://localhost:8080`). No smoke test e no compose, a porta pode ser trocada com
`APP_PORT`.

## Estrutura

```
src/main/java/com/jonatas/shortlinkfactory/
├── config/       Clock injetável
├── domain/       entidades ShortLink e Clique
├── dto/          records de entrada e saída
├── repository/   Spring Data JPA
├── service/      regras de negócio e exceções
└── web/          controllers e @RestControllerAdvice
```

## Testes e qualidade

- **Unitários** (`ShortLinkServiceTest`): cobrem todas as regras e seus casos de borda,
  com repositórios mockados e `Clock.fixed`.
- **Integração** (`LinkApiIntegrationTest`): exercitam os endpoints com MockMvc, H2 e um
  relógio controlável (`RelogioDeTeste`) para simular a passagem do tempo.
- **Cobertura**: o JaCoCo faz o `mvn verify` falhar se os pacotes `service` ou `domain`
  ficarem abaixo de 80% de linhas ou branches. Relatório em `target/site/jacoco/index.html`.
- **CI**: `.github/workflows/ci.yml` roda `mvn verify` em todo push e PR.
- **Smoke test**: `scripts/smoke-test.sh` valida o staging de ponta a ponta.
<!-- --8<-- [end:executar] -->

## Fábrica de software

Como a fábrica funciona, as fases e a configuração estão em [docs/fabrica.md](docs/fabrica.md).
Resumo: uma issue com a label `agente:pronto` aciona um agente que escreve a correção e o teste
e abre um PR. O CI aceita o PR só se `mvn verify` passar, se as **guardas** não detectarem
atalhos e se a **prova vermelho→verde** mostrar que o teste novo falhava sem a correção.

> Seção a ser preenchida com as métricas da simulação (issues abertas, PRs gerados,
> taxa de aprovação no CI, retrabalho, tempo de issue até staging etc.).

<!-- métricas da fábrica aqui -->
