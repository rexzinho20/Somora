# Site e contas do Somora (Cloudflare)

`worker.js` é publicado como Worker `somora` no plano gratuito do Cloudflare, com um banco D1 `somora` ligado como `DB`.

- `GET /` mostra a página de download.
- `POST /criar`, `/entrar`, `/sair` e `/apagar` cuidam das contas.

A senha nunca sai do celular: o app envia uma chave derivada dela, e o servidor guarda só um resumo dessa chave, com sal. Há limite de cadastros por IP e bloqueio de 15 minutos após 5 erros.

Tabelas do D1: `usuarios`, `sessoes` e `cadastros` (veja os `CREATE TABLE` no histórico do projeto ou em `schema.sql`).
