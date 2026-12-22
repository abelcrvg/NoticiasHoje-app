# Notícias Hoje (protótipo)

Aplicativo Android que varre as **páginas iniciais públicas** de portais de
notícias e mostra as manchetes em um só lugar. Ao tocar numa notícia, ela é
lida **nativamente dentro do app** — título, subtítulo, autor, data, imagem
e texto na interface do Notícias Hoje, sem abrir o site do portal numa aba
ou WebView.

A proposta segue a referência do app anterior do Abel, `abelcrvg/newsrss`
(apesar do nome, não é sobre RSS: é leitura nativa), mas de forma enxuta e
limpa, sem a complexidade que gerava problemas lá: nada de Supabase,
background worker ou cliente web. Varredura de homepages,
lista cronológica misturada com agrupamento da mesma notícia entre
fontes, leitor nativo configurável com resumo rápido, fontes
personalizadas, palavras seguidas, tradução no aparelho, cache
persistente, ler mais tarde offline e notícias lidas em cinza.

**Nome provisório:** Notícias Hoje
**Pacote:** `com.abelcrvg.noticiashoje`
**Plataforma:** Android nativo com Kotlin e Jetpack Compose
**Idioma:** Português brasileiro

## Como funciona

A fonte principal **não é RSS**: cada portal tem um adaptador que busca a
página inicial pública e extrai os metadados dos cards exibidos nela —
título, URL da matéria, imagem de capa quando disponível, seção/categoria
quando inferível pela URL e horário quando presente na página.

Ordem de extração em cada homepage:

1. **Cards/links (`<a>`) visíveis da página inicial**, na ordem em que
   aparecem — essa ordem é o destaque editorial atual da homepage;
2. **JSON estruturado embutido** na própria página (JSON-LD e
   `__NEXT_DATA__`), para completar metadados do mesmo card e acrescentar
   itens não capturados como âncora, sem passar na frente dos destaques
   visíveis.

Os itens são deduplicados por URL canônica (sem parâmetros de rastreio).
A lista prioriza o destaque atual da homepage: itens frescos dos cards
entram intercalados pela posição em cada portal. O banner/card principal
mostra horário quando há evidência associada àquela manchete: campo
estruturado do mesmo objeto/card, atributo `datetime`/`data-*` do card,
texto visível inequívoco do card (ex.: "há 35 minutos", "hoje às 12h30")
ou metadado de publicação da própria matéria. Em portais brasileiros
conhecidos, data completa com hora sem offset é interpretada em
America/Sao_Paulo. Sem evidência confiável, o campo é omitido. Data da
URL, data de atualização/modificação, horário de coleta e horário do
cache nunca são mostrados como postagem. Se os principais destaques da
homepage vierem sem horário, o app busca só os metadados de publicação
dessas matérias, de forma limitada (poucos itens, timeouts curtos e
orçamento total de tempo), sem baixar o artigo inteiro.

RSS, páginas de últimas notícias/editorias e Google News RSS são
**complemento de quantidade e fallback**, nunca a fonte dos destaques.
Um único RSS costuma trazer só 10–20 itens (parte repetida da homepage),
então cada fonte é complementada em sequência — RSS geral, página de
últimas notícias/editorias principais e feeds de editoria ou páginas
seguintes do próprio portal (ex.: feed WordPress `?paged=2`) — até
atingir a meta de 60 itens únicos por fonte ou o teto de 4 requisições
complementares por fonte em cada atualização, com espaçamento entre
requisições e parada assim que a meta é atingida. Complementos entram
depois dos destaques da página inicial, deduplicados por URL canônica e
título exato na mesma fonte, completando foto/resumo/data verificada.
Se a homepage falhar, for bloqueada ou não render itens aproveitáveis, o
RSS geral vira fallback e os complementos seguintes completam a fonte do
mesmo jeito. Falha de um complemento é isolada (segue para o próximo) e
não gera aviso quando a homepage funcionou. Fontes personalizadas tentam
caminhos comuns da raiz do site (`/feed/`, `/ultimas-noticias/`, `/rss`)
sem quebrar se não existirem.
Quando o fallback funciona, também não aparece aviso de erro; o card só
mostra o selo discreto "via fonte alternativa". Falhas transitórias
de conexão/DNS/timeout ganham uma nova tentativa automática após espera
curta (na homepage e no fallback); erros permanentes como HTTP 403/404 não
são repetidos. Se várias fontes falharem por conexão, a tela mostra um
aviso único em pt-BR, sem mensagem técnica crua, e as notícias já salvas
das fontes que falharam continuam visíveis.

Regras de caminho por fonte (adaptadas dos crawlers do newsrss): G1 e ge só
aceitam URLs com `/noticia/`; UOL exclui blogs, colunas e opinião; TecMundo
exclui a seção Voxel e Voxel só aceita caminhos com `/voxel/`; IGN exclui
tags, vídeos e listas. Quando o card não traz horário confiável, ele
continua na posição de destaque da homepage, mas sem horário exibido e
sem recência artificial. Fallback e cache de fonte que falhou entram
com penalidade de posição para não dominarem o topo. O cache acumulado fica
atrás do conteúdo fresco. A lista evita mais de 2
notícias seguidas da mesma fonte quando há alternativa próxima.

### Leitor nativo

Ao abrir uma notícia, o app baixa a página da matéria e extrai o conteúdo
principal para a própria interface (Jetpack Compose), em camadas:

1. **JSON-LD** da matéria (`articleBody`, `headline`, `description`,
   `image`, `datePublished`, `author`), quando o portal publica;
2. **Metadados Open Graph/Twitter** e seletores de subtítulo/autor
   (título, resumo, imagem, autor e data);
3. **Heurística de HTML** com Jsoup: seletores de corpo conhecidos por
   portal (ex.: `content-text` no G1/ge, `article-body` no UOL) e, no
   genérico, o contêiner `article`/`main` com maior densidade de texto,
   coletando parágrafos, subtítulos (h2/h3), citações, listas e imagens
   internas em ordem, removendo menus, anúncios, relacionados,
   compartilhar, comentários e textos repetidos ou curtos demais.

O corpo exibido prefere a versão formatada do HTML quando ela é
comparável à do JSON-LD; se o JSON-LD for bem mais completo, ele manda
no texto e recebe a formatação dos blocos do HTML que casam com ele, sem
duplicar parágrafos. `articleBody` com HTML também é extraído com
formatação; em texto puro, o comportamento anterior continua. Os demais
campos são completados entre as camadas. A tela mostra fonte, título,
subtítulo, autor/data, imagem principal com legenda quando houver, barra
de progresso de leitura e tipografia confortável nos temas claro/escuro,
com um botão discreto **Ver original** para abrir a matéria no navegador.
Se a extração falhar ou vier curta demais, a tela mostra o erro com opção
de tentar de novo e de abrir o original — sem cair para a página do portal
como experiência principal. O artigo extraído fica em cache curto em
memória (30 minutos) só para leitura no aparelho.

### Fontes iniciais

A lista fica em `app/src/main/java/com/abelcrvg/noticiashoje/data/Sources.kt`
e é configurável: para adicionar um portal, basta acrescentar um
`SourceConfig` com homepage, sufixo de host, categoria padrão, fallback
e complementos opcionais.

| Fonte | Categoria | Homepage varrida | Complementos em sequência (após a homepage) |
| --- | --- | --- | --- |
| G1 | Geral | https://g1.globo.com/ | RSS geral; últimas notícias; RSS de Política; RSS de Economia |
| UOL Notícias | Geral | https://noticias.uol.com.br/ | RSS de notícias; últimas notícias; RSS de Economia; editoria de Política |
| CNN Brasil | Geral | https://www.cnnbrasil.com.br/ | RSS geral; últimas notícias; RSS páginas 2 e 3 (`?paged=`) |
| Agência Brasil | Brasil | https://agenciabrasil.ebc.com.br/ | RSS de últimas; RSS de Economia; RSS de Política; últimas notícias |
| BBC News Brasil | Mundo | https://www.bbc.com/portuguese | RSS geral; Google News `site:bbc.com/portuguese`; editoria Internacional |
| ge — Globo Esporte | Esportes | https://ge.globo.com/ | Google News `site:ge.globo.com` (sem RSS direto confiável); editoria de Futebol; Google News `site:ge.globo.com/futebol` |
| Tecnoblog | Tecnologia | https://tecnoblog.net/ | RSS geral; RSS páginas 2 e 3; editoria de Notícias |
| Canaltech | Tecnologia | https://canaltech.com.br/ | RSS geral; editorias de Apps e Software; RSS de Apps |
| TecMundo | Tecnologia | https://www.estadao.com.br/tecmundo/ | Google News `site:estadao.com.br/tecmundo`; últimas notícias do TecMundo; Google News `site:tecmundo.com.br -voxel` |
| IGN Brasil | Jogos | https://br.ign.com/ | RSS geral; página de notícias; Google News `site:br.ign.com` |
| GameVicio | Jogos | https://www.gamevicio.com/ | RSS geral; RSS páginas 2 e 3; página 2 da listagem |
| Voxel | Jogos | https://www.tecmundo.com.br/voxel | Google News `site:tecmundo.com.br/voxel`; últimas notícias do Voxel; Google News Voxel games |
| Folha de S.Paulo | Geral | https://www.folha.uol.com.br/ | RSS Em cima da hora; RSS de Mercado; RSS de Mundo; Google News `site:folha.uol.com.br` |
| Poder360 | Brasil | https://www.poder360.com.br/ | RSS geral; RSS páginas 2 e 3 (`?paged=`) |
| Metrópoles | Geral | https://www.metropoles.com/ | Google News `site:metropoles.com`; RSS do portal |
| DW Brasil | Mundo | https://www.dw.com/pt-br/ | Google News `site:dw.com/pt-br`; RSS da DW Brasil |
| Exame | Brasil | https://exame.com/ | Google News `site:exame.com`; RSS geral; RSS página 2 |
| ESPN Brasil | Esportes | https://www.espn.com.br/ | Google News `site:espn.com.br`; RSS de notícias; editoria de Futebol |
| Olhar Digital | Tecnologia | https://olhardigital.com.br/ | RSS geral; RSS páginas 2 e 3 |
| Adrenaline | Tecnologia | https://adrenaline.com.br/ | RSS geral; RSS página 2; Google News `site:adrenaline.com.br` |
| Nintendo Blast | Jogos | https://www.nintendoblast.com.br/ | RSS geral; RSS página 2; Google News `site:nintendoblast.com.br` |

Diagnóstico da varredura: em Configurações > Saúde das fontes, cada fonte
mostra quantos links da homepage foram lidos, quantas notícias foram
aceitas e uma amostra de links do próprio portal com cara de manchete que
as regras de caminho ignoraram (vale só para a última varredura da sessão).
Fontes que precisam aceitar mais de um formato de matéria usam
`alsoAllowedPathFragments` (ex.: `/ao-vivo/` no G1 e no ge).

Observações sobre as fontes novas:

- **TecMundo** passou a ficar dentro do portal do Estadão
  (`estadao.com.br/tecmundo`); o endereço antigo redireciona. O adaptador
  exige o prefixo de caminho `/tecmundo` só dentro do Estadão, para não
  misturar outras editorias dele; links para `tecmundo.com.br` já são do
  portal e não têm esse prefixo. Se a listagem passar a exigir assinatura/login, a fonte falha
  isolada e entra o fallback — o app não tenta burlar isso.
- **Voxel** é a seção de games do TecMundo; com a mudança de casa, o
  endereço `tecmundo.com.br/voxel` pode redirecionar. Os dois hosts
  (`tecmundo.com.br` e `estadao.com.br`) são aceitos nos links e o fallback
  cobre o caso de bloqueio.
- Os endereços de homepage e de RSS acima foram conferidos por busca web
  (listagens de feeds e páginas dos portais) na criação do protótipo; a
  varredura em si só pode ser confirmada rodando o app em um aparelho ou
  emulador, porque o ambiente de criação não tinha Java/Android SDK nem
  acesso direto às páginas.

## O que o protótipo já faz

- Lista de manchetes da homepage com imagem de capa (quando a homepage
  oferece), fonte, categoria e horário no banner/card quando a publicação
  é verificável pelo card ou pelos metadados da matéria (tempo relativo
  nas primeiras 24h; depois, data/hora no fuso do aparelho).
- Filtro por categoria (Geral, Esportes, Brasil, Mundo, Tecnologia, Jogos)
  e por fonte. O filtro de fontes fica **recolhido** num chip compacto
  ("Fontes: Todas" ou "Fonte: G1", na cor da fonte) que expande um menu
  com Todas + cada fonte, cor e contagem; selecionar fecha o menu.
  Categoria, período e toggles ficam numa única faixa rolável.
- **Briefing do dia** no topo do Início (sem busca/filtros ativos):
  cerca de 10 notícias mais importantes do feed atual, agrupadas por
  editoria (Brasil, Geral, Mundo, Esportes, Tecnologia e Jogos).
  Critério local e transparente: destaque na página inicial, mesma
  história em várias fontes, recência só com horário verificado,
  palavra seguida e diversidade de fontes/editorias. Tocar abre no
  leitor nativo, lida aparece em cinza (e some se "Ocultar lidas"
  estiver ligado) e o briefing acompanha o feed, inclusive offline.
- **Busca avançada**: texto ignorando acentos em título, resumo e
  fonte (várias palavras exigem todas presentes), filtros por período
  (últimas 6h, hoje, ontem ou tudo — só entra notícia com horário de
  publicação verificado; sem horário confirmado, aparece em "Tudo"),
  fonte, categoria e só não lidas, respeitando agrupamento e lidas em
  cinza. Histórico de buscas recentes persistente (até 12, sem
  duplicar), tocável para repetir e limpável.
- **Cor de marca por fonte**: todas as 12 fontes conhecidas têm cor
  característica saturada e distinta (G1 vermelho, UOL laranja, CNN
  Brasil vermelho, Agência Brasil azul-petróleo, BBC News Brasil
  vermelho, ge verde, Tecnoblog índigo, Canaltech ciano, TecMundo
  azul vivo, IGN Brasil vermelho, GameVicio laranja e Voxel roxo),
  mostrada em selo com ponto e fundo tingido no nome da fonte nos
  cards, no briefing, no filtro de fontes, no grupo "+N fontes", nas
  configurações, na barra superior e no cabeçalho/rodapé do leitor.
  O ajuste de contraste mexe na luminosidade preservando o matiz,
  para a cor não lavar até cinza nos temas claro/escuro e paletas.
  Notícia lida usa a mesma cor esmaecida e fonte personalizada usa a
  cor primária do app.
- Atualização manual (botão no topo) com até 3 fontes buscadas em
  paralelo (homepage e complementos de cada portal continuam em
  sequência e espaçados), progresso "X de Y fontes" na tela e lista
  progressiva em lotes espaçados mesclados ao cache, sem esperar as
  demais nem reagrupar a lista inteira a cada fonte. Uma atualização
  por vez; toques repetidos não duplicam buscas.
- Cache persistente do feed no aparelho: ao abrir, as notícias já
  carregadas aparecem imediatamente na primeira tela e NÃO são
  recarregadas automaticamente, tenha o cache a idade que tiver. Rede
  na abertura só quando ainda não há nenhuma notícia salva ou quando as
  fontes mudaram; nos demais casos, só a atualização manual busca de
  novo, mesclando por cima da lista salva sem esvaziá-la. O cache é
  gravado em arquivo com escrita atômica (inclusive resultado parcial
  útil de uma atualização interrompida) e o cache antigo em
  SharedPreferences é migrado sem apagar itens.
  Ao atualizar, itens frescos da homepage têm prioridade, os complementos
  em sequência completam cada fonte até a meta de itens únicos e as
  notícias já salvas continuam
  acumuladas mesmo depois de saírem da homepage (deduplicadas por URL
  canônica e título exato da mesma fonte). O feed retém até 80 itens por
  fonte e 960 no total, garantindo primeiro até 50 de cada fonte presente
  antes de preencher o restante; itens de complemento/fallback/cache
  expiram após 72 horas da publicação verificada ou da primeira vez que o
  app viu a URL. Datas salvas por versões antigas sem provenance são
  descartadas sem forçar nova varredura; offline, o app mostra o
  último feed carregado sem inventar horário novo.
- Leitor nativo: título, subtítulo, autor, data, imagem principal,
  parágrafos, subtítulos, citações, listas e imagens internas extraídos da
  matéria e exibidos na interface do app, com atribuição da fonte e botão
  discreto "Ver original". Também dá para salvar para ler mais tarde e
  compartilhar. A barra de progresso usa o deslocamento real da rolagem
  (scroll atual / scroll máximo), chegando a 100% no fim do texto.
- **Formatação inline preservada**: negrito (`<strong>`/`<b>` e
  `font-weight` inline), itálico (`<em>`/`<i>` e `font-style`), cor do
  texto (`style="color:..."` em hex/rgb/hsl/nomes comuns e
  `<font color>`), sublinhado, tachado e links inline clicáveis
  (abrem no navegador) aparecem no app como no site, inclusive
  combinados, em parágrafos, subtítulos, citações e itens de lista. Os
  trechos formatados são guardados como intervalos junto ao texto puro
  (resumo, busca e tradução continuam usando o texto puro) e vão junto
  no ler mais tarde offline; artigos antigos salvos sem formatação
  continuam abrindo. Frase com link dentro do texto aparece na cor de
  link característica de cada portal (vermelho no G1/CNN/BBC/IGN,
  laranja no UOL/GameVicio, verde no ge, roxo no Voxel etc.), mesmo
  sem cor inline no HTML e mesmo quando o link herda a cor neutra do
  corpo do texto; cor saturada explícita do site manda, e o sublinhado/toque
  abrindo no navegador é mantido com contraste legível. A cor do site é ajustada só quando ficaria ilegível
  no tema claro/escuro atual. Quando o corpo mais completo vem do
  JSON-LD em texto puro, os trechos formatados do HTML são transferidos
  por frase (mesmo com parágrafos juntados/separados ou pontuação
  diferente entre as versões), e os parágrafos `content-text` do
  Globo são juntados em ordem em vez de competir isolados com o
  contêiner da página. Cor definida por classe em `<style>` da página
  (incluindo `var(--cor)`) e destaque por classe de link também são
  reconhecidos; link sem `href` abrível ganha cor/sublinhado do portal
  sem inventar destino de toque. No texto traduzido, a formatação inline é
  omitida em vez de cair em trechos errados.
- Menu inferior com abas **Início**, **Ler mais tarde**, **Lidas** e
  **Configurações**. Notícias lidas ficam em cinza na lista (imagem
  dessaturada) e podem ser marcadas como não lidas; ler mais tarde e
  lidas persistem no aparelho (favoritos antigos são migrados).
- Configurações persistentes: tema sistema/claro/escuro aplicado ao app
  inteiro (lista, leitor, configurações, abas, cards, barra inferior e
  estados de erro, incluindo barras do sistema), **3 paletas de cor**
  selecionáveis em Configurações → Cor do app (**Azul**, **Verde** e
  **Roxo**, funcionando no claro e no escuro), fonte tipográfica
  do leitor (Padrão, Serifada, Mono, Cursiva — fontes do sistema, sem
  download) e tamanho do texto do leitor (85% a 150%, com prévia).
- Fontes personalizadas: em Configurações, adicionar qualquer site pelo
  endereço (nome opcional), ativar/desativar e remover. A fonte entra na
  varredura com o adaptador genérico de homepage e no filtro por fonte,
  com complementos genéricos de quantidade (`/feed/`,
  `/ultimas-noticias/`, `/rss` da raiz do site) quando existirem; URL é
  validada/normalizada para https e duplicadas são recusadas.
- Tradutor embutido inglês → português no leitor (ML Kit no aparelho,
  como no newsrss): modelo baixado sob demanda na primeira utilização,
  com estado de progresso/erro, opção de voltar ao texto original e cache
  da tradução por artigo. A ação é destacada quando a matéria parece estar
  em inglês (domínio conhecido ou heurística de palavras), sem impedir a
  tradução manual nas demais.
- **Ouvir a notícia**: botão discreto "Ouvir" no leitor, recolhido ao
  abrir a matéria, que expande um painel compacto com
  ouvir/pausar/continuar/parar e velocidade ajustável de 0,75x a 1,5x
  persistente. Falando ou pausado, pausar/continuar e parar continuam
  visíveis fora do painel. Lê título + texto exibido (inclusive
  traduzido) em voz alta com o TextToSpeech do Android em pt-BR, em
  blocos/frases curtos. Sair do leitor, trocar de notícia ou trocar o
  texto exibido para a fala. Sem voz pt-BR instalada, mostra aviso
  claro. Sem permissão nova nem nuvem.
- **Saúde das fontes**: seção em Configurações (o aviso de falha no
  Início também leva para lá) com resumo "X de Y fontes ok" e, por
  fonte ativa — inclusive personalizadas —, cor/nome, estado da última
  varredura (ok, via fonte alternativa, falhou ou ainda não atualizou),
  quantas notícias trouxe e quantas estão no feed, último sucesso e
  erro em pt-BR quando falhar, com problemas primeiro. O último estado
  conhecido fica salvo no aparelho; abrir a seção não atualiza nada, e
  "Atualizar agora" reaproveita a atualização normal do feed.
- **Resumo rápido** no topo do leitor: resumo extrativo local (sem IA
  externa), gerado dos parágrafos extraídos e recalculado sobre o texto
  exibido — funciona também no texto traduzido. Textos curtos não mostram
  resumo redundante. O leitor também mostra o tempo estimado de leitura.
- **Agrupamento da mesma notícia**: a mesma notícia em fontes
  diferentes vira um card só com selo "+N fontes", mesmo com títulos
  reescritos — o critério combina palavras relevantes, nomes próprios e
  números em comum, resumo parecido e janela de 36h, e números
  conflitantes (placar/valor diferente) bloqueiam o agrupamento.
  Expandindo, dá para escolher qual fonte abrir; o card principal
  prefere uma fonte ainda não lida. Duplicadas quase iguais dentro da
  mesma fonte são escondidas. Lidas e ler mais tarde continuam por URL.
- **Palavras seguidas**: em Configurações, seguir palavras/frases;
  notícias que casam no título ou resumo (ignorando acentos) ganham
- **Ocultar lidas**: opção persistente (chip "Ocultar lidas" no Início
  e interruptor em Configurações) para esconder notícias já lidas da
  tela inicial sem apagar o histórico da aba Lidas.
- **Alertas de palavras seguidas** (opcional, desligado por padrão):
  em Configurações, junto das palavras seguidas. Quando uma atualização
  traz notícia nova que casa com uma palavra seguida, chega uma única
  notificação agregada; tocar abre o app no filtro ★ Seguindo. A
  permissão de notificações (Android 13+) só é pedida ao ativar, e o
  feed existente ao ativar é marcado como já visto para não notificar
  o passado.
- **Ler mais tarde offline**: ao salvar, o artigo extraído completo
  (blocos com formatação inline e metadados; imagem por URL/cache) é
  baixado e guardado no aparelho (até 50 artigos, com limite de tamanho), com selo "baixado"
  e abertura sem internet. Remover limpa o download; se o download
  falhar, o item continua salvo e baixa ao abrir com internet.
- **Restauração de posição**: a lista principal reabre onde parou e o
  leitor restaura a fração lida de cada artigo (vale mesmo mudando o
  tamanho da fonte). Atualização manual do feed volta ao topo.
- Estados de carregando, erro, sem internet e erro isolado por fonte
  (uma fonte fora do ar não derruba as outras), com mensagens amigáveis
  em pt-BR e aviso agregado quando várias fontes falham por conexão.
- Seleção conservadora de imagens: a foto principal do leitor só vem de
  JSON-LD conferido contra URL/título da matéria, Open Graph validado ou
  foto do card — sem pegar a primeira imagem da página, que em vários
  portais é de módulo de mais lidas/recomendadas. Imagens internas de
  módulos relacionados, linkadas para outra matéria ou com alt/legenda de
  outra manchete são rejeitadas; a mesma foto repetida em várias manchetes
  é limpa dos cards. Sem confiança, melhor sem imagem do que com foto
  errada.
- **Imagens que aparecem**: URL relativa/protocol-relative, entidades,
  barras escapadas e `http` (bloqueado pelo Android) são normalizados;
  `srcset`/`data-srcset` de `<img>` e `<picture><source>` escolhem a
  melhor candidata para a largura do card/leitor (parser que não quebra
  URL de CDN com vírgulas), atributos preguiçosos (`data-src` etc.) vêm
  antes do `src` placeholder, e logo/avatar/placeholder/miniatura/SVG
  são descartados. O Coil é configurado com cache de memória/disco,
  timeouts, User-Agent/Accept e Referer da matéria, decodificando no
  tamanho-alvo do card (900px) ou do leitor (1200px) em vez do tamanho
  original gigante. Placeholder discreto na proporção final; se a foto
  falhar, a área some em vez de deixar espaço quebrado. No leitor, a
  proporção real da foto é respeitada (com limites) para não cortar
  demais.
- **Performance**: filtro, busca, agrupamento, briefing e contagens do
  feed (até ~960 itens) rodam em background, com termos/palavras
  pré-normalizados, agrupamento/deduplicação por índice invertido de
  tokens e briefing reusando os grupos da lista. A lista compõe em lotes
  ao rolar (todos os itens continuam acessíveis), o leitor é uma
  LazyColumn de blocos com barra de progresso isolada, o feed salvo
  entra no estado inicial da primeira tela (agrupamento/briefing
  substituem a lista simples em background, sem spinner por cima),
  listas secundárias/posições são lidas e gravadas fora da thread
  principal e a posição de
  rolagem só é salva quando a rolagem assenta. A cor por classe CSS é
  indexada por classe/id/tag com teto de regras, para página com CSS
  gigante não segurar a abertura da matéria; link de redirecionamento
  do Google News é resolvido para a URL do portal antes da extração, e
  a BBC junta os blocos `data-component` em ordem. O download segue
  redirects manualmente (inclusive entre http/https), descomprime
  gzip/deflate, respeita o charset do cabeçalho ou do HTML e normaliza
  URL com acento/caractere especial. Cada camada de extração (JSON-LD,
  HTML, cores CSS, formatação) é isolada: se uma falhar, as outras e a
  leitura simples dos parágrafos públicos ainda abrem a matéria. Se o
  corpo completo não extrair mas houver prévia pública, o leitor mostra
  título/resumo com aviso e "Ver original", em vez de erro seco.

## Limites e cuidados

- O texto extraído é exibido **só localmente, no leitor do aparelho**, com
  atribuição clara da fonte e link para o original. Não há servidor,
  republicação nem redistribuição do conteúdo.
- **Não burla** paywall, login, captcha ou bloqueios. Se a matéria estiver
  restrita a assinantes, o leitor mostra apenas o conteúdo publicamente
  acessível e avisa; se não houver conteúdo público suficiente, mostra erro
  com a opção de abrir o original. Se um portal bloquear ou mudar a
  estrutura da homepage, aquela fonte mostra erro e usa o fallback
  disponível.
- As requisições usam User-Agent honesto do app, timeouts curtos, cache e
  espaçamento entre fontes. Antes de qualquer uso além de protótipo pessoal,
  revise os termos de uso e o `robots.txt` de cada portal.
- A extração por cards é heurística: mudanças no HTML das homepages podem
  exigir ajuste nos adaptadores (`data/Adapters.kt`).
- Horário confiável e resumo nem sempre estão presentes nos cards da
  homepage; nesses casos o app omite o horário e mostra só o que
  conseguiu extrair com segurança.
- Fontes personalizadas usam o adaptador genérico: sites muito dinâmicos
  (conteúdo só via JavaScript) ou com bloqueio podem não render manchetes;
  nesse caso a fonte mostra erro isolado, sem derrubar o feed.
- A tradução usa o modelo do ML Kit baixado sob demanda (precisa de
  internet na primeira vez; depois funciona offline) e é automática,
  podendo conter erros.
- O ícone é genérico (jornal estilizado), sem logos ou marcas dos portais.
- Nada aqui promete publicação: é um protótipo local, sem push para o
  GitHub e sem envio para lojas.

## Estrutura do projeto

```
app/src/main/java/com/abelcrvg/noticiashoje/
├── MainActivity.kt          # abas, lista, leitor, configurações, busca/filtros
└── data/
    ├── NewsModels.kt        # NewsItem, SourceConfig, ArticleBlock/Content
    ├── Sources.kt           # fontes do app
    ├── Adapters.kt          # varredura de homepage/listagens + complementos RSS
    ├── ArticleExtractor.kt  # extração da matéria (JSON-LD/OG/HTML) + cache
    ├── ArticleTranslator.kt # tradução ML Kit no aparelho + detecção de inglês
    ├── ArticleSummary.kt    # resumo extrativo local + tempo de leitura
    ├── NewsGrouping.kt      # agrupamento entre fontes + palavras seguidas
    ├── Briefing.kt          # briefing do dia por editoria
    ├── SearchFilters.kt     # busca avançada: período e texto sem acentos
    ├── ArticleSpeech.kt     # ouvir a notícia (TextToSpeech pt-BR)
    ├── SourceColors.kt      # cor de marca e cor de link por fonte
    ├── KeywordAlerts.kt     # notificação agregada de palavras seguidas
    ├── NetworkErrors.kt     # classificação de erros de rede em pt-BR
    ├── ImageSelection.kt    # foto certa: anti-recomendadas/repetidas
    ├── Stores.kt            # configurações, fontes personalizadas, cache,
    │                        # ler mais tarde/offline, lidas, palavras,
    │                        # histórico de buscas, posições, traduções
    └── NewsRepository.kt    # cache persistente, mesclagem, ordenação
```

## Compilação

Requisitos: JDK 17 ou superior e Android SDK (plataforma 35).

```bash
gradle :app:assembleDebug
```

O APK de depuração é gerado em `app/build/outputs/apk/debug/`.

> Observação: este protótipo foi criado em um ambiente sem Java/Android SDK,
> então o `gradle-wrapper.jar` não pôde ser gerado aqui — só o
> `gradle/wrapper/gradle-wrapper.properties` está no projeto. Rode
> `gradle wrapper --gradle-version 8.9` uma vez na sua máquina (ou abra no
> Android Studio) para gerar o wrapper completo. O workflow do GitHub
> Actions (`.github/workflows/android-apk.yml`) instala JDK 17 + Gradle 8.9
> e publica o artefato `NoticiasHoje-debug-apk` sem depender do wrapper.

## Próximos passos sugeridos

- Testar em aparelho real e ajustar adaptadores e seletores de extração ao
  HTML atual de cada portal (principalmente G1, ge, TecMundo e Voxel).
  Fontes com paywall/login (ex.: TecMundo dentro do Estadão) tendem a
  entregar só o trecho público ou cair no erro com "Ver original".
- Notificações de últimas notícias (opcional, com permissão do usuário).
- Preferência de categorias por usuário e ordenação personalizada.
- Testes unitários dos parsers com HTML de exemplo salvo.
