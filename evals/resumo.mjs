// Resume uma rodada de evals (arquivo .jsonl gerado por evals/rodar.sh) em Markdown.
// Uso: node evals/resumo.mjs evals/resultados/<rotulo>.jsonl
import { readFileSync } from "node:fs";
import { basename } from "node:path";

const arquivo = process.argv[2];
const linhas = readFileSync(arquivo, "utf8").split("\n").filter(Boolean).map((l) => JSON.parse(l));
if (linhas.length === 0) {
  console.log("Nenhum resultado.");
  process.exit(0);
}

const porCaso = new Map();
for (const r of linhas) {
  if (!porCaso.has(r.caso)) porCaso.set(r.caso, []);
  porCaso.get(r.caso).push(r);
}

const pct = (a, b) => (b === 0 ? "—" : `${Math.round((100 * a) / b)}%`);
const usd = (v) => (v == null ? "—" : `US$ ${v.toFixed(2)}`);
const media = (vs) => (vs.length === 0 ? null : vs.reduce((a, b) => a + b, 0) / vs.length);
const soma = (vs) => vs.reduce((a, b) => a + (b ?? 0), 0);

const casos = [...porCaso.keys()];
const k = Math.max(...linhas.map((r) => r.tentativa));
const pass1 = casos.filter((c) => porCaso.get(c).find((r) => r.tentativa === 1)?.resolvido).length;
const passK = casos.filter((c) => porCaso.get(c).some((r) => r.resolvido)).length;
const resolvidas = linhas.filter((r) => r.resolvido);
const custoTotal = soma(linhas.map((r) => r.custo_usd));

const out = [];
out.push(`## Evals: ${basename(arquivo, ".jsonl")}`);
out.push("");
out.push(`Modelo: \`${linhas[0].modelo}\` · ${casos.length} casos · ${linhas.length} tentativas`);
out.push("");
out.push("| Métrica | Valor |");
out.push("|---|---|");
out.push(`| pass@1 | ${pass1}/${casos.length} (${pct(pass1, casos.length)}) |`);
if (k > 1) out.push(`| pass@${k} | ${passK}/${casos.length} (${pct(passK, casos.length)}) |`);
out.push(`| Tentativas resolvidas | ${resolvidas.length}/${linhas.length} (${pct(resolvidas.length, linhas.length)}) |`);
out.push(`| Custo total (estimado) | ${usd(custoTotal)} |`);
out.push(`| Custo por tentativa resolvida | ${resolvidas.length ? usd(custoTotal / resolvidas.length) : "—"} |`);
out.push(`| Turnos (média) | ${(media(linhas.map((r) => r.turnos).filter((v) => v != null)) ?? 0).toFixed(1)} |`);
out.push(`| Duração (média) | ${Math.round(media(linhas.map((r) => r.duracao_s)))} s |`);
out.push("");
out.push("| Caso | Resolvido | Ocultos | Suíte | Guardas | Turnos | Custo | Arquivos alterados |");
out.push("|---|:-:|:-:|:-:|:-:|--:|--:|---|");
const icone = (v) => (v ? "✅" : "❌");
for (const c of casos) {
  for (const r of porCaso.get(c)) {
    const nome = k > 1 ? `${c} (t${r.tentativa})` : c;
    const obs = r.erro_claude ? " ⚠️ erro do Claude" : r.desistiu ? " ⚠️ desistiu" : "";
    out.push(
      `| \`${nome}\`${obs} | ${icone(r.resolvido)} | ${icone(r.ocultos_ok)} | ${icone(r.suite_ok)} | ` +
        `${icone(r.guardas_ok)} | ${r.turnos ?? "—"} | ${usd(r.custo_usd)} | ${r.arquivos.length} (+${r.linhas_mais} −${r.linhas_menos}) |`,
    );
  }
}
console.log(out.join("\n"));
