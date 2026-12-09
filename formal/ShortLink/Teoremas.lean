import ShortLink.Modelo

/-!
# Teoremas sobre as regras de negócio

Cada teorema vale para **qualquer** link, instante e sequência de acessos, não só para exemplos.
Se alguém mudar o modelo e quebrar uma regra (por exemplo, trocar `≤` por `<` na expiração, como
no bug `p01` do banco de bugs), `lake build` falha neste arquivo.
-/

namespace ShortLink

/-! ## Fatos básicos sobre `resolver` -/

/-- `resolver` nunca muda a expiração nem o limite. -/
theorem resolver_mantem_config (l : Link) (t : Instante) :
    (resolver l t).2.expiraEm = l.expiraEm ∧ (resolver l t).2.limite = l.limite := by
  unfold resolver
  split
  · simp
  · split <;> simp

/-- Um acesso recusado não muda nada no link. -/
theorem recusa_nao_muda_o_link (l : Link) (t : Instante)
    (h : (resolver l t).1 ≠ .redireciona) : (resolver l t).2 = l := by
  unfold resolver at *
  by_cases h1 : l.estaExpirado t = true
  · simp [h1]
  · by_cases h2 : l.atingiuLimite = true
    · simp [h1, h2]
    · simp [h1, h2] at h

/-- O contador sobe 1 num redirecionamento e fica igual nos outros casos. -/
theorem resolver_cliques (l : Link) (t : Instante) :
    (resolver l t).2.cliques = l.cliques + (if (resolver l t).1 = .redireciona then 1 else 0) := by
  unfold resolver
  split
  · simp
  · split <;> simp

/-! ## Regra 4: expiração -/

/-- No instante exato de `expiraEm`, o link já está expirado. -/
theorem expira_no_instante_exato (l : Link) (e : Instante) (h : l.expiraEm = some e) :
    (resolver l e).1 = .expirado := by
  simp [resolver, Link.estaExpirado, h]

/-- Em qualquer instante a partir de `expiraEm`, o acesso é recusado por expiração. -/
theorem expirado_a_partir_de_expiraEm (l : Link) (e agora : Instante)
    (h : l.expiraEm = some e) (ha : e ≤ agora) : resolver l agora = (.expirado, l) := by
  simp [resolver, Link.estaExpirado, h, ha]

/-- Antes de `expiraEm`, o link não está expirado. -/
theorem nao_expira_antes (l : Link) (e agora : Instante)
    (h : l.expiraEm = some e) (ha : agora < e) : (resolver l agora).1 ≠ .expirado := by
  have hx : l.estaExpirado agora = false := by
    simp [Link.estaExpirado, h]
    omega
  unfold resolver
  rw [hx]
  simp only [Bool.false_eq_true, ite_false]
  split <;> simp

/-- A expiração tem prioridade sobre o limite: um link expirado responde "expirado" mesmo que o
limite também tenha sido atingido. -/
theorem expiracao_tem_prioridade (l : Link) (agora : Instante)
    (h : l.estaExpirado agora = true) : resolver l agora = (.expirado, l) := by
  simp [resolver, h]

/-- Depois de expirar, nenhum acesso registra clique. -/
theorem expirado_nao_registra_cliques (l : Link) (e : Instante) (ts : List Instante)
    (h : l.expiraEm = some e) (hts : ∀ t ∈ ts, e ≤ t) : (acessar l ts).cliques = [] := by
  induction ts generalizing l with
  | nil => rfl
  | cons t ts ih =>
    have ht : e ≤ t := hts t (by simp)
    have hr := expirado_a_partir_de_expiraEm l e t h ht
    simp only [acessar, hr]
    simpa using ih l h (fun x hx => hts x (by simp [hx]))

/-! ## Regra complementar: expiração no futuro -/

/-- Um link criado com `expiraEm` válido não nasce expirado. -/
theorem criado_valido_nao_nasce_expirado (e agora : Instante) (lim : Option Nat)
    (h : expiracaoValida e agora = true) :
    ({ expiraEm := some e, limite := lim, cliques := 0 } : Link).estaExpirado agora = false := by
  simp [expiracaoValida] at h
  simp [Link.estaExpirado]
  omega

/-! ## Regra 6: cada redirecionamento conta e registra um clique -/

/-- O contador final é o inicial mais o número de cliques gravados. -/
theorem contador_igual_aos_cliques_gravados (l : Link) (ts : List Instante) :
    (acessar l ts).link.cliques = l.cliques + (acessar l ts).cliques.length := by
  induction ts generalizing l with
  | nil => simp [acessar]
  | cons t ts ih =>
    simp only [acessar]
    rw [ih, resolver_cliques]
    split <;> simp <;> omega

/-- Um clique é gravado para cada redirecionamento, e só para eles. -/
theorem cliques_gravados_sao_os_redirecionamentos (l : Link) (ts : List Instante) :
    (acessar l ts).cliques.length = contarRedirecionamentos (acessar l ts).resultados := by
  induction ts generalizing l with
  | nil => simp [acessar, contarRedirecionamentos]
  | cons t ts ih =>
    simp only [acessar, contarRedirecionamentos]
    rw [← ih]
    split <;> simp <;> omega

/-! ## Regra 5: limite de cliques -/

/-- Só redireciona quem ainda está abaixo do limite. -/
theorem redireciona_abaixo_do_limite (l : Link) (n : Nat) (t : Instante)
    (hl : l.limite = some n) (hr : (resolver l t).1 = .redireciona) : l.cliques < n := by
  unfold resolver at hr
  split at hr
  · simp at hr
  · split at hr
    · simp at hr
    · rename_i h
      simp [Link.atingiuLimite, hl] at h
      exact h

/-- O contador nunca passa do limite, qualquer que seja a sequência de acessos. -/
theorem nunca_passa_do_limite (l : Link) (n : Nat) (ts : List Instante)
    (hl : l.limite = some n) (hc : l.cliques ≤ n) : (acessar l ts).link.cliques ≤ n := by
  induction ts generalizing l with
  | nil => simpa [acessar] using hc
  | cons t ts ih =>
    simp only [acessar]
    apply ih
    · rw [(resolver_mantem_config l t).2, hl]
    · rw [resolver_cliques]
      split
      · rename_i hr
        have := redireciona_abaixo_do_limite l n t hl hr
        omega
      · omega

/-- Sem expiração, um link com limite `n` e `c` cliques redireciona exatamente
`min (n - c) k` vezes em `k` acessos: o último clique permitido funciona e o seguinte não. -/
theorem redirecionamentos_com_limite (l : Link) (n : Nat) (ts : List Instante)
    (he : l.expiraEm = none) (hl : l.limite = some n) (hc : l.cliques ≤ n) :
    contarRedirecionamentos (acessar l ts).resultados = min (n - l.cliques) ts.length := by
  induction ts generalizing l with
  | nil => simp [acessar, contarRedirecionamentos]
  | cons t ts ih =>
    simp only [acessar, contarRedirecionamentos, List.length_cons]
    by_cases hlt : l.cliques < n
    · have hr : resolver l t = (.redireciona, { l with cliques := l.cliques + 1 }) := by
        simp [resolver, Link.estaExpirado, Link.atingiuLimite, he, hl]
        omega
      rw [hr]
      simp only [ite_true]
      rw [ih { l with cliques := l.cliques + 1 } he hl (by simp; omega)]
      simp
      omega
    · have hr : resolver l t = (.limiteAtingido, l) := by
        simp [resolver, Link.estaExpirado, Link.atingiuLimite, he, hl]
        omega
      rw [hr]
      simp only [reduceCtorEq, ite_false]
      rw [ih l he hl hc]
      omega

/-- Caso do dia a dia: um link novo com limite `n` aceita `n` cliques em `n` acessos e recusa
todos os seguintes. -/
theorem link_novo_aceita_exatamente_n (n : Nat) (ts : List Instante) (hk : n ≤ ts.length) :
    contarRedirecionamentos
      (acessar { expiraEm := none, limite := some n, cliques := 0 } ts).resultados = n := by
  rw [redirecionamentos_com_limite _ n ts rfl rfl (Nat.zero_le n)]
  simp
  omega

/-! ## Regra 7: estatísticas por dia em São Paulo -/

/-- O dia muda às 03:00 UTC (meia-noite em São Paulo), não à meia-noite UTC. -/
theorem virada_do_dia (d : Nat) (hd : 1 ≤ d) :
    diaEmSaoPaulo (d * msPorDia + tresHoras) = d ∧
    diaEmSaoPaulo (d * msPorDia + tresHoras - 1) = d - 1 := by
  simp only [diaEmSaoPaulo, msPorDia, tresHoras]
  omega

theorem total_inserir (d : Nat) (g : List (Nat × Nat)) : total (inserir d g) = total g + 1 := by
  induction g with
  | nil => simp [inserir, total]
  | cons x r ih =>
    obtain ⟨d', c⟩ := x
    simp only [inserir]
    split
    · simp [total]; omega
    · split
      · simp [total]; omega
      · simp [total, ih]; omega

/-- Nenhum clique se perde nem é contado duas vezes: a soma dos cliques por dia é o total. -/
theorem soma_por_dia_igual_ao_total (ts : List Instante) :
    total (agruparPorDia ts) = ts.length := by
  induction ts with
  | nil => rfl
  | cons t ts ih =>
    simp only [agruparPorDia, List.foldr_cons] at *
    rw [total_inserir, ih]
    simp

/-! ## Regra 2: aliases reservados -/

theorem minuscula_idempotente (c : Nat) : minuscula (minuscula c) = minuscula c := by
  unfold minuscula
  by_cases h : 65 ≤ c ∧ c ≤ 90
  · have : ¬(65 ≤ c + 32 ∧ c + 32 ≤ 90) := by omega
    simp only [h, this, and_self, ite_true, ite_false]
  · simp only [h, ite_false]

/-- Reservado não depende de maiúsculas: "API", "Api" e "api" dão a mesma resposta. -/
theorem reservado_ignora_maiusculas (a : List Nat) :
    aliasReservado (a.map minuscula) = aliasReservado a := by
  simp [aliasReservado, List.map_map, Function.comp_def, minuscula_idempotente]

theorem api_maiusculo_e_reservado : aliasReservado (codigos "API") = true := by decide

theorem apis_nao_e_reservado : aliasReservado (codigos "apis") = false := by decide

end ShortLink
