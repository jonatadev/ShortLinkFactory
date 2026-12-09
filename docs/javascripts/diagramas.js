// Diagramas Mermaid com zoom, arrastar e tela cheia.
//
// O Material desenha o Mermaid dentro de um shadow DOM fechado, sem zoom. Aqui os blocos
// ```mermaid viram <div class="diagrama"> (veja custom_fences no mkdocs.yml) e este módulo os
// desenha no DOM da página, com uma barra de ferramentas:
//   - botões de zoom, de ajuste e de tela cheia;
//   - Ctrl/⌘ + roda (ou pinça no trackpad) para zoom; arrastar para mover;
//   - duplo clique abre em tela cheia, onde a roda sozinha já dá zoom; Esc fecha.
// Os diagramas são redesenhados quando o tema claro/escuro muda.
import mermaid from "https://cdn.jsdelivr.net/npm/mermaid@11.17.2/dist/mermaid.esm.min.mjs";

const ICONES = {
  mais: '<path d="M12 5v14M5 12h14"/>',
  menos: '<path d="M5 12h14"/>',
  ajustar: '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/><rect x="9" y="9" width="6" height="6" rx="1"/>',
  telaCheia: '<path d="M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5"/>',
  fechar: '<path d="M6 6l12 12M18 6L6 18"/>',
};

let sequencia = 0;
const temaEscuro = () => document.body.getAttribute("data-md-color-scheme") === "slate";

function configurar() {
  mermaid.initialize({
    startOnLoad: false,
    securityLevel: "strict",
    theme: temaEscuro() ? "dark" : "default",
    fontFamily: "var(--md-text-font-family, Roboto, sans-serif)",
    flowchart: { curve: "basis", padding: 12 },
    sequence: { mirrorActors: false },
  });
}

function elemento(tag, classe, atributos = {}) {
  const el = document.createElement(tag);
  if (classe) el.className = classe;
  for (const [k, v] of Object.entries(atributos)) el.setAttribute(k, v);
  return el;
}

function botao(icone, rotulo, acao) {
  const b = elemento("button", "diagrama__botao", { type: "button", title: rotulo, "aria-label": rotulo });
  b.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true">${ICONES[icone]}</svg>`;
  b.addEventListener("click", (e) => {
    e.stopPropagation();
    acao();
  });
  return b;
}

async function renderizar(fonte) {
  const { svg } = await mermaid.render(`diagrama-${++sequencia}`, fonte);
  return svg;
}

/** Zoom e arraste sobre o SVG dentro de `palco`. Com `rodaLivre`, a roda sozinha dá zoom. */
function ativarZoom(palco, { rodaLivre }) {
  const svg = palco.querySelector("svg");
  let escala = 1, x = 0, y = 0, arraste = null;

  const aplicar = () => {
    svg.style.transform = `translate(${x}px, ${y}px) scale(${escala})`;
    palco.classList.toggle("diagrama__palco--movido", escala !== 1 || x !== 0 || y !== 0);
  };
  const zoomEm = (fator, cx, cy) => {
    const nova = Math.min(10, Math.max(0.25, escala * fator));
    x = cx - (cx - x) * (nova / escala);
    y = cy - (cy - y) * (nova / escala);
    escala = nova;
    aplicar();
  };
  const zoomNoCentro = (fator) => {
    const r = palco.getBoundingClientRect();
    zoomEm(fator, r.width / 2, r.height / 2);
  };

  palco.addEventListener("wheel", (e) => {
    if (!rodaLivre && !(e.ctrlKey || e.metaKey)) return;
    e.preventDefault();
    const r = palco.getBoundingClientRect();
    zoomEm(Math.exp(-e.deltaY * 0.0015), e.clientX - r.left, e.clientY - r.top);
  }, { passive: false });

  palco.addEventListener("pointerdown", (e) => {
    if (e.button !== 0 || e.pointerType === "touch" && !rodaLivre) return;
    arraste = { px: e.clientX - x, py: e.clientY - y };
    palco.setPointerCapture(e.pointerId);
    palco.classList.add("diagrama__palco--arrastando");
  });
  palco.addEventListener("pointermove", (e) => {
    if (!arraste) return;
    x = e.clientX - arraste.px;
    y = e.clientY - arraste.py;
    aplicar();
  });
  const soltar = () => {
    arraste = null;
    palco.classList.remove("diagrama__palco--arrastando");
  };
  palco.addEventListener("pointerup", soltar);
  palco.addEventListener("pointercancel", soltar);

  return {
    mais: () => zoomNoCentro(1.25),
    menos: () => zoomNoCentro(1 / 1.25),
    ajustar: () => { escala = 1; x = 0; y = 0; aplicar(); },
  };
}

function barraDeFerramentas(zoom, extras = []) {
  const barra = elemento("div", "diagrama__barra");
  barra.append(
    botao("mais", "Aproximar", zoom.mais),
    botao("menos", "Afastar", zoom.menos),
    botao("ajustar", "Ajustar à área", zoom.ajustar),
    ...extras,
  );
  return barra;
}

async function abrirTelaCheia(fonte) {
  const anterior = document.activeElement;
  const modal = elemento("div", "diagrama-modal", { role: "dialog", "aria-modal": "true", "aria-label": "Diagrama em tela cheia" });
  const palco = elemento("div", "diagrama__palco diagrama-modal__palco");
  palco.innerHTML = await renderizar(fonte);
  modal.append(palco);
  const zoom = ativarZoom(palco, { rodaLivre: true });

  const fechar = () => {
    modal.remove();
    document.documentElement.classList.remove("diagrama-modal-aberto");
    document.removeEventListener("keydown", teclas);
    anterior?.focus?.();
  };
  const teclas = (e) => {
    if (e.key === "Escape") fechar();
    else if (e.key === "+" || e.key === "=") zoom.mais();
    else if (e.key === "-") zoom.menos();
    else if (e.key === "0") zoom.ajustar();
  };
  const barra = barraDeFerramentas(zoom, [botao("fechar", "Fechar (Esc)", fechar)]);
  const dica = elemento("div", "diagrama-modal__dica");
  dica.textContent = "Roda ou pinça: zoom · Arrastar: mover · Esc: fechar";
  modal.append(barra, dica);
  modal.addEventListener("click", (e) => { if (e.target === modal) fechar(); });
  document.addEventListener("keydown", teclas);
  document.documentElement.classList.add("diagrama-modal-aberto");
  document.body.append(modal);
  barra.querySelector("button:last-child").focus();
}

async function desenhar(bloco) {
  const fonte = bloco.dataset.fonte ?? bloco.textContent.trim();
  bloco.dataset.fonte = fonte;
  try {
    const svg = await renderizar(fonte);
    const palco = elemento("div", "diagrama__palco");
    palco.innerHTML = svg;
    const zoom = ativarZoom(palco, { rodaLivre: false });
    palco.addEventListener("dblclick", () => abrirTelaCheia(fonte));
    const barra = barraDeFerramentas(zoom, [botao("telaCheia", "Tela cheia", () => abrirTelaCheia(fonte))]);
    const dica = elemento("div", "diagrama__dica");
    dica.textContent = "Ctrl + roda: zoom · Arrastar: mover · Duplo clique: tela cheia";
    bloco.replaceChildren(palco, barra, dica);
    bloco.classList.add("diagrama--pronto");
  } catch (erro) {
    bloco.classList.add("diagrama--erro");
    bloco.textContent = `Não foi possível desenhar o diagrama: ${erro.message ?? erro}`;
    console.error(erro);
  }
}

async function desenharTodos() {
  configurar();
  for (const bloco of document.querySelectorAll(".diagrama")) {
    await desenhar(bloco);
  }
}

desenharTodos();

// Redesenha ao trocar entre o tema claro e o escuro.
new MutationObserver(desenharTodos).observe(document.body, {
  attributes: true,
  attributeFilter: ["data-md-color-scheme"],
});
