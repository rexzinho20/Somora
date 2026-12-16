# Site e contas do Somora (Cloudflare)

`worker.js` é publicado como Worker `somora` no plano gratuito do Cloudflare, com um banco D1 `somora` ligado como `DB` e um KV `somora-arquivos` ligado como `ARQUIVOS` (guarda as músicas enviadas, com validade de 12 dias).

- `GET /` mostra a página de download.
- `POST /criar` (nome, Gmail, chave), `/entrar` (Gmail, chave), `/sair` e `/apagar` cuidam das contas. O Gmail só é aceito se terminar em gmail.com e vira um resumo; não é confirmado por e-mail.
- `POST /enviar`, `/musica`, `/caixa`, `/baixar` e `/apagar-msg` cuidam de mensagens (até 500 caracteres) e músicas (até 10 MB, só áudio). Tudo é apagado em 12 dias: o KV expira sozinho e uma tarefa diária às 06:00 UTC limpa o banco.

A senha nunca sai do celular: o app envia uma chave derivada dela, e o servidor guarda só um resumo dessa chave, com sal. Há limite de cadastros por IP e bloqueio de 15 minutos após 5 erros.

Tabelas do D1: `usuarios`, `sessoes` e `cadastros` (veja os `CREATE TABLE` no histórico do projeto ou em `schema.sql`).
