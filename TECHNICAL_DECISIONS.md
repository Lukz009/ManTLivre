# Decisões técnicas do ManTLivre

Decisões próprias deste fork do Mihon e suas consequências. O plano completo está em
`../docs/arquitetura/2026-12-08-plataforma-de-leitura.md`, fora do repositório.

Cada decisão tem: contexto, decisão, consequências e estado (**vigente**, **substituída** ou **proposta**).

---

## TD-001 — Dois motores de leitura, uma biblioteca

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** o leitor do Mihon trabalha com páginas que são imagens. Livros e documentos precisam de texto,
  seleção, busca, posição no texto, anotações e TTS.
- **Decisão:** o leitor atual (`ui/reader`) continua sendo o motor de quadrinhos, sem mudança de arquitetura.
  Livros e documentos ganham um motor próprio, em módulo separado. Nenhum motor importa o outro. Os dois
  compartilham biblioteca, coleções, histórico, favoritos, estatísticas, pesquisa e backup, através do `domain`.
- **Consequências:** o tipo de conteúdo (quadrinho, livro, documento) fica por obra e decide o motor ao abrir.
  O PDF existe nos dois: no motor de quadrinhos, para PDFs de mangá (páginas como imagem; veja TD-005), e no de
  documentos, com texto.

## TD-002 — Documentos são obras da biblioteca do Mihon

- **Data:** 2026-12-08 · **Estado:** vigente desde a fase 1
- **Contexto:** a biblioteca do Mihon (`manga`, `chapter`, `category`, `history`) já tem coleções
  muitos-para-muitos, histórico com tempo de leitura, estatísticas, pesquisa e backup.
- **Decisão:** um documento é uma linha em `manga` com o `source_id` da fonte de documentos, e o arquivo é o
  único `chapter` dela.
- **Consequências:** não há tabela de documentos paralela, nem sistemas duplicados. O código continua chamando
  tudo de "manga"; a interface mostra "obra" ou "livro". `manga.user_favorite_at` quer dizer "está na
  biblioteca", então o **favorito** do ManTLivre é outra marcação.

## TD-003 — Dados próprios num banco separado

- **Data:** 2026-12-08 · **Estado:** vigente desde a fase 1
- **Contexto:** o SQLDelight exige migrações com números contíguos (`1.sqm` … `21.sqm`). Uma `22.sqm` do fork
  colidiria com a próxima migração do upstream, e o conflito mexeria em dados de usuário.
- **Decisão:** os dados do ManTLivre (status, favorito e, nas próximas fases, tipo de conteúdo, posição no texto,
  anotações e sessões de leitura) ficam em `mantlivre.db`, no módulo `:mantlivre:data`, com seu próprio
  SQLDelight e suas próprias migrações. As consultas são assíncronas como as do upstream, porque o driver AndroidX
  só aceita esse tipo de esquema. **O esquema do banco do upstream não é alterado.**
- **Chave:** cada obra é identificada por `(source_id, url)`, como no backup do upstream, e não pelo `manga.id`.
  O id é recriado numa restauração ou ao remover e adicionar de novo; a chave por fonte e URL não muda.
- **Consequências:** não há chave estrangeira entre os bancos. Uma obra removida da biblioteca mantém seu estado
  no `mantlivre.db` e o recupera ao voltar. As linhas guardam só o que o usuário escolheu (um estado vazio apaga a
  linha), então esses restos são pequenos; uma limpeza de órfãos fica para quando houver dados maiores por obra.
  Os filtros da biblioteca que usam dados próprios juntam os dois lados em memória.

## TD-004 — Convenções de fork

- **Data:** 2026-12-08 · **Estado:** vigente
- **Código novo** fica em módulos `mantlivre:*` ou no pacote `mantlivre.*`. Arquivos do upstream recebem só
  ganchos pequenos (registrar algo, escolher o motor, um item de menu).
- **Pacotes intocáveis:** `eu.kanade.tachiyomi.source.*` (ABI das extensões) e o `namespace`
  `eu.kanade.tachiyomi`. Renomear quebra as extensões.
- **Backup:** campos próprios usam `@ProtoNumber` **≥ 1000**, na raiz (`Backup`) ou nas entradas
  (`BackupManga` e filhos). Backups do Mihon continuam restaurando no ManTLivre, e backups do ManTLivre
  restauram no Mihon, que ignora os campos desconhecidos. Isso é verificado em `BackupRoundTripTest`.
- **Dependências** novas só com licença compatível com Apache 2.0, verificada antes. Código GPL fica em módulo
  opcional e separado (veja o plano de arquitetura, seção de licenças).
- **`CHANGELOG.md`** é o do upstream e não recebe entradas próprias, para não gerar conflito nas sincronizações.
  As mudanças do fork ficam na tabela "Mudanças próprias" do `README.md` do espaço de trabalho.
- **Commits** seguem o estilo do upstream: título no imperativo, em inglês, até 72 caracteres.

## TD-005 — PDF de mangá no motor de quadrinhos com `PdfRenderer`

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** mangás também circulam em PDF, e a fonte local não aceitava o formato.
- **Decisão:** `PdfReader` (`core:archive`) desenha cada página com o `android.graphics.pdf.PdfRenderer` da
  plataforma, com fundo branco, cerca de 1440 px de largura e JPEG 92, e o `PdfPageLoader` entrega as páginas ao
  leitor. A capa da obra é a primeira página, com 600 px de largura.
- **Consequências:** nenhuma dependência nova. O `PdfRenderer` permite uma página aberta por vez, por isso o
  acesso é serializado. PDFs com senha não abrem. Não há texto, busca nem links: isso fica para o motor de
  documentos.

## TD-006 — Pastas de documentos: um arquivo, uma obra, identificada pelo conteúdo

- **Data:** 2026-12-08 · **Estado:** vigente desde a fase 2
- **Contexto:** o usuário escolhe pastas com livros, PDFs e quadrinhos e espera vê-los na biblioteca sem
  adicionar um por um, como no ReadEra. Arquivos mudam de pasta e de nome, e cartões de memória são removidos.
- **Decisão:**
  - `DocumentSource` (id fixo `0x4D4C444F43`) é uma fonte própria, registrada ao lado da fonte local. Cada arquivo
    é uma obra com o próprio arquivo como único capítulo.
  - A URL da obra e do capítulo é a **impressão digital** do arquivo: tamanho + SHA-256 dos primeiros e dos
    últimos 64 KB (`DocumentFingerprint`). A tabela `document_file` do `mantlivre.db` liga a impressão digital
    ao lugar atual do arquivo.
  - As pastas são árvores do SAF com permissão permanente de leitura. A varredura roda ao abrir a biblioteca pela
    primeira vez em cada execução, ao adicionar ou remover pasta e pelo botão "Procurar arquivos novos". Ela só
    calcula a impressão digital de arquivos novos ou alterados (mesmo lugar, tamanho e data reaproveitam a
    anterior).
  - Arquivo novo entra sozinho na biblioteca, na categoria "Documentos" (criada uma vez; se o usuário a apagar,
    os novos vão para a categoria padrão). Uma obra que já existe no banco, inclusive uma que o usuário removeu da
    biblioteca, não é adicionada de novo.
  - Arquivo que a varredura não encontra fica marcado como ausente: a obra continua na biblioteca, com aviso na
    tela da obra e erro claro ao abrir, e volta ao normal quando o arquivo reaparece, em qualquer pasta.
  - PDF, EPUB de imagens e arquivos de quadrinhos abrem no leitor de quadrinhos. Um EPUB que o classificador
    considera livro abre no leitor de documentos (TD-007, TD-008). O formato vem do conteúdo, não da extensão
    (TD-008).
  - Título, autor e descrição vêm do pacote do EPUB; nos outros formatos, do nome do arquivo. A capa fica em
    `filesDir/document_covers`, porque as pastas podem ser só de leitura.
- **Consequências:** mover ou renomear um arquivo preserva progresso, status e histórico. Editar o início ou o
  fim de um arquivo cria outra obra, e a antiga fica como ausente. Dois arquivos idênticos em pastas diferentes
  viram uma obra só. A fonte e a varredura moram no módulo `app` (`mantlivre.feature.documents`), porque usam
  interactors que só existem nele; um módulo próprio fica para quando houver código para compartilhar. Baixar
  capítulos não se aplica a documentos e falha se for tentado.

## TD-007 — Leitor de EPUB de texto com o Readium

- **Data:** 2026-12-08 · **Estado:** vigente desde a fase 3
- **Contexto:** livros de texto precisam de refluxo, temas, tamanho de letra e posição no texto, que o leitor de
  quadrinhos não tem. Escrever um motor de EPUB do zero levaria meses.
- **Decisão:**
  - O motor de documentos usa o Readium Kotlin Toolkit 3.4.0 (BSD-3-Clause): `readium-shared`,
    `readium-streamer` e `readium-navigator`, declarados no módulo `:mantlivre:document-reader` com a versão
    fixa no próprio arquivo de build, sem tocar em `gradle/`. Ficam de fora o módulo LCP (DRM) e o adaptador de
    PDF, que não é mantido; PDF continua no leitor de quadrinhos (TD-005). Só EPUB por enquanto.
  - O Readium só recebe URIs `content://` das pastas de documentos; o leitor não busca nada na rede. Links
    externos do livro abrem no navegador só quando o usuário toca neles.
  - O `readium-navigator` embute uma cópia do PhotoView 2.3.0 idêntica byte a byte à que o leitor de quadrinhos
    usa. Para não haver classes duplicadas, o app declara o PhotoView como `compileOnly` e usa a cópia do
    Readium em tempo de execução.
  - Abrir: o `ChapterLoader` lança `TextDocumentException` para EPUB de texto, venha ele das pastas de
    documentos ou da fonte Local (pasta `local/` e "Abrir arquivo"); o `ReaderActivity` a reconhece no erro de
    carregamento e passa para o `DocumentReaderActivity`. Assim toda entrada que abre um
    capítulo (tela da obra, histórico, "Continuar", atualizações) chega ao motor certo, e esse desvio é o único
    ponto em que o leitor de quadrinhos conhece o de documentos.
  - Posição: o `Locator` do Readium em JSON, na tabela `document_progress` do `mantlivre.db` (migração 2),
    chaveado pela impressão digital do arquivo (calculada ao abrir, para os da fonte Local). O capítulo do Mihon recebe a posição como página
    (`last_page_read`) e fica lido na última página do último recurso (ou no fim dele, no modo rolagem). O
    histórico recebe o tempo de leitura. Nada disso é gravado no modo anônimo.
  - Aparência (tema claro, sépia ou escuro; tamanho do texto; rolagem) fica numa preferência global com o JSON
    do próprio Readium. Até o usuário escolher um tema, o livro segue o modo claro ou escuro do app.
- **Consequências:** os três AARs do Readium somam 3,0 MB e trazem o Media3 (ExoPlayer), que o leitor de EPUB não
  usa. Entre dois builds de depuração arm64 comparáveis o APK passou de 61,6 MB para 65,8 MB (+4,2 MB, sem R8);
  o tamanho do APK de depuração varia vários MB conforme o empacotamento dos `.dex`, e o de release não foi
  medido. As APIs de
  preferências e de toque do Readium são experimentais (opt-in nos arquivos do leitor), então atualizar o
  Readium exige revisar o leitor. O navegador de EPUB do Readium usa WebView: o desempenho depende da WebView do aparelho.
  Uma obra de documento em leitura continua "Não iniciado (automático)" até ser concluída, porque o status
  automático conta capítulos lidos e o documento tem um só; o usuário pode escolher o status à mão.

## TD-008 — Formato pelo conteúdo e EPUB classificado com evidências

- **Data:** 2026-12-08 · **Estado:** vigente desde os módulos A e B da detecção de arquivos
- **Contexto:** a extensão mente (EPUB renomeado `.zip`, arquivo sem extensão) e a regra antiga "uma página com
  mais de 300 caracteres é livro" mandava mangás com página de créditos para o leitor de documentos, ou livros com
  capa e introdução em imagem para o de quadrinhos.
- **Decisão:**
  - `FileIdentifier` lê os primeiros 4 KB e reconhece PDF, ZIP, RAR, 7z e TAR pela assinatura. Num ZIP, a entrada
    `mimetype` ou `META-INF/container.xml` faz dele EPUB; `word/`, `xl/`, `ppt/` e o `mimetype` do OpenDocument
    fazem dele um formato de escritório. MOBI/AZW3, DjVu, CHM, DOC, RTF, FB2, TXT e imagens soltas são
    reconhecidos e nomeados, mas ainda não abrem. O resto é desconhecido. Lê no máximo 8 entradas do ZIP.
  - As pastas de documentos passam a aceitar arquivos sem extensão quando o conteúdo é legível. O
    `DocumentSource` escolhe o leitor pelo conteúdo. "Abrir arquivo" copia para `local/` com a extensão do formato
    real, porque a fonte Local continua indo pela extensão; um formato conhecido mas não aceito mostra o nome dele
    na mensagem.
  - `EpubClassifier` decide entre leitor de quadrinhos e de documentos com, nesta ordem: layout fixo declarado
    (`rendition:layout` ou o `fixed-layout` do Kindle) → quadrinho; nenhuma página com texto → quadrinho; 20 000
    caracteres de texto no total → livro; texto em ao menos 1 de cada 5 páginas → livro; metade das páginas só com
    imagem → quadrinho; o resto → livro, porque o leitor de documentos mostra as imagens e o de quadrinhos perderia
    o texto. A evidência (regra e contagens) vai para o logcat ao abrir.
- **Consequências:** a identificação abre o arquivo mais uma vez na varredura de arquivos novos ou alterados.
  Uma escolha manual por obra ("Abrir como livro/quadrinho", módulo C) ainda não existe: um EPUB classificado
  errado só muda de leitor quando a regra muda. Os limites (20 000 caracteres, 1 de 5, metade) vêm de casos
  conhecidos e podem precisar de ajuste com mais arquivos reais.

## TD-009 — Anotações em uma tabela, com busca FTS5 só nas anotações

- **Data:** 2026-12-08 · **Estado:** vigente desde a fase 4
- **Contexto:** a fase 4 pede destaques, notas, citações, marcadores, uma central com filtros, exportação e busca
  de texto completo que não trave a interface. O leitor de EPUB (TD-007) já tem a posição em Locator JSON por
  impressão digital do arquivo.
- **Decisão:**
  - Marcadores e destaques ficam na tabela `annotation` do `mantlivre.db` (migração 3), chaveada pela impressão
    digital do arquivo como o progresso, então seguem um arquivo movido. Uma nota é um texto opcional em um
    destaque ou marcador, não um tipo próprio; uma citação é um destaque compartilhado ou exportado com título e
    autor. A cor é um ARGB entre seis cores fixas.
  - Cada linha tem `sync_id` (UUID, também o id da decoração no Readium) e exclusão lógica (`deleted_at`), para
    a sincronização da fase 6 distinguir uma exclusão de uma linha nunca vista. Ainda não há limpeza das linhas
    excluídas.
  - A tabela `annotated_document` guarda título, autor e o último par obra/capítulo de cada documento, atualizado
    a cada abertura. Assim a central mostra as anotações de um livro que saiu da biblioteca e abre o livro na
    anotação quando ele ainda está lá.
  - A busca usa a tabela virtual FTS5 `annotation_fts` (texto destacado, nota e capítulo, tokenizador
    `unicode61 remove_diacritics 2`, sem acento e sem caixa), com cópia própria do texto mantida por triggers.
    Por decisão do usuário, só as anotações entram no índice; o texto inteiro dos livros fica para depois. O
    plano previa preencher o índice em segundo plano; como as anotações são curtas, os triggers indexam na
    própria gravação, e a consulta roda fora da thread principal, 250 ms depois que a digitação para. Cada
    palavra digitada vira um termo entre aspas com prefixo (`"palavra"*`), então aspas e operadores do usuário
    são buscados como texto.
  - No leitor, a seleção de texto ganha "Destacar" e "Anotar" (`selectionActionModeCallback`); destaques são
    decorações `Highlight` do Readium, marcados como ativos quando têm nota, e tocar neles abre o editor. O
    marcador da barra marca a posição do Readium em que se está (cerca de uma página).
  - A exportação (Markdown ou TXT) é uma função pura em `:mantlivre:data` e grava o que os filtros da central
    mostram, num arquivo escolhido pelo usuário (SAF).
  - Backup: a posição e as anotações de cada documento vão no campo `backupDocuments` (1000) do `Backup`, fora
    das obras, porque a chave é o conteúdo do arquivo e um livro que saiu da biblioteca continua com suas
    anotações. Seguem a opção "Biblioteca" ao criar e ao restaurar. Vão junto título, autor e as anotações
    excluídas; os ids de obra e capítulo, que são deste aparelho, ficam de fora. Ao restaurar, cada posição e
    cada anotação fica com a versão alterada por último (`updated_at`), então um backup antigo não desfaz
    edições nem volta a posição, e uma exclusão se propaga. Um documento já conhecido aqui mantém título e obra.
- **Consequências:** anotações valem só para EPUB de
  texto; PDF e quadrinhos não têm. Se o Readium mudar a forma do Locator, destaques antigos podem não se
  posicionar; o texto e a nota continuam na central. Os testes de FTS5 rodam no SQLite do JVM (sqlite-jdbc); no
  aparelho vale o SQLite embutido do `androidx.sqlite`, que precisa do teste no aparelho.

## TD-010 — Extensões da biblioteca 1.4 continuam aceitas

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** o fork partiu do `main` do Mihon em `0ea2a8a`. Dois dias antes, o upstream fez o `33e2bf674`, que
  passou a aceitar só extensões da biblioteca 1.6 e a ler a versão apenas do metadado `tachiyomix.extensionLib`.
  Muitos repositórios ainda publicam extensões 1.4, e algumas extensões 1.6 não têm o metadado; no aparelho, todas
  as extensões instaladas apareciam como "Não foi possível carregar".
- **Decisão:** só o `ExtensionLoader.kt` volta ao comportamento da 0.21.3: aceita 1.4 e 1.6, deduz a versão pelo
  `versionName` quando o metadado falta, e lê o nome pelo rótulo do app e o aviso de conteúdo pelo metadado antigo
  `tachiyomi.extension.nsfw`. As telas novas do upstream (aviso de extensão não suportada) ficam, e usam a mesma
  lista de versões. Verificação de assinatura e confiança não mudam.
- **Consequências:** quando o upstream remover a API antiga das extensões, esta reversão conflita na sincronização
  e precisa ser revista; se a API sumir sem conflito, extensões 1.4 podem falhar ao carregar, o que o app já trata
  como "não carregada". Extensões de anime (Aniyomi) continuam incompatíveis: o app só lê mangá.

## TD-011 — Loja de extensões da Keiyoushi adicionada uma vez

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** o Mihon não traz nenhuma loja de extensões; o usuário pediu a da Keiyoushi já presente, podendo
  removê-la. O projeto é pessoal e não é distribuído.
- **Decisão:** a migração `DefaultExtensionStoreMigration` (sempre executada) adiciona
  `https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json` pelo mesmo caminho de "Adicionar loja";
  nome, chave de assinatura e índice (o `index_v2` em protobuf que o `repo.json` anuncia) vêm da rede, nada fica
  fixo no código. A busca roda no escopo do app, fora da cadeia de migrações que a primeira tela espera. Depois de
  adicionada uma vez, uma marca de estado do app (fora do backup) impede readicionar, então removê-la é definitivo
  neste aparelho; sem rede, tenta de novo no próximo início.
- **Consequências:** o primeiro início faz uma requisição ao GitHub. Num aparelho novo, restaurar um backup não
  leva a marca, então a loja é adicionada uma vez lá também. Se o app um dia for distribuído, trazer uma loja de
  terceiros pré-configurada precisa ser reavaliado (conteúdo e marcas das fontes).

## TD-012 — Filtro de origem no Histórico

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** o Histórico mistura documentos, arquivos locais e obras de extensões; o usuário pediu filtros para
  separá-los.
- **Decisão:** a origem vem só do `sourceId` da capa já presente em `HistoryWithRelations`: `DocumentSource.ID` é
  documento, `LocalSource.ID` é local e qualquer outro id é extensão. O filtro roda no `HistoryViewModel`, depois da
  consulta e antes dos cabeçalhos de data, sem alterar o SQL do upstream. A seleção (vários chips, nenhum = todos) fica
  na preferência `mantlivre_history_filter_origins`.
- **Consequências:** uma extensão desinstalada continua contando como extensão. A busca por texto e o filtro se
  combinam. Os chips ficam visíveis mesmo quando o filtro esvazia a lista, para poder desfazê-lo.

## TD-013 — Volumes abertos de fora agrupados por série

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** cada arquivo aberto virava uma obra local própria, e uma série em vários volumes enchia a biblioteca
  de entradas repetidas.
- **Decisão:** `seriesNameOf` corta o nome do arquivo na marca de volume ou capítulo (`Volume 20`, `Vol.`, `v20`,
  `Tomo`, `Capítulo`, `Cap.`, `Chapter`, `#`, ou um número no fim) e o que vem antes é a série. A cópia vai para a
  pasta local dessa série, achada sem diferenciar maiúsculas e espaços, ou criada; cada arquivo segue sendo um
  capítulo, como a fonte local já faz. Sem marca, o arquivo ganha uma obra com o próprio nome, como antes. Um arquivo
  já copiado do jeito antigo continua na obra antiga, para não duplicar a cópia. Ao entrar numa série que já existe,
  o app avisa "Adicionado a <série>".
- **Consequências:** as obras criadas antes disso não são juntadas sozinhas; isso fica para a ação manual "Juntar
  obras". Nomes fora do padrão podem gerar a série errada, e a mesma ação manual corrige.

## TD-014 — Estrela nos capítulos e notas por página

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** o usuário quer marcar um capítulo ou volume e anotar uma página interessante, em obras de extensões,
  locais e volumes abertos de fora.
- **Decisão (estrela):** a escolha do usuário foi reaproveitar o marcador de capítulo do Mihon (`chapters.bookmark`),
  que já tem filtro, ação de deslizar e backup. Só o ícone (estrela da Material Symbols, Apache 2.0) e os textos em
  inglês e pt-BR mudaram; os dados e as chaves de texto são os do upstream.
- **Decisão (notas):** uma nota por página, guardada na tabela `annotation` com o tipo novo `PAGE` (2), sem mudar o
  esquema. `PageNoteKey` coloca a fonte e a URL da obra no lugar do fingerprint (`page:<fonte>:<url>`) e a URL do
  capítulo e a página no locator (`<página>|<url do capítulo>`), para a nota apontar para a mesma página depois de
  reinstalar ou restaurar um backup, quando os ids do banco mudam. Assim a central de Anotações, a busca, a exportação
  e o backup (TD-009) já a incluem. No leitor de mangá, um botão na barra de cima abre a nota da página atual;
  salvá-la vazia apaga a nota. Na central, tocar na nota abre o capítulo naquela página pela chave `page_index`, que o
  leitor já usa para restaurar o estado.
- **Consequências:** a nota segue a URL do capítulo. Uma obra local cujos arquivos mudem de pasta (a futura ação
  "Juntar obras") precisa reescrever essas chaves. Os documentos continuam com os próprios marcadores e destaques.

## TD-015 — Juntar obras locais

- **Data:** 2026-12-08 · **Estado:** vigente
- **Contexto:** volumes e capítulos de uma série chegam como obras separadas na biblioteca (arquivos abertos antes do
  agrupamento da TD-013, nomes diferentes, pastas copiadas). O usuário pediu uma ação para juntá-las sem perder
  progresso, histórico, estrelas, categorias, notas e status, com reversão e sem apagar arquivos.
- **Escopo aprovado:** só obras da fonte local; os arquivos são **movidos** para a pasta da obra final. Juntar só no
  banco não basta: a sincronização de capítulos do Mihon apaga os capítulos cujo arquivo não está na pasta da obra.
- **Decisão (motor):** `MergeLocalWorks` planeja (`MergePlanner`, puro) e executa. A obra-alvo é a que já tem a pasta
  com o nome final, senão a da mesma série, senão a com mais arquivos. As linhas de `chapters` mudam de obra no lugar,
  com os mesmos ids, e o histórico vai junto, então leitura, página, estrela e histórico continuam em cada capítulo.
  Arquivo repetido (mesmo nome, tamanho e `DocumentFingerprint`) não é movido: o progresso das duas cópias é somado
  (lido = OU, estrela = OU, página da leitura mais recente, tempo somado) e fica a cópia da obra-alvo. Nome igual com
  conteúdo diferente ganha " (2)". As obras de origem saem da biblioteca (as linhas ficam, para desfazer), as pastas
  vazias vão para `.mantlivre-merged/<id>/` (oculta da fonte local) e nada é apagado. Status de leitura (o da
  obra-alvo vence) e notas de página (TD-014) passam para a obra final.
- **Decisão (transação):** o banco da biblioteca, o `mantlivre.db` e os arquivos não cabem numa transação só. Um
  diário (`work_merge`, migração 4 do `mantlivre.db`) registra cada passo antes: arquivos (cada movimento marcado),
  transação única na biblioteca, depois status e notas. Falha antes do commit move os arquivos de volta; uma
  interrupção é concluída ou revertida na próxima abertura (`MergeRecoveryMigration`); se status e notas falharem,
  são tentados de novo. As consultas da biblioteca ficam em `LibraryMergeDatabase`, no módulo `data`, que é o dono do
  SQLDelight.
- **Decisão (desfazer):** só a última junção, e só enquanto todos os arquivos movidos estão onde ela os pôs. Desfaz o
  banco primeiro e depois devolve os arquivos, de forma idempotente; o que foi lido depois da junção fica, porque o
  progresso mora em cada capítulo. Uma obra que a biblioteca esqueceu é recriada.
- **Decisão (interface):** na seleção da biblioteca, "Juntar obras" (menu ⋮) aparece com 2 ou mais obras locais
  selecionadas. A tela mostra capa, título, autor, número de capítulos e pasta de cada obra, o nome final editável
  (sugestão: a série mais comum pelos nomes), a escolha de capa e, quando as obras divergem, de autor e descrição, e
  uma prévia com arquivos movidos, repetidos e renomeados. "Desfazer última junção" fica no menu da biblioteca.
- **Decisão (nomes):** `parseFileName` separa volume (`Vol`, `v.`, `Volume`, `Tomo`), capítulo (`Cap`, `Capítulo`,
  `Chapter`, `ch.`) e ambíguo (`#` ou número solto no fim), guarda o número como escrito e descarta o que vem depois
  (o autor). Ao abrir um arquivo, um nome ambíguo só entra numa série que já existe, para `Mob Psycho 100` não virar
  `Mob Psycho`; os outros casos podem ser juntados depois pela ação.
- **Consequências:** obras de extensões não são juntadas (a Migração do Mihon cobre a troca de fonte). Mover arquivos
  em armazenamento SAF pode cair na cópia com verificação de tamanho e remoção da origem. Não há diálogo de
  confirmação na importação; a junção manual cobre os casos ambíguos.

## TD-016 — EPUB sem leitura quadrática e série lida de dentro do arquivo

- **Problema:** abrir um EPUB de texto ficava em carregamento sem fim. O `EpubReader` do Mihon procurava a capa
  juntando as imagens de todas as páginas, e cada página era achada lendo o arquivo desde o começo
  (`ArchiveReader.getInputStream`); o classificador de EPUB (TD-008) fazia o mesmo. Num livro com centenas de
  capítulos isso descompacta o arquivo centenas de vezes.
- **Decisão:** `ArchiveReader.readEntries` lê vários arquivos internos numa só passada (com um stream que ignora
  `close`, porque o Jsoup fecha o que lê). `getImagesFromPages` e `EpubBook.signals` usam essa passada.
  `EpubReader.getCoverImage` pega a capa declarada no pacote (EPUB 3 `cover-image`, EPUB 2 `meta name=cover`) e, sem
  ela, a primeira imagem das 3 primeiras páginas; a fonte local e as pastas de documentos usam esse método.
- **Decisão (classificador):** a leitura das páginas para escolher o leitor para assim que o texto lido passa de
  `BOOK_TEXT_LENGTH` (20 mil caracteres) num EPUB sem layout fixo, porque o resultado já não muda. Caso medido: um
  EPUB de web novel com 3.008 páginas e 23 milhões de caracteres decide "livro" na 3ª página.
- **Decisão (séries):** ao abrir um arquivo, a série gravada dentro dele decide a obra antes do nome: EPUB 3
  `belongs-to-collection` (sem tipo ou do tipo `series`; `set` é ignorado), depois `calibre:series`, e `<Series>` do
  `ComicInfo.xml` nos quadrinhos. É a forma como leitores como o KOReader agrupam livros; a ideia veio de lá, mas o
  código foi escrito do zero, porque o KOReader é AGPL-3.0 e copiar código dele obrigaria a mudar a licença do fork.
- **Decisão (interface):** "Juntar obras" também ganhou botão na barra inferior da seleção, além do menu ⋮.
- **Consequências:** `core/archive` e `LocalSource` passam a divergir do upstream em poucas linhas (risco baixo de
  conflito). Um EPUB de texto sem capa declarada nem imagem no começo fica sem capa. Arquivos entregues como pipe por
  algum app não podem ser mapeados na memória; nesse caso a série volta a ser deduzida pelo nome.
