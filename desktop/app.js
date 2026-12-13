const $ = id => document.getElementById(id);
const API = 'https://api.audius.co/v1/tracks/';
const ABAS = ['Músicas', 'Online', 'Favoritas', 'Playlist', 'Recentes'];
const ler = (k, padrao) => { try { return JSON.parse(localStorage.getItem(k)) ?? padrao; } catch { return padrao; } };
const gravar = (k, v) => localStorage.setItem(k, JSON.stringify(v));

let biblioteca = ler('biblioteca', []), favoritas = ler('favoritas', []), playlist = ler('playlist', []), recentes = ler('recentes', []);
let aba = ABAS[0], online = [], fila = [], atual = null, aleatorio = false, repetir = false, falhas = 0, pedido = 0, espera, aviso = '';
const audio = $('audio');

function el(tag, texto, classe) {
  const e = document.createElement(tag);
  if (texto) e.textContent = texto;
  if (classe) e.className = classe;
  return e;
}

// faixas guardadas nas listas são o próprio objeto {url, nome, artista}
function visiveis() {
  const base = { 'Músicas': biblioteca, Online: online, Favoritas: favoritas, Playlist: playlist, Recentes: recentes }[aba];
  const q = aba === 'Online' ? '' : $('busca').value.trim().toLowerCase();
  return base.filter(t => (t.nome + ' ' + t.artista).toLowerCase().includes(q));
}

const tem = (lista, t) => lista.some(x => x.url === t.url);
function alternar(lista, t) {
  const i = lista.findIndex(x => x.url === t.url);
  if (i < 0) lista.push(t); else lista.splice(i, 1);
  gravar('favoritas', favoritas); gravar('playlist', playlist);
  desenhar();
}

function desenhar() {
  $('abas').replaceChildren(...ABAS.map(n => {
    const b = el('button', n, n === aba ? 'on' : '');
    b.onclick = () => { aba = n; $('busca').value = ''; if (n === 'Online') buscar(); desenhar(); };
    return b;
  }));
  const lista = visiveis();
  $('lista').replaceChildren(...lista.map(t => {
    const linha = el('div', '', 'faixa' + (atual && atual.url === t.url ? ' tocando' : ''));
    const nomes = el('div');
    nomes.append(el('b', t.nome), el('small', t.artista));
    const fav = el('button', tem(favoritas, t) ? '♥' : '♡');
    fav.title = 'Favoritar';
    fav.onclick = e => { e.stopPropagation(); alternar(favoritas, t); };
    const pl = el('button', tem(playlist, t) ? '−' : '+');
    pl.title = tem(playlist, t) ? 'Tirar da playlist' : 'Pôr na playlist';
    pl.onclick = e => { e.stopPropagation(); alternar(playlist, t); };
    linha.append(nomes, fav, pl);
    linha.onclick = () => { fila = lista; falhas = 0; tocar(t); };
    return linha;
  }));
  if (!lista.length) $('lista').append(el('p', aba === 'Online' ? aviso : aba === 'Músicas' ? 'Toque em “Abrir pasta” e escolha onde estão suas músicas.' : 'Nada por aqui ainda.', 'aviso'));
}

function tocar(t) {
  atual = t;
  $('titulo').textContent = t.nome;
  $('artista').textContent = t.artista;
  audio.src = t.url;
  audio.play().catch(() => {});
  recentes = [t, ...recentes.filter(x => x.url !== t.url)].slice(0, 30);
  gravar('recentes', recentes);
  desenhar();
}

function pular(passo) {
  if (!atual || !fila.length) return;
  let i = fila.findIndex(x => x.url === atual.url);
  if (aleatorio && fila.length > 1) i = (i + 1 + Math.floor(Math.random() * (fila.length - 1))) % fila.length;
  else i = (i + passo + fila.length) % fila.length;
  tocar(fila[i]);
}

async function buscar() {
  const q = $('busca').value.trim(), meu = ++pedido;
  online = []; aviso = 'Carregando...'; desenhar();
  try {
    const r = await fetch(API + (q ? 'search?query=' + encodeURIComponent(q) + '&' : 'trending?') + 'app_name=Somora&limit=50');
    if (!r.ok) throw new Error(r.status);
    const { data } = await r.json();
    if (meu !== pedido) return;
    online = data.filter(o => o.is_streamable !== false && o.access?.stream !== false).map(o => ({
      url: API + encodeURIComponent(o.id) + '/stream?app_name=Somora', nome: o.title || 'Sem título', artista: o.user?.name || 'Audius'
    }));
    aviso = 'Nada encontrado.';
  } catch {
    if (meu !== pedido) return;
    aviso = 'Não foi possível acessar o Audius. Verifique a internet.';
  }
  desenhar();
}

function adicionar(arquivos) {
  for (const f of arquivos) {
    if (!/\.(mp3|m4a|aac|ogg|opus|wav|flac)$/i.test(f.name)) continue;
    const t = { url: window.somora ? window.somora.endereco(f) : URL.createObjectURL(f), nome: f.name.replace(/\.\w+$/, ''), artista: 'Arquivo local' };
    if (!tem(biblioteca, t)) biblioteca.push(t);
  }
  biblioteca.sort((a, b) => a.nome.localeCompare(b.nome));
  gravar('biblioteca', biblioteca);
  aba = ABAS[0];
  desenhar();
}

const hora = s => isFinite(s) ? Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0') : '0:00';
$('pasta').onclick = () => $('selPasta').click();
$('arquivos').onclick = () => $('selArquivos').click();
for (const id of ['selPasta', 'selArquivos']) $(id).onchange = e => { adicionar(e.target.files); e.target.value = ''; };
$('busca').oninput = () => { clearTimeout(espera); if (aba === 'Online') espera = setTimeout(buscar, 700); else desenhar(); };
$('tocar').onclick = () => {
  if (!atual) { fila = visiveis(); if (fila.length) tocar(fila[0]); }
  else if (audio.paused) audio.play().catch(() => {}); else audio.pause();
};
$('proxima').onclick = () => pular(1);
$('anterior').onclick = () => audio.currentTime > 3 ? audio.currentTime = 0 : pular(-1);
$('aleatorio').onclick = e => { aleatorio = !aleatorio; e.target.classList.toggle('on', aleatorio); };
$('repetir').onclick = e => { repetir = !repetir; e.target.classList.toggle('on', repetir); audio.loop = repetir; };
$('tempo').oninput = e => { if (isFinite(audio.duration)) audio.currentTime = audio.duration * e.target.value / 1000; };
audio.ontimeupdate = () => {
  $('tempo').value = audio.duration ? audio.currentTime / audio.duration * 1000 : 0;
  $('relogio').textContent = hora(audio.currentTime) + ' / ' + hora(audio.duration);
};
audio.onplay = () => $('tocar').textContent = '⏸';
audio.onpause = () => $('tocar').textContent = '▶';
audio.onplaying = () => falhas = 0;
audio.onended = () => pular(1);
audio.onerror = () => { $('artista').textContent = 'Não foi possível tocar este arquivo.'; if (++falhas < Math.min(fila.length, 5)) pular(1); };
desenhar();
