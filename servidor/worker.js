// Somora: contas de usuário em Cloudflare Workers + D1 (vincule o banco com o nome DB).
// O app nunca envia a senha: envia uma chave derivada dela, e aqui guardamos só o resumo dessa chave.

const TABELAS = [
  'CREATE TABLE IF NOT EXISTS usuarios (nome TEXT PRIMARY KEY, sal TEXT, hash TEXT, erros INTEGER DEFAULT 0, bloqueado_ate INTEGER DEFAULT 0)',
  'CREATE TABLE IF NOT EXISTS sessoes (token TEXT PRIMARY KEY, nome TEXT, expira INTEGER)',
  'CREATE TABLE IF NOT EXISTS cadastros (ip TEXT, quando INTEGER)'
];
const HORA = 3600e3;

const resposta = (status, corpo) => new Response(JSON.stringify(corpo), { status, headers: { 'content-type': 'application/json' } });
const hex = bytes => [...new Uint8Array(bytes)].map(b => b.toString(16).padStart(2, '0')).join('');
const aleatorio = n => hex(crypto.getRandomValues(new Uint8Array(n)));
const resumo = async texto => hex(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(texto)));

async function novaSessao(db, nome) {
  const token = aleatorio(32);
  await db.prepare('INSERT INTO sessoes VALUES (?, ?, ?)').bind(await resumo(token), nome, Date.now() + 90 * 24 * HORA).run();
  return resposta(200, { nome, token });
}

export default {
  async fetch(pedido, env) {
    if (pedido.method !== 'POST') return resposta(200, { servico: 'Somora' });
    const db = env.DB;
    let d;
    try {
      const texto = await pedido.text();
      if (texto.length > 1000) throw new Error();
      d = JSON.parse(texto);
    } catch { return resposta(400, { erro: 'Pedido inválido' }); }
    for (const t of TABELAS) await db.prepare(t).run();

    const rota = new URL(pedido.url).pathname;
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
      const { total } = await db.prepare('SELECT COUNT(*) AS total FROM cadastros WHERE ip = ?').bind(ip).first();
      if (total >= 5) return resposta(429, { erro: 'Muitas contas criadas. Tente mais tarde.' });
      if (usuario) return resposta(409, { erro: 'Esse nome já existe' });
      const sal = aleatorio(16);
      try {
        await db.prepare('INSERT INTO usuarios (nome, sal, hash) VALUES (?, ?, ?)').bind(nome, sal, await resumo(sal + chave)).run();
      } catch { return resposta(409, { erro: 'Esse nome já existe' }); }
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
