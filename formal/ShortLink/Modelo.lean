/-!
# Modelo das regras de negócio

Espelho, em Lean, do que o `ShortLink` e o `ShortLinkService` fazem. Cada definição cita o método
Java correspondente. Os teoremas sobre este modelo ficam em `ShortLink/Teoremas.lean`, e o
`ConformidadeLeanTest` confere que o Java dá as mesmas respostas que este modelo
(`lake exe vetores`).

Simplificações (de propósito):
- instantes são milissegundos desde 1970 em UTC (`Instant.toEpochMilli`);
- o fuso `America/Sao_Paulo` é modelado como UTC−3 fixo, o que vale desde 2019, quando o
  horário de verão acabou;
- aliases são listas de códigos de caractere. O formato da Regra 2 (`[A-Za-z0-9-]`) só admite
  ASCII, então a minúscula ASCII é a mesma do `toLowerCase(Locale.ROOT)`.
-/

namespace ShortLink

/-- Milissegundos desde 1970-01-01T00:00:00Z, como `Instant.toEpochMilli()`. -/
abbrev Instante := Nat

/-- O estado de um link que importa para o redirecionamento. -/
structure Link where
  /-- Regra 4: a partir deste instante (inclusive) o link está expirado. -/
  expiraEm : Option Instante
  /-- Regra 5: número máximo de redirecionamentos. -/
  limite : Option Nat
  /-- Regra 6: total de cliques registrados. -/
  cliques : Nat
  deriving Repr, DecidableEq

/-- Resposta de um acesso: 302, ou 410 por expiração, ou 410 por limite. -/
inductive Resultado where
  | redireciona
  | expirado
  | limiteAtingido
  deriving Repr, DecidableEq

/-- Regra 4 (`ShortLink.estaExpirado`): expirado quando `agora ≥ expiraEm`. -/
def Link.estaExpirado (l : Link) (agora : Instante) : Bool :=
  match l.expiraEm with
  | none => false
  | some e => decide (e ≤ agora)

/-- Regra 5 (`ShortLink.atingiuLimiteDeCliques`): `cliques ≥ limite`. -/
def Link.atingiuLimite (l : Link) : Bool :=
  match l.limite with
  | none => false
  | some n => decide (n ≤ l.cliques)

/-- Regras 4, 5 e 6 (`ShortLinkService.resolverParaRedirecionamento`): primeiro a expiração,
depois o limite; só um redirecionamento conta clique. -/
def resolver (l : Link) (agora : Instante) : Resultado × Link :=
  if l.estaExpirado agora then (.expirado, l)
  else if l.atingiuLimite then (.limiteAtingido, l)
  else (.redireciona, { l with cliques := l.cliques + 1 })

/-- O que sobra depois de uma sequência de acessos. -/
structure Saida where
  /-- A resposta de cada acesso, na ordem. -/
  resultados : List Resultado
  /-- O link no fim. -/
  link : Link
  /-- Instantes dos cliques gravados (`cliqueRepository.save`), na ordem. -/
  cliques : List Instante

/-- Acessa o link em cada instante da lista, em ordem. -/
def acessar (l : Link) : List Instante → Saida
  | [] => { resultados := [], link := l, cliques := [] }
  | t :: ts =>
    let p := resolver l t
    let s := acessar p.2 ts
    { resultados := p.1 :: s.resultados
      link := s.link
      cliques := if p.1 = .redireciona then t :: s.cliques else s.cliques }

/-- Quantos acessos redirecionaram. -/
def contarRedirecionamentos : List Resultado → Nat
  | [] => 0
  | r :: rs => (if r = .redireciona then 1 else 0) + contarRedirecionamentos rs

/-- Regra complementar (`ShortLinkService.validarExpiracao`): na criação, `expiraEm` precisa
estar no futuro. -/
def expiracaoValida (expiraEm agora : Instante) : Bool :=
  decide (agora < expiraEm)

/-! ## Regra 7: cliques por dia no fuso de São Paulo -/

def msPorDia : Nat := 86400000
def tresHoras : Nat := 10800000

/-- Dia (contado desde 1970-01-01, como `LocalDate.toEpochDay`) do instante em São Paulo. -/
def diaEmSaoPaulo (t : Instante) : Nat :=
  (t - tresHoras) / msPorDia

/-- Soma um clique ao dia `d` numa lista de `(dia, cliques)` em ordem crescente de dia. -/
def inserir (d : Nat) : List (Nat × Nat) → List (Nat × Nat)
  | [] => [(d, 1)]
  | (d', c) :: r =>
    if d = d' then (d', c + 1) :: r
    else if d < d' then (d, 1) :: (d', c) :: r
    else (d', c) :: inserir d r

/-- `ShortLinkService.estatisticas`: cliques agrupados por dia em São Paulo, em ordem de dia. -/
def agruparPorDia (ts : List Instante) : List (Nat × Nat) :=
  ts.foldr (fun t acc => inserir (diaEmSaoPaulo t) acc) []

/-- Soma das contagens de um agrupamento. -/
def total : List (Nat × Nat) → Nat
  | [] => 0
  | (_, c) :: r => c + total r

/-! ## Regra 2: aliases reservados, sem diferenciar maiúsculas -/

/-- Minúscula ASCII sobre o código do caractere ('A'..'Z' ↦ 'a'..'z'). -/
def minuscula (c : Nat) : Nat :=
  if 65 ≤ c ∧ c ≤ 90 then c + 32 else c

/-- `ShortLinkService.ALIASES_RESERVADOS`: "api", "actuator" e "error", em códigos de caractere. -/
def reservados : List (List Nat) :=
  [[97, 112, 105],
   [97, 99, 116, 117, 97, 116, 111, 114],
   [101, 114, 114, 111, 114]]

/-- Converte um texto em códigos de caractere. -/
def codigos (s : String) : List Nat :=
  s.toList.map Char.toNat

#guard reservados = ["api", "actuator", "error"].map codigos

/-- `ShortLinkService.reservarAlias`: reservado se a versão em minúsculas estiver na lista. -/
def aliasReservado (a : List Nat) : Bool :=
  reservados.contains (a.map minuscula)

end ShortLink
