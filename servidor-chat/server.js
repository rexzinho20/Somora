// Chat do Somora: salas privadas por código, mensagens só na memória. Sem dependências.
const http = require('http');
const salas = new Map(), pedidos = new Map();
setInterval(() => {
  pedidos.clear();
  for (const [c, s] of salas) if (Date.now() - s.uso > 864e5) salas.delete(c);
}, 60e3).unref();
const responder = (res, status, corpo) => { res.writeHead(status, { 'content-type': 'application/json' }); res.end(JSON.stringify(corpo)); };

http.createServer((req, res) => {
  if (req.method !== 'POST') return responder(res, 200, { servico: 'Somora chat' });
  const ip = String(req.headers['x-forwarded-for'] || req.socket.remoteAddress).split(',')[0];
  pedidos.set(ip, (pedidos.get(ip) || 0) + 1);
  if (pedidos.get(ip) > 60) return responder(res, 429, { erro: 'Muitos pedidos. Espere um minuto.' });
  let texto = '';
  req.on('data', d => { texto += d; if (texto.length > 2000) req.destroy(); });
  req.on('end', () => {
    let d;
    try { d = JSON.parse(texto); } catch { return responder(res, 400, { erro: 'Pedido inválido' }); }
    const codigo = String((d && d.sala) || '');
    if (!/^[A-Z0-9]{10}$/.test(codigo)) return responder(res, 400, { erro: 'Código de sala inválido' });
    let sala = salas.get(codigo);
    if (req.url === '/enviar') {
      const nome = String(d.nome || '').trim().slice(0, 20), msg = String(d.texto || '').trim().slice(0, 300);
      if (!nome || !msg) return responder(res, 400, { erro: 'Mensagem vazia' });
      if (!sala) {
        if (salas.size >= 500) return responder(res, 503, { erro: 'Servidor cheio' });
        salas.set(codigo, sala = { msgs: [], uso: 0 });
      }
      sala.msgs.push({ nome, texto: msg });
      if (sala.msgs.length > 100) sala.msgs.shift();
    } else if (req.url !== '/ler') return responder(res, 404, { erro: 'Não encontrado' });
    if (sala) sala.uso = Date.now();
    responder(res, 200, { msgs: sala ? sala.msgs : [] });
  });
}).listen(process.env.PORT || 3000);
