# Profiling

Kit para investigar desempenho e memória (CPU, alocação, GC, memory leaks, N+1 no JPA)
de forma manual, sobre o staging local. Nada disso entra no jar nem na imagem de produção.

| Arquivo | O que faz |
|---|---|
| `docker-compose.profiling.yml` | Sobreposição do staging: imagem com JDK completo, JFR contínuo, JMX e heap dump em OOM |
| `profiling/Dockerfile` | Mesmo build do `Dockerfile` da raiz, com `eclipse-temurin:21-jdk` (tem `jcmd`) no runtime |
| `profiling/application-profiling.yml` | Profile `profiling`: Actuator com `metrics`, `heapdump`, `threaddump` e estatísticas do Hibernate |
| `profiling/carga.js` | Carga com [k6](https://k6.io): 80% redirecionamentos, 15% criações, 5% estatísticas |

!!! danger "Só para uso local"
    O profile expõe `/actuator/heapdump` (toda a memória da JVM, credenciais incluídas) e JMX
    sem autenticação. A porta JMX fica presa em `127.0.0.1`, mas a 8080 não: não rode isso
    em máquina exposta.

## Ferramentas

Todas gratuitas:

- **JDK Mission Control (JMC)**: abre as gravações `.jfr` (CPU, alocações, GC, locks, I/O)
  e também se conecta ao vivo por JMX.
- **VisualVM**: monitoramento ao vivo (heap, threads, sampler de CPU e memória) por JMX.
- **Eclipse MAT**: analisa heap dumps (`.hprof`). O relatório *Leak Suspects* aponta o que
  retém memória.
- **k6**: gera a carga. Roda pelo Docker, sem instalar nada.

## 1. Subir o staging em modo profiling

```bash
docker compose -f docker-compose.yml -f docker-compose.profiling.yml up -d --build --wait
```

A aplicação sobe em `http://localhost:8080` com o profile `profiling` ativo e uma gravação
JFR contínua (`continuo`) que guarda os últimos 30 minutos.

## 2. Gerar carga

```bash
docker run --rm --network shortlinkfactory-staging_default \
  -v "$(pwd)/profiling:/scripts:ro" -e BASE_URL=http://app:8080 \
  grafana/k6 run /scripts/carga.js
```

No PowerShell, troque `$(pwd)` por `${PWD}` e as quebras `\` por `` ` ``. Variáveis aceitas
(`-e NOME=valor`): `VUS` (padrão 20), `DURACAO` da fase constante (padrão `3m`) e `LINKS`
criados no setup (padrão 200). Os limites (`thresholds`) fazem o k6 sair com erro se mais de
1% das requisições falhar ou se o p95 dos redirecionamentos passar de 200 ms.

## 3. Gravação JFR (CPU, alocação, GC, locks)

Durante ou logo depois da carga:

```bash
docker compose exec app jcmd 1 JFR.dump name=continuo filename=/profiling-saida/app.jfr
docker compose cp app:/profiling-saida profiling/saida
```

No Git Bash, prefixe com `MSYS_NO_PATHCONV=1` para o caminho do container não ser convertido.
Abra `profiling/saida/app.jfr` no JMC. Comece pelo *Automated Analysis* e depois veja
*Method Profiling* (CPU), *Memory* / *Allocations* (quem aloca) e *Garbage Collections*.
O comando `jfr summary profiling/saida/app.jfr` confere a gravação pelo terminal.

## 4. Memory leak: heap dumps

Um vazamento aparece como heap que **não volta ao patamar anterior depois do GC**, mesmo com
a carga parada. Para achar o culpado, compare dois dumps:

```bash
docker compose exec app jcmd 1 GC.heap_dump /profiling-saida/heap1.hprof
# rode a carga de novo por alguns minutos
docker compose exec app jcmd 1 GC.heap_dump /profiling-saida/heap2.hprof
docker compose cp app:/profiling-saida profiling/saida
```

Também dá para baixar pelo Actuator: `curl -o profiling/saida/heap.hprof http://localhost:8080/actuator/heapdump`.

No Eclipse MAT, abra o segundo dump, rode *Leak Suspects* e compare os *Histograms* dos dois
(classes cuja contagem de instâncias só cresce). Suspeitos comuns em Spring/JPA: coleções
estáticas, caches sem limite, `ThreadLocal` não limpo e listeners registrados e nunca removidos.
Se a JVM morrer por `OutOfMemoryError`, o dump é gravado sozinho em `/profiling-saida`.

## 5. Monitorar ao vivo (VisualVM / JMC)

Conecte em `localhost:9010` (JMX, sem autenticação nem SSL). No VisualVM: *File → Add JMX
Connection*. No JMC: *File → Connect* e escolha a JVM em `localhost:9010`. O JMC também inicia e
grava JFR pela conexão.

Sem interface gráfica, o Actuator mostra as métricas:

```bash
curl http://localhost:8080/actuator/metrics/jvm.memory.used?tag=area:heap
curl http://localhost:8080/actuator/metrics/jvm.gc.pause
curl http://localhost:8080/actuator/metrics/hikaricp.connections.pending
curl http://localhost:8080/actuator/threaddump
```

## 6. Queries do Hibernate (N+1)

Com o profile ativo, cada sessão do Hibernate escreve um resumo (*Session Metrics*) no log:

```bash
docker compose logs app | grep -A3 "Session Metrics"
```

Uma requisição simples com dezenas de `JDBC statements` é sinal de N+1.

## 7. Derrubar

```bash
docker compose -f docker-compose.yml -f docker-compose.profiling.yml down -v
```

Os arquivos em `profiling/saida/` ficam fora do Git (`.gitignore`).

## Armadilhas já resolvidas no kit

- **Imagem Alpine**: no `eclipse-temurin:21-jdk-alpine` o `jcmd JFR.dump` falha sempre com
  *Unexpected error during I/O operation*. Por isso a imagem de profiling usa a base Ubuntu.
  Na imagem de produção (`21-jre-alpine`, sem `jcmd`) também não há como gravar JFR sob demanda.
- **`JAVA_TOOL_OPTIONS`**: o próprio `jcmd` é uma JVM, leria as opções e tentaria abrir a
  porta JMX de novo. **`JDK_JAVA_OPTIONS`**: no Alpine o launcher aplica as opções duas vezes
  (duas gravações JFR com o mesmo nome). As opções vão na variável `OPCOES_JVM_PROFILING`,
  aplicada pelo `ENTRYPOINT` de `profiling/Dockerfile`.
- **`/actuator/heapdump` com 404**: desde o Spring Boot 3.4 o endpoint vem com acesso `none`
  mesmo se exposto. O profile define `management.endpoint.heapdump.access: unrestricted`.
