<p align="center"><img src="docs/icone.svg" width="112" alt="Ícone do Somora"></p>

<h1 align="center">Somora</h1>
<p align="center"><b>Sua música. Do seu jeito.</b><br>Reprodutor de músicas gratuito para Android, Windows e Linux, que toca suas músicas sem internet e também músicas online.</p>

<p align="center"><a href="#o-que-ele-faz">Funções</a> · <a href="#baixar">Baixar</a> · <a href="#privacidade">Privacidade</a> · <a href="#versões">Versões</a> · <a href="#apoie-o-projeto">Apoie</a></p>

## O que ele faz

- Encontra automaticamente as músicas do aparelho
- Busca por música ou artista
- Favoritas, recentes e playlist pessoal
- Ordem aleatória e repetição (da lista ou de uma música)
- Pausa em ligações e quando o fone é desconectado
- Nota em estrelas e comentário em cada música
- Rede entre celulares no mesmo Wi-Fi, com até 10 músicas oferecidas por aparelho
- Aba Online: músicas em alta e busca no Audius
- Importa arquivos de áudio avulsos
- Compartilha a música com quem está perto (Quick Share ou Bluetooth, pelo menu do Android)

## Baixar

**Site de download:** https://somora.somora.workers.dev

**[Baixe a versão mais recente em Releases](https://github.com/rexzinho20/Somora/releases/latest)** para Android, Windows ou Linux.

## Como gerar o APK

**Pelo GitHub:** abra a aba **Actions**, escolha **Gerar APK**, abra a execução mais recente e baixe **Somora-apk-de-teste**. É preciso estar logado no GitHub.

**Pelo Android Studio:** abra esta pasta e use **Build > Build APK(s)**. Requer Android SDK 35.

> O APK gerado é uma versão de teste (assinatura de depuração). O Android pode avisar ao instalar, e uma versão nova pode exigir desinstalar a anterior. Para distribuir ao público, gere uma versão assinada com uma chave sua.

Requer Android 5.0 ou superior.

## Windows e Linux

Na aba **Actions**, abra **Gerar app de computador** e baixe **Somora-Windows** ou **Somora-Linux**.

- Tem músicas do computador, Online (Audius), favoritas, playlist, recentes, ordem aleatória e repetição. Ainda não tem conta, notas nem a Rede.
- No Windows, o programa não é assinado, então o SmartScreen pode avisar antes de abrir.
- No Linux, marque o arquivo como executável antes de abrir: `chmod +x Somora-Linux.AppImage`.

## Privacidade

- **As músicas não passam por servidor próprio.** As contas podem usar um [servidor no Cloudflare](servidor/README.md), se configurado, que guarda o nome de usuário e um resumo da senha; a conta pode ser apagada no app. A internet é usada pela aba Online, que acessa o [Audius](https://audius.co) (ele recebe o que você busca e toca ali), e pela aba Rede, que recusa conexões de fora da rede local.
- A Rede começa desligada e oferece apenas as músicas que você escolher.
- A transferência na rede local não é criptografada. Use um Wi-Fi de confiança.
- A aba Vídeos usa o player do TikTok, que recebe dados de navegação e pode mostrar conteúdo próprio dele. O Somora não é afiliado ao TikTok.
- Sem anúncios do Somora. **Desde a 1.16 é preciso criar uma conta com Gmail e senha** para usar o app.
- A conta fica em um servidor no Cloudflare ([detalhes](servidor/README.md)): nome de usuário, um resumo do Gmail (o endereço em si não é guardado) e um resumo da senha, que não sai do celular. **O Gmail não é confirmado por e-mail.** A conta pode ser apagada no app.
- **Mensagens e músicas enviadas a outros usuários ficam no servidor e são apagadas em 12 dias** (ou antes, se você apagar). Cada música tem até 10 MB. Envie só o que você tem direito de compartilhar; o app não consegue verificar direitos autorais.
- Todo o código está aqui para qualquer pessoa conferir.

| Permissão | Para quê |
|---|---|
| Internet e multicast | ouvir músicas do Audius e trocar músicas no mesmo Wi-Fi |
| Músicas e áudio | listar e tocar suas músicas |
| Manter o aparelho ativo | continuar tocando com a tela apagada |

## Chat

- **Malha:** mensagens pulam entre celulares pareados por Bluetooth ou no mesmo Wi-Fi (até 8 pulos, guardadas por 30 minutos). O alcance depende de haver celulares no caminho. Use uma senha de grupo para quem repassa não ler. Os nomes não são verificados.
- Mensagens de até 250 caracteres, comprimidas para ocupar menos na transmissão. Isso não aumenta o alcance do sinal. Versões 1.10.0 e 1.11.0 não conversam entre si.

## Versões

Cada versão leva o nome de um doce.

| Versão | Doce | Novidades |
|---|---|---|
| 1.16.0 | Pão de Mel | conta com Gmail obrigatória, mensagens e músicas entre usuários (somem em 12 dias), visual novo e menu Ajustes |
| 1.15.0 | Romeu e Julieta | ícones novos, conta no Cloudflare e site de download; YouTube removido |
| 1.13.0 | Maçã do Amor | aba Vídeos com o player oficial do TikTok |
| 1.12.0 | Olho de Sogra | recomendações "Para você" e download das músicas liberadas pelos artistas |
| 1.11.0 | Bem-casado | mensagens comprimidas de até 250 caracteres; sala pela internet removida |
| 1.10.0 | Suspiro | malha por Bluetooth e Wi-Fi, segundo plano com notificação, Android 5.0 |
| 1.8.0 | Maria-mole | chat entre celulares no mesmo Wi-Fi |
| 1.7.0 | Pé de Moleque | conta em servidor Cloudflare (opcional) e temporizador |
| 1.6.0 | Pudim | visual novo e segredos escondidos no número da versão |
| 1.5.0 | Leite Condensado | convide 3 amigos e ganhe VIP (tema dourado) por 2 meses |
| 1.4.0 | Quindim | aba Online |
| 1.3.0 | Paçoca | logo nova |
| 1.2.0 | Cocada | notas e comentários, conta e rede entre celulares |
| 1.1.0 | Beijinho | busca, ordem aleatória, repetição, compartilhar |
| 1.0.0 | Brigadeiro | primeira versão |

## Apoie o projeto

O Somora é gratuito. Se quiser ajudar, a contribuição é opcional:

**Chave Pix:** `9a23b376-80cd-4c68-9fcd-9a664666ed79`

---
Criado por Arthur.
