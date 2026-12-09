// Carga para profiling do ShortLinkFactory (k6: https://k6.io). Detalhes em docs/profiling.md.
//
// Mistura de tráfego típica de um encurtador: muitos redirecionamentos, algumas criações
// e consultas de estatísticas.
//
// Variáveis (-e NOME=valor):
//   BASE_URL   URL da aplicação           (padrão http://localhost:8080)
//   VUS        usuários virtuais          (padrão 20)
//   DURACAO    duração da fase constante  (padrão 3m)
//   LINKS      links criados no setup     (padrão 200)
import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const VUS = parseInt(__ENV.VUS || '20', 10);
const DURACAO = __ENV.DURACAO || '3m';
const LINKS = parseInt(__ENV.LINKS || '200', 10);

const JSON_HEADERS = { headers: { 'Content-Type': 'application/json' } };

export const options = {
  // Não segue o 302: queremos medir o encurtador, não o site de destino.
  maxRedirects: 0,
  scenarios: {
    trafego: {
      executor: 'ramping-vus',
      stages: [
        { duration: '30s', target: VUS }, // aquecimento (JIT, pool de conexões)
        { duration: DURACAO, target: VUS },
        { duration: '15s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{tipo:redirecionar}': ['p(95)<200'],
  },
};

function criarLink(sufixo) {
  const corpo = JSON.stringify({ url: `https://example.com/profiling/${sufixo}` });
  return http.post(`${BASE_URL}/api/links`, corpo, { ...JSON_HEADERS, tags: { tipo: 'criar' } });
}

export function setup() {
  const codigos = [];
  for (let i = 0; i < LINKS; i++) {
    const res = criarLink(`setup-${i}-${Date.now()}`);
    if (res.status !== 201) {
      throw new Error(`setup: criação falhou com ${res.status}: ${res.body}`);
    }
    codigos.push(res.json('codigo'));
  }
  return { codigos };
}

export default function ({ codigos }) {
  const sorteio = Math.random();
  const codigo = codigos[Math.floor(Math.random() * codigos.length)];

  if (sorteio < 0.8) {
    const res = http.get(`${BASE_URL}/${codigo}`, { tags: { tipo: 'redirecionar' } });
    check(res, { 'redirecionar: 302': (r) => r.status === 302 });
  } else if (sorteio < 0.95) {
    const res = criarLink(`vu-${__VU}-${__ITER}-${Date.now()}`);
    check(res, { 'criar: 201': (r) => r.status === 201 });
  } else {
    const res = http.get(`${BASE_URL}/api/links/${codigo}/stats`, { tags: { tipo: 'stats' } });
    check(res, { 'stats: 200': (r) => r.status === 200 });
  }
}
