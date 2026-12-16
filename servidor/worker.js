// Somora no Cloudflare: site de download (GET /), contas por Gmail, mensagens e músicas entre usuários.
// Tudo que é enviado some em 12 dias. D1 guarda contas e mensagens (DB); KV guarda os arquivos (ARQUIVOS).
// Sem crases nem cifrão-chave neste arquivo: ele é publicado por script.

const HORA = 3600e3;
const DIA = 24 * HORA;
const VALIDADE = 12 * DIA;
const LIMITE_ARQUIVO = 10 * 1024 * 1024;
const REPO = 'https://github.com/rexzinho20/Somora';

const PAGINA = '<!doctype html><html lang="pt-BR"><head><meta charset="utf-8">' +
'<meta name="viewport" content="width=device-width,initial-scale=1"><title>Somora - baixar</title>' +
'<style>*{box-sizing:border-box}body{margin:0;background:#10101a;color:#fff;font:16px system-ui,sans-serif;line-height:1.5}' +
'main{max-width:640px;margin:0 auto;padding:32px 20px}h1{font-size:44px;margin:12px 0 0}p{color:#c3c3d4}' +
'.logo{width:96px;height:96px}.bt{display:block;background:#7c5cfc;color:#fff;text-decoration:none;font-weight:700;' +
'padding:16px 20px;border-radius:16px;margin:12px 0}.bt small{display:block;font-weight:400;color:#e4dcff}' +
'.bt.o{background:#1d1d2c}.card{background:#1d1d2c;border-radius:16px;padding:4px 18px;margin:24px 0}' +
'a{color:#b5a2ff}footer{color:#8a8aa0;font-size:13px;margin-top:32px}</style></head><body><main>' +
'<svg class="logo" viewBox="0 0 48 48"><path fill="#7C5CFC" d="M12,0H36C44,0 48,4 48,12V36C48,44 44,48 36,48H12C4,48 0,44 0,36V12C0,4 4,0 12,0Z"/>' +
'<path fill="none" stroke="#fff" stroke-width="4.6" stroke-linecap="round" d="M32,15C28,9 15,10 15,17.5C15,25 33,22 33,30.5C33,38 20,39 16,33"/>' +
'<circle cx="32" cy="15" r="3.6" fill="#FFC857"/><circle cx="16" cy="33" r="3.6" fill="#FFC857"/></svg>' +
'<h1>Somora</h1><p>Sua música. Do seu jeito. Reprodutor de músicas gratuito, sem anúncios do Somora.</p>' +
'<a class="bt" href="' + REPO + '/releases/latest/download/Somora-Android.apk">Baixar para Android<small>Arquivo APK, versão de teste</small></a>' +
'<a class="bt o" href="' + REPO + '/releases/latest/download/Somora-Windows.exe">Baixar para Windows<small>Abre sem instalar</small></a>' +
'<a class="bt o" href="' + REPO + '/releases/latest/download/Somora-Linux.AppImage">Baixar para Linux<small>AppImage</small></a>' +
'<div class="card"><h3>Antes de instalar</h3>' +
'<p><b>Android:</b> o celular vai avisar sobre apps de fora da loja. É normal, pois o Somora ainda não está na Play Store. Permita a instalação só para este arquivo. Se já tiver uma versão de teste, desinstale antes.</p>' +
'<p><b>Windows:</b> como o programa não é assinado, o SmartScreen pode avisar. Toque em Mais informações e depois em Executar assim mesmo.</p>' +
'<p><b>Linux:</b> rode chmod +x Somora-Linux.AppImage antes de abrir.</p></div>' +
'<p>Todo o código é aberto: <a href="' + REPO + '">veja no GitHub</a> e confira as <a href="' + REPO + '/releases">versões</a>.</p>' +
'<footer>Criado por Arthur. Para usar é preciso criar uma conta com Gmail. Guardamos só um resumo do Gmail e da senha.</footer></main></body></html>';

const CABECALHOS = { 'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer' };
const resposta = (status, corpo) => new Response(JSON.stringify(corpo), { status, headers: Object.assign({ 'content-type': 'application/json' }, CABECALHOS) });
const hex = bytes => [...new Uint8Array(bytes)].map(b => b.toString(16).padStart(2, '0')).join('');
const aleatorio = n => hex(crypto.getRandomValues(new Uint8Array(n)));
const resumo = async texto => hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(texto)));

// O Gmail ignora pontos e o que vem depois do + : tratamos tudo como o mesmo endereço.
function normalizarEmail(e) {
  const m = /^([a-z0-9.+]{3,60})@(gmail|googlemail)\.com$/.exec(String(e || '').trim().toLowerCase());
  if (!m) return null;
  const local = m[1].split('+')[0].replace(/\./g, '');
  return local.length >= 3 ? local + '@gmail.com' : null;
}

// Só aceita arquivos que parecem áudio de verdade.
function tipoDeAudio(b) {
  const t = n => String.fromCharCode.apply(null, b.slice(n, n + 4));
  if (t(0).slice(0, 3) === 'ID3' || (b[0] === 0xff && (b[1] & 0xe0) === 0xe0)) return 'audio/mpeg';
  if (t(0) === 'OggS') return 'audio/ogg';
  if (t(0) === 'fLaC') return 'audio/flac';
  if (t(0) === 'RIFF' && t(8) === 'WAVE') return 'audio/wav';
  if (t(4) === 'ftyp') return 'audio/mp4';
  return null;
}

async function novaSessao(db, nome) {
  const token = aleatorio(32);
  await db.prepare('DELETE FROM sessoes WHERE expira < ?').bind(Date.now()).run();
  await db.prepare('INSERT INTO sessoes VALUES (?, ?, ?)').bind(await resumo(token), nome, Date.now() + 90 * DIA).run();
  return resposta(200, { nome, token });
}

async function quem(db, token) {
  const s = await db.prepare('SELECT nome FROM sessoes WHERE token = ? AND expira > ?').bind(await resumo(String(token || '')), Date.now()).first();
  return s ? s.nome : null;
}

async function limpar(db) {
  await db.prepare('DELETE FROM mensagens WHERE criada < ?').bind(Date.now() - VALIDADE).run();
  await db.prepare('DELETE FROM cadastros WHERE quando < ?').bind(Date.now() - HORA).run();
  await db.prepare('DELETE FROM sessoes WHERE expira < ?').bind(Date.now()).run();
}

async function guardar(db, de, para, campos) {
  await db.prepare('INSERT INTO mensagens (id, de, para, texto, titulo, arquivo, tipo, criada) VALUES (?, ?, ?, ?, ?, ?, ?, ?)')
    .bind(aleatorio(12), de, para, campos.texto || '', campos.titulo || '', campos.arquivo || '', campos.tipo || '', Date.now()).run();
}

export default {
  async scheduled(evento, env) { await limpar(env.DB); },

  async fetch(pedido, env) {
    const rota = new URL(pedido.url).pathname;
    if (pedido.method === 'GET' && rota === '/') {
      return new Response(PAGINA, { headers: Object.assign({
        'content-type': 'text/html; charset=utf-8',
        'content-security-policy': "default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'"
      }, CABECALHOS) });
    }
    if (pedido.method !== 'POST') return resposta(404, { erro: 'Não encontrado' });
    const db = env.DB;

    // Envio de música: o arquivo vai no corpo e os dados nos cabeçalhos.
    if (rota === '/musica') {
      const eu = await quem(db, pedido.headers.get('x-token'));
      if (!eu) return resposta(401, { erro: 'Entre novamente' });
      const tamanho = Number(pedido.headers.get('content-length') || 0);
      if (tamanho > LIMITE_ARQUIVO) return resposta(413, { erro: 'A música deve ter até 10 MB' });
      const para = String(pedido.headers.get('x-para') || '').toLowerCase();
      const destino = await db.prepare('SELECT nome FROM usuarios WHERE nome = ?').bind(para).first();
      if (!destino || para === eu) return resposta(404, { erro: 'Usuário não encontrado' });
      const hoje = await db.prepare("SELECT COUNT(*) AS n FROM mensagens WHERE de = ? AND arquivo != '' AND criada > ?").bind(eu, Date.now() - DIA).first();
      if (hoje.n >= 10) return resposta(429, { erro: 'Limite de 10 músicas por dia' });
      const dados = new Uint8Array(await pedido.arrayBuffer());
      if (!dados.length || dados.length > LIMITE_ARQUIVO) return resposta(413, { erro: 'A música deve ter até 10 MB' });
      const tipo = tipoDeAudio(dados);
      if (!tipo) return resposta(415, { erro: 'Isso não parece um arquivo de áudio' });
      const chave = aleatorio(16);
      await env.ARQUIVOS.put(chave, dados, { expirationTtl: 12 * 24 * 3600 });
      let titulo = '';
      try { titulo = decodeURIComponent(pedido.headers.get('x-titulo') || '').slice(0, 80); } catch (e) {}
      await guardar(db, eu, para, { titulo: titulo || 'Música', arquivo: chave, tipo: tipo });
      return resposta(200, {});
    }

    let d;
    try {
      const texto = await pedido.text();
      if (texto.length > 2000) throw new Error();
      d = JSON.parse(texto);
    } catch (e) { return resposta(400, { erro: 'Pedido inválido' }); }

    if (rota === '/criar') {
      const nome = String(d.nome || '').toLowerCase();
      const email = normalizarEmail(d.email);
      const chave = String(d.chave || '');
      if (!/^[a-z0-9_.]{3,20}$/.test(nome) || !/^[0-9a-f]{64}$/.test(chave)) return resposta(400, { erro: 'Use um nome de 3 a 20 letras, números, ponto ou _' });
      if (!email) return resposta(400, { erro: 'Use um endereço do Gmail' });
      const ip = await resumo(pedido.headers.get('cf-connecting-ip') || '');
      await limpar(db);
      const r = await db.prepare('SELECT COUNT(*) AS total FROM cadastros WHERE ip = ?').bind(ip).first();
      if (r.total >= 5) return resposta(429, { erro: 'Muitas contas criadas. Tente mais tarde.' });
      const emailHash = await resumo('somora-email:' + email);
      const sal = aleatorio(16);
      try {
        await db.prepare('INSERT INTO usuarios (nome, email, sal, hash) VALUES (?, ?, ?, ?)').bind(nome, emailHash, sal, await resumo(sal + chave)).run();
      } catch (e) { return resposta(409, { erro: 'Esse nome ou esse Gmail já tem conta' }); }
      await db.prepare('INSERT INTO cadastros VALUES (?, ?)').bind(ip, Date.now()).run();
      return novaSessao(db, nome);
    }

    if (rota === '/entrar') {
      const email = normalizarEmail(d.email);
      const chave = String(d.chave || '');
      if (!email || !/^[0-9a-f]{64}$/.test(chave)) return resposta(400, { erro: 'Confira o Gmail e a senha' });
      const emailHash = await resumo('somora-email:' + email);
      const u = await db.prepare('SELECT * FROM usuarios WHERE email = ?').bind(emailHash).first();
      if (u && u.bloqueado_ate > Date.now()) return resposta(429, { erro: 'Muitas tentativas. Espere 15 minutos.' });
      if (!u || u.hash !== await resumo(u.sal + chave)) {
        if (u) {
          const erros = u.erros + 1;
          await db.prepare('UPDATE usuarios SET erros = ?, bloqueado_ate = ? WHERE nome = ?').bind(erros % 5, erros >= 5 ? Date.now() + HORA / 4 : 0, u.nome).run();
        }
        return resposta(401, { erro: 'Gmail ou senha incorretos' });
      }
      await db.prepare('UPDATE usuarios SET erros = 0 WHERE nome = ?').bind(u.nome).run();
      return novaSessao(db, u.nome);
    }

    const eu = await quem(db, d.token);
    if (!eu) return resposta(401, { erro: 'Entre novamente' });

    if (rota === '/sair') {
      await db.prepare('DELETE FROM sessoes WHERE token = ?').bind(await resumo(String(d.token))).run();
      return resposta(200, {});
    }
    if (rota === '/apagar') {
      const arqs = await db.prepare("SELECT arquivo FROM mensagens WHERE (de = ? OR para = ?) AND arquivo != ''").bind(eu, eu).all();
      for (const a of arqs.results) await env.ARQUIVOS.delete(a.arquivo);
      await db.prepare('DELETE FROM mensagens WHERE de = ? OR para = ?').bind(eu, eu).run();
      await db.prepare('DELETE FROM sessoes WHERE nome = ?').bind(eu).run();
      await db.prepare('DELETE FROM usuarios WHERE nome = ?').bind(eu).run();
      return resposta(200, {});
    }
    if (rota === '/caixa') {
      await limpar(db);
      const l = await db.prepare('SELECT id, de, para, texto, titulo, arquivo, criada FROM mensagens WHERE de = ? OR para = ? ORDER BY criada DESC LIMIT 100').bind(eu, eu).all();
      return resposta(200, { eu: eu, validade: VALIDADE, msgs: l.results.map(m => ({ id: m.id, de: m.de, para: m.para, texto: m.texto, titulo: m.titulo, arquivo: m.arquivo !== '', criada: m.criada })) });
    }
    if (rota === '/enviar') {
      const para = String(d.para || '').toLowerCase();
      const texto = String(d.texto || '').trim().slice(0, 500);
      if (!texto) return resposta(400, { erro: 'Mensagem vazia' });
      const destino = await db.prepare('SELECT nome FROM usuarios WHERE nome = ?').bind(para).first();
      if (!destino || para === eu) return resposta(404, { erro: 'Usuário não encontrado' });
      const hoje = await db.prepare("SELECT COUNT(*) AS n FROM mensagens WHERE de = ? AND arquivo = '' AND criada > ?").bind(eu, Date.now() - DIA).first();
      if (hoje.n >= 100) return resposta(429, { erro: 'Limite de 100 mensagens por dia' });
      await guardar(db, eu, para, { texto: texto });
      return resposta(200, {});
    }
    if (rota === '/baixar') {
      const m = await db.prepare('SELECT * FROM mensagens WHERE id = ? AND para = ? AND arquivo != ?').bind(String(d.id), eu, '').first();
      if (!m) return resposta(404, { erro: 'Música não encontrada ou já expirou' });
      const dados = await env.ARQUIVOS.get(m.arquivo, 'arrayBuffer');
      if (!dados) return resposta(404, { erro: 'Música não encontrada ou já expirou' });
      return new Response(dados, { headers: Object.assign({ 'content-type': m.tipo }, CABECALHOS) });
    }
    if (rota === '/apagar-msg') {
      const m = await db.prepare('SELECT * FROM mensagens WHERE id = ? AND (de = ? OR para = ?)').bind(String(d.id), eu, eu).first();
      if (!m) return resposta(404, { erro: 'Mensagem não encontrada' });
      if (m.arquivo) await env.ARQUIVOS.delete(m.arquivo);
      await db.prepare('DELETE FROM mensagens WHERE id = ?').bind(m.id).run();
      return resposta(200, {});
    }
    return resposta(404, { erro: 'Não encontrado' });
  }
};
