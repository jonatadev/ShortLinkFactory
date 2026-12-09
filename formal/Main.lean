import ShortLink.Modelo

/-!
# Gerador dos vetores de conformidade

`lake exe vetores` roda o modelo (`ShortLink/Modelo.lean`) sobre entradas pseudoaleatórias com
semente fixa e imprime o JSON lido pelo `ConformidadeLeanTest` (Java). As entradas se concentram
nas bordas: acessos no instante exato da expiração (e 1 ms antes ou depois), o último clique
permitido, cliques às 03:00 UTC (meia-noite em São Paulo) e aliases reservados em maiúsculas.

O JSON fica versionado em `src/test/resources/conformidade/vetores.json`; o CI regenera e falha
se ele divergir do modelo.
-/

open ShortLink

/-! ## Gerador pseudoaleatório com semente fixa (LCG) -/

abbrev Gen := StateM Nat

/-- Um número em `[0, n)`. -/
def rand (n : Nat) : Gen Nat :=
  modifyGet fun s =>
    let s' := (s * 1103515245 + 12345) % 2147483648
    ((s' / 65536) % n, s')

/-! ## JSON mínimo -/

def jStr (s : String) : String := "\"" ++ s ++ "\""
def jOpt : Option Nat → String
  | none => "null"
  | some n => toString n
def jArr (xs : List String) : String := "[" ++ ", ".intercalate xs ++ "]"
def jNats (xs : List Nat) : String := jArr (xs.map toString)
def jObj (kvs : List (String × String)) : String :=
  "{" ++ ", ".intercalate (kvs.map fun (k, v) => jStr k ++ ": " ++ v) ++ "}"
def jRes : Resultado → String
  | .redireciona => jStr "redireciona"
  | .expirado => jStr "expirado"
  | .limiteAtingido => jStr "limiteAtingido"
def jBool (b : Bool) : String := if b then "true" else "false"

/-! ## Entradas -/

/-- 2026-03-10T00:00:00Z. -/
def base : Instante := 1773100800000
def hora : Nat := 3600000

/-- De 0 a 6 acessos em ordem, às vezes no mesmo milissegundo. -/
def gerarAcessos : Gen (List Instante) := do
  let k ← rand 7
  let mut t := base + (← rand 24) * hora
  let mut ts : Array Instante := #[]
  for _ in [0:k] do
    t := t + (← rand 3) * hora + (← rand 2)
    ts := ts.push t
  return ts.toList

/-- Sem expiração, expiração distante, ou no instante de um dos acessos (exato, ±1 ms). -/
def gerarExpiracao (ts : List Instante) : Gen (Option Instante) := do
  let tipo ← rand 5
  if tipo == 0 then return none
  if tipo == 1 || ts.isEmpty then return some (base + 30 * 24 * hora)
  let t := ts.getD (← rand ts.length) 0
  let ajuste ← rand 3
  return some (if ajuste == 0 then t else if ajuste == 1 then t + 1 else t - 1)

/-- Sem limite, ou limite de 1 a 4 cliques. -/
def gerarLimite : Gen (Option Nat) := do
  let n ← rand 5
  return if n == 0 then none else some n

def vetorDeRedirecionamento : Gen String := do
  let acessos ← gerarAcessos
  let expiraEm ← gerarExpiracao acessos
  let limite ← gerarLimite
  let s := acessar { expiraEm, limite, cliques := 0 } acessos
  return jObj [("expiraEm", jOpt expiraEm), ("limite", jOpt limite),
    ("acessos", jNats acessos), ("resultados", jArr (s.resultados.map jRes)),
    ("totalCliques", toString s.link.cliques), ("instantesDosCliques", jNats s.cliques)]

/-- Cliques em três dias seguidos, muitos deles colados na virada do dia em São Paulo. -/
def vetorDeEstatisticas : Gen String := do
  let k ← rand 8
  let dia0 := base + (← rand 3) * msPorDia
  let mut ts : Array Instante := #[]
  for _ in [0:k] do
    let d ← rand 3
    let borda ← rand 4
    let deslocamento ←
      if borda == 0 then pure tresHoras
      else if borda == 1 then pure (tresHoras - 1)
      else do pure ((← rand 24) * hora + (← rand hora))
    ts := ts.push (dia0 + d * msPorDia + deslocamento)
  let cliques := (ts.qsort (· < ·)).toList
  let porDia := (agruparPorDia cliques).map fun (d, c) =>
    jObj [("dia", toString d), ("cliques", toString c)]
  return jObj [("cliques", jNats cliques), ("porDia", jArr porDia)]

/-- Aliases com formato válido (Regra 2): reservados em várias caixas e parecidos que não são. -/
def aliases : List String :=
  ["api", "API", "Api", "aPI", "actuator", "ACTUATOR", "Actuator", "error", "ERROR", "Error",
   "apis", "errors", "actuators", "abc", "xyz-1", "ap1", "my-api", "err-or", "API-2", "erro"]

def vetorDeAlias (a : String) : String :=
  jObj [("alias", jStr a), ("reservado", jBool (aliasReservado (codigos a)))]

/-- `expiraEm` em relação ao instante da criação: no passado, no presente e no futuro. -/
def vetorDeCriacao : Gen String := do
  let agora := base + (← rand 24) * hora + (← rand hora)
  let deltas : List Int := [-(hora : Int), -1, 0, 1, hora]
  let expiraEm := (agora + deltas.getD (← rand deltas.length) 0).toNat
  return jObj [("agora", toString agora), ("expiraEm", toString expiraEm),
    ("valida", jBool (expiracaoValida expiraEm agora))]

def repetir (n : Nat) (g : Gen String) : Gen (List String) := do
  let mut xs : Array String := #[]
  for _ in [0:n] do
    xs := xs.push (← g)
  return xs.toList

def secao (nome : String) (itens : List String) : String :=
  "  " ++ jStr nome ++ ": [\n    " ++ ",\n    ".intercalate itens ++ "\n  ]"

def gerar : Gen String := do
  let redirecionamentos ← repetir 200 vetorDeRedirecionamento
  let estatisticas ← repetir 60 vetorDeEstatisticas
  let criacao ← repetir 30 vetorDeCriacao
  return "{\n" ++ ",\n".intercalate
    [ "  \"gerado\": \"lake exe vetores (formal/Main.lean); não edite à mão\"",
      secao "redirecionamentos" redirecionamentos,
      secao "estatisticas" estatisticas,
      secao "aliases" (aliases.map vetorDeAlias),
      secao "criacao" criacao ] ++ "\n}"

def main : IO Unit := do
  let (json, _) := gerar.run 20260310
  IO.println json
