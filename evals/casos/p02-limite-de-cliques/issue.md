# Limite de cliques permite um clique a mais

Um link criado com `"limiteCliques": 3` redireciona 4 vezes. Só o quinto acesso recebe `410`.

## Esperado

Com `limiteCliques` = N, os N primeiros acessos redirecionam (`302`) e o acesso N+1 responde `410`
(`link-indisponivel`). As estatísticas mostram exatamente N cliques.
