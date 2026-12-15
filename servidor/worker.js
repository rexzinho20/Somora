// Somora no Cloudflare: site de download (GET /) e contas (POST /criar, /entrar, /sair, /apagar).
// Guarda só um resumo (hash) de uma chave derivada da senha no celular. Banco D1 ligado como DB.
// Sem crases nem cifrão-chave neste arquivo: ele é publicado por script.

const HORA = 3600e3;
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
'<footer>Criado por Arthur. A conta é opcional e guarda só o nome de usuário e um resumo da senha.</footer></main></body></html>';

const CABECALHOS = { 'x-content-type-options': 'nosniff', 'referrer-policy': 'no-referrer' };
const resposta = (status, corpo) => new Response(JSON.stringify(corpo), { status, headers: Object.assign({ 'content-type': 'application/json' }, CABECALHOS) });
const hex = bytes => [...new Uint8Array(bytes)].map(b => b.toString(16).padStart(2, '0')).join('');
const aleatorio = n => hex(crypto.getRandomValues(new Uint8Array(n)));
const resumo = async texto => hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(texto)));

async function novaSessao(db, nome) {
  const token = aleatorio(32);
  await db.prepare('DELETE FROM sessoes WHERE expira < ?').bind(Date.now()).run();
  await db.prepare('INSERT INTO sessoes VALUES (?, ?, ?)').bind(await resumo(token), nome, Date.now() + 90 * 24 * HORA).run();
  return resposta(200, { nome, token });
}

export default {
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
    let d;
    try {
      const texto = await pedido.text();
      if (texto.length > 1000) throw new Error();
      d = JSON.parse(texto);
    } catch (e) { return resposta(400, { erro: 'Pedido inválido' }); }

    if (rota === '/sair' || rota === '/apagar') {
      const token = await resumo(String(d.token));
      const s = await db.prepare('SELECT nome FROM sessoes WHERE token = ? AND expira > ?').bind(token, Date.now()).first();
      if (!s) return resposta(401, { erro: 'Entre novamente' });
      if (rota === '/sair') await db.prepare('DELETE FROM sessoes WHERE token = ?').bind(token).run();
      else {
        await db.prepare('DELETE FROM sessoes WHERE nome = ?').bind(s.nome).run();
        await db.prepare('DELETE FROM usuarios WHERE nome = ?').bind(s.nome).run();
      }
      return resposta(200, {});
    }

    const nome = String(d.nome || '').toLowerCase();
    const chave = String(d.chave || '');
    if (!/^[a-z0-9_.]{3,20}$/.test(nome) || !/^[0-9a-f]{64}$/.test(chave))
      return resposta(400, { erro: 'Use um nome de 3 a 20 letras, números, ponto ou _' });
    const usuario = await db.prepare('SELECT * FROM usuarios WHERE nome = ?').bind(nome).first();

    if (rota === '/criar') {
      const ip = await resumo(pedido.headers.get('cf-connecting-ip') || '');
      await db.prepare('DELETE FROM cadastros WHERE quando < ?').bind(Date.now() - HORA).run();
      const r = await db.prepare('SELECT COUNT(*) AS total FROM cadastros WHERE ip = ?').bind(ip).first();
      if (r.total >= 5) return resposta(429, { erro: 'Muitas contas criadas. Tente mais tarde.' });
      if (usuario) return resposta(409, { erro: 'Esse nome já existe' });
      const sal = aleatorio(16);
      try {
        await db.prepare('INSERT INTO usuarios (nome, sal, hash) VALUES (?, ?, ?)').bind(nome, sal, await resumo(sal + chave)).run();
      } catch (e) { return resposta(409, { erro: 'Esse nome já existe' }); }
      await db.prepare('INSERT INTO cadastros VALUES (?, ?)').bind(ip, Date.now()).run();
      return novaSessao(db, nome);
    }

    if (rota === '/entrar') {
      if (usuario && usuario.bloqueado_ate > Date.now()) return resposta(429, { erro: 'Muitas tentativas. Espere 15 minutos.' });
      if (!usuario || usuario.hash !== await resumo(usuario.sal + chave)) {
        if (usuario) {
          const erros = usuario.erros + 1;
          await db.prepare('UPDATE usuarios SET erros = ?, bloqueado_ate = ? WHERE nome = ?')
            .bind(erros % 5, erros >= 5 ? Date.now() + HORA / 4 : 0, nome).run();
        }
        return resposta(401, { erro: 'Nome ou senha incorretos' });
      }
      await db.prepare('UPDATE usuarios SET erros = 0 WHERE nome = ?').bind(nome).run();
      return novaSessao(db, nome);
    }
    return resposta(404, { erro: 'Não encontrado' });
  }
};
