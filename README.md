# Notícias Hoje (protótipo)

Aplicativo Android que varre as **páginas iniciais públicas** de portais de
notícias e mostra as manchetes em um só lugar, com leitura da matéria
original dentro do app.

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

1. **JSON estruturado embutido** na própria página (JSON-LD e `__NEXT_DATA__`),
   quando existe;
2. **Cards/links (`<a>`) da página inicial**, na ordem em que aparecem —
   essa ordem é o destaque editorial da homepage.

Os itens são deduplicados por URL canônica (sem parâmetros de rastreio) e
ordenados por recência quando há horário, mantendo a ordem de destaque da
homepage como critério seguinte.

RSS, sitemap e Google News RSS são apenas **fallback**: só entram quando a
varredura da homepage daquela fonte falha, é bloqueada ou não rende itens
aproveitáveis. Quando o fallback é usado, a tela avisa.

### Fontes iniciais

A lista fica em `app/src/main/java/com/abelcrvg/noticiashoje/data/Sources.kt`
e é configurável: para adicionar um portal, basta acrescentar um
`SourceConfig` com homepage, sufixo de host, categoria padrão e fallback
opcional.

| Fonte | Categoria | Homepage varrida | Fallback |
| --- | --- | --- | --- |
| G1 | Geral | https://g1.globo.com/ | RSS https://g1.globo.com/rss/g1/ |
| UOL Notícias | Geral | https://noticias.uol.com.br/ | RSS https://rss.uol.com.br/feed/noticias.xml |
| CNN Brasil | Geral | https://www.cnnbrasil.com.br/ | RSS https://www.cnnbrasil.com.br/feed/ |
| Agência Brasil | Brasil | https://agenciabrasil.ebc.com.br/ | RSS https://agenciabrasil.ebc.com.br/rss/ultimasnoticias/feed.xml |
| BBC News Brasil | Mundo | https://www.bbc.com/portuguese | RSS https://feeds.bbci.co.uk/portuguese/rss.xml |
| ge — Globo Esporte | Esportes | https://ge.globo.com/ | Google News RSS `site:ge.globo.com` (não foi encontrado um RSS direto confiável do ge) |
| Tecnoblog | Tecnologia | https://tecnoblog.net/ | RSS https://tecnoblog.net/feed/ |
| Canaltech | Tecnologia | https://canaltech.com.br/ | RSS https://canaltech.com.br/rss/ |
| TecMundo | Tecnologia | https://www.estadao.com.br/tecmundo/ | Google News RSS `site:estadao.com.br/tecmundo` |
| IGN Brasil | Jogos | https://br.ign.com/ | RSS https://br.ign.com/feed.xml |
| GameVicio | Jogos | https://www.gamevicio.com/ | RSS https://www.gamevicio.com/feed/ |
| Voxel | Jogos | https://www.tecmundo.com.br/voxel | Google News RSS `site:tecmundo.com.br/voxel` |

Observações sobre as fontes novas:

- **TecMundo** passou a ficar dentro do portal do Estadão
  (`estadao.com.br/tecmundo`); o endereço antigo redireciona. O adaptador
  exige o prefixo de caminho `/tecmundo` para não misturar outras editorias
  do Estadão. Se a listagem passar a exigir assinatura/login, a fonte falha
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

- Lista de manchetes recentes com imagem de capa (quando a homepage oferece),
  fonte, categoria e horário.
- Filtro por categoria (Geral, Esportes, Brasil, Mundo, Tecnologia, Jogos)
  e por fonte.
- Busca por texto no título, resumo e fonte.
- Atualização manual (botão no topo), com cache em memória de 10 minutos e
  requisições espaçadas entre fontes.
- Tela de leitura com resumo (quando a homepage/feed fornece), fonte e link
  original sempre visíveis, e a matéria completa aberta em WebView dentro
  do app. Também dá para compartilhar e abrir no navegador.
- Favoritos salvos localmente no aparelho (`SharedPreferences`).
- Tema claro/escuro seguindo o sistema.
- Estados de carregando, erro, sem internet e erro isolado por fonte
  (uma fonte fora do ar não derruba as outras).

## Limites e cuidados

- O app **não copia nem republica o texto completo** dos artigos. Ele mostra
  só metadados de manchete (título, resumo curto quando fornecido, imagem de
  capa) e abre a matéria original na WebView, com fonte e link visíveis.
- **Não burla** paywall, login, captcha ou bloqueios. Se um portal bloquear
  ou mudar a estrutura da homepage, aquela fonte mostra erro e usa o
  fallback disponível.
- As requisições usam User-Agent honesto do app, timeouts curtos, cache e
  espaçamento entre fontes. Antes de qualquer uso além de protótipo pessoal,
  revise os termos de uso e o `robots.txt` de cada portal.
- A extração por cards é heurística: mudanças no HTML das homepages podem
  exigir ajuste nos adaptadores (`data/Adapters.kt`).
- Horário e resumo nem sempre estão presentes nos cards da homepage; nesses
  casos o app mostra só o que conseguiu extrair.
- O ícone é genérico (jornal estilizado), sem logos ou marcas dos portais.
- Nada aqui promete publicação: é um protótipo local, sem push para o
  GitHub e sem envio para lojas.

## Estrutura do projeto

```
app/src/main/java/com/abelcrvg/noticiashoje/
├── MainActivity.kt          # tema, telas (lista, leitura/WebView), busca e filtros
└── data/
    ├── NewsModels.kt        # NewsItem, SourceConfig, categorias
    ├── Sources.kt           # lista configurável de fontes
    ├── Adapters.kt          # varredura de homepage + fallback RSS
    └── NewsRepository.kt    # cache, espaçamento, falhas por fonte, favoritos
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

- Testar em aparelho real e ajustar os adaptadores ao HTML atual de cada
  homepage (principalmente G1 e ge).
- Cache em disco para abrir o app já com as últimas manchetes offline.
- Notificações de últimas notícias (opcional, com permissão do usuário).
- Mais fontes configuráveis e preferência de fontes/categorias por usuário.
- Testes unitários dos parsers com HTML de exemplo salvo.
