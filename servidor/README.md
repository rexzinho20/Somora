# Servidor de contas do Somora (Cloudflare)

1. Crie uma conta em https://dash.cloudflare.com (o plano gratuito basta para começar).
2. Em **Storage & Databases > D1**, crie um banco chamado `somora`.
3. Em **Workers & Pages**, crie um Worker chamado `somora` e publique o modelo inicial.
4. Abra **Edit code**, troque tudo pelo conteúdo de `worker.js` e clique em **Deploy**.
5. Nas configurações do Worker, em **Bindings**, adicione um **D1 database** com o nome `DB`, apontando para o banco `somora`.
6. Copie o endereço do Worker (termina em `.workers.dev`) e coloque em `app/src/main/res/values/servidor.xml`.

Os menus do Cloudflare podem mudar de nome. Nunca coloque senhas ou chaves da sua conta Cloudflare neste repositório.
