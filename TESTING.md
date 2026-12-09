# Testes do ManTLivre

## Ambiente nesta máquina

O Gradle encontra sozinho o JRE do Temurin, que não tem compilador, e falha. Defina o JDK e o SDK e desligue a
detecção automática (tudo numa linha, dentro de `app/`):

```powershell
$env:ANDROID_HOME = 'C:\Users\brand\AppData\Local\Android\Sdk'; $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot'; .\gradlew '-Porg.gradle.java.installations.auto-detect=false' '-Porg.gradle.java.installations.paths=C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot' check
```

Troque `check` pela tarefa desejada. Nos exemplos abaixo, `gradlew …` significa essa linha.

## Comandos

| Comando | O que cobre |
|---|---|
| `gradlew … check` | testes unitários, lint e spotless das variantes debug. **Obrigatório antes de cada commit.** |
| `gradlew … :app:testDebugUnitTest --tests 'eu.kanade.tachiyomi.data.backup.*'` | formato e ida e volta do backup |
| `gradlew … :mantlivre:data:testDebugUnitTest` | banco próprio (`mantlivre.db`) e regra de status |
| `gradlew … :app:testDebugUnitTest --tests 'mantlivre.*'` | filtros próprios da biblioteca e detecção de formato |
| `gradlew … spotlessApply` | corrige a formatação |
| `gradlew … :app:assembleDebug` | APKs em `app/build/outputs/apk/debug/` |

## Testes próprios do fork

| Teste | Garante |
|---|---|
| `app/src/test/.../data/backup/BackupRoundTripTest.kt` | dados da biblioteca → criador → bytes → restaurador mantêm obra, capítulos, categorias, histórico, rastreamento e cenários excluídos; opções desmarcadas ficam de fora; campos `@ProtoNumber` ≥ 1000 são ignorados por quem não os conhece; status e favorito do fork voltam, e um backup sem eles não apaga o que está guardado |
| `mantlivre/data/src/test/.../WorkStateRepositoryTest.kt` | status e favorito gravados no SQLite real (driver JDBC em memória): independentes, linha removida quando fica vazia, `putAll` numa transação, ids estáveis |
| `mantlivre/data/src/test/.../ReadingStatusTest.kt` | status automático: nada lido → não iniciado, parte → lendo, tudo → concluído; status escolhido vence |
| `mantlivre/data/src/test/.../DocumentFileRepositoryTest.kt` | arquivo inalterado reaproveita a impressão digital; arquivo movido fica no lugar novo; ausentes são marcados e desmarcados |
| `mantlivre/data/src/test/.../DocumentFingerprintTest.kt` | mesmo conteúdo, mesma impressão digital; mudança no início ou no fim gera outra; leituras certas em arquivos pequenos, vazios e grandes |
| `mantlivre/data/src/test/.../DocumentProgressRepositoryTest.kt` | posição de leitura de documento gravada e substituída pela mais recente |
| `mantlivre/data/src/test/.../MantlivreDatabaseMigrationTest.kt` | um `mantlivre.db` da versão 1 mantém os status e ganha as tabelas de documentos e de posição |
| `app/src/test/java/mantlivre/feature/workfilter/WorkFilterTest.kt` | filtros de status (incluir/excluir, usando o automático) e de favorito |
| `app/src/test/java/mantlivre/feature/detection/FileIdentifierTest.kt` | formato pelo conteúdo, sem olhar a extensão: PDF com lixo antes, EPUB com e sem `mimetype`, ZIP de imagens, RAR/7z/TAR, escritório, MOBI, DjVu, FB2, TXT (inclusive cortado no meio de um caractere), arquivos vazios, danificados e desconhecidos |
| `app/src/test/java/mantlivre/feature/detection/EpubClassifierTest.kt` | mangá, mangá com página de créditos, livro com capa e introdução em imagem, livro com muitas pranchas, layout fixo, casos indecisos e a evidência registrada |

Do upstream, `BackupStreamTest` cobre a leitura e a escrita do formato em partes.

## O que não é coberto por testes automáticos

- **Restauração no banco** (`RestoreRepository` e o SQLDelight). O teste de ida e volta para no repositório
  simulado. O banco do upstream usa o driver Android e não há Robolectric. O `mantlivre.db` é testado com o
  driver JDBC em memória, mas a ligação dele com o app (`MantlivreDatabaseBindings`) só roda no aparelho.
- **Pastas de documentos.** A varredura, as capas, a leitura do EPUB e o aviso de arquivo ausente dependem do
  SAF, do `PdfRenderer` e da libarchive do Android, e são verificados no aparelho.
- **Telas.** A linha de status na obra, os filtros no painel da biblioteca e o efeito deles na lista são
  verificados à mão.
- **Leitores.** O leitor de PDF (`PdfReader`, `PdfPageLoader`) depende do `PdfRenderer` da plataforma, e o de
  EPUB (`DocumentReaderActivity`) do Readium e da WebView; os dois só são verificados no aparelho.

## Teste manual no aparelho

Hoje nenhum aparelho aparece no `adb`, então o APK é instalado à mão.

**PDF na fonte local:** copie uma pasta com PDFs para `<pasta do app>/local/<Obra>/` e confira:
1. a obra aparece em Navegar → Local, com a primeira página como capa;
2. as páginas abrem em todos os modos de leitura, inclusive a página em paisagem;
3. ao reabrir, a leitura continua na página certa;
4. um PDF com senha mostra erro sem fechar o app.

**Abrir arquivo** (ícone de pasta na barra da Biblioteca, ou botão na biblioteca vazia):
1. escolha um PDF ou CBZ: o leitor abre direto e a obra aparece na Biblioteca;
2. escolha o mesmo arquivo de novo: abre a mesma obra, sem criar uma cópia nova em `local/`;
3. escolha um `.txt` ou `.docx`: aparece a mensagem de formato não aceito;
4. sem local de armazenamento configurado: aparece a mensagem com o botão que leva às configurações;
5. num gerenciador de arquivos, toque num PDF e escolha "Abrir com → ManTLivre": o leitor abre.

**Status e favorito** (obra que está na biblioteca):
1. abaixo dos botões da obra aparece "Não iniciado (automático)" e o chip "Favorito";
2. leia um capítulo: passa para "Lendo (automático)"; leia todos: "Concluído (automático)";
3. escolha "Pausado" no menu: fica fixo mesmo lendo mais; "Automático" volta ao cálculo;
4. obra fora da biblioteca não mostra a linha;
5. na Biblioteca, painel de filtros: "Favorito" e cada status filtram a lista (toque de novo para excluir, e de
   novo para limpar), e o ícone de filtro fica destacado enquanto houver um ativo;
6. crie um backup, limpe o status e restaure: status e favorito voltam.

**Pastas de documentos** (menu ⋮ da Biblioteca → Pastas de documentos):
1. adicione uma pasta com PDFs, EPUBs e CBZ/CBR em subpastas: cada arquivo aparece na Biblioteca, na categoria
   "Documentos", com capa e título (EPUB com o título e o autor do livro);
2. um PDF e um CBZ abrem no leitor de quadrinhos; um EPUB de texto abre no leitor de documentos;
3. leia algumas páginas, mova o arquivo para outra subpasta e toque em "Procurar arquivos novos": a obra é a
   mesma, com o progresso;
4. apague um arquivo e procure de novo: a obra continua, com "Arquivo não encontrado" na tela dela;
5. remova uma obra da Biblioteca e procure de novo: ela não volta;
6. feche e abra o app com um arquivo novo na pasta: ele aparece sozinho.

**Leitor de EPUB** (EPUB de texto de uma pasta de documentos):
1. ao abrir pela tela da obra, o livro aparece paginado, com o texto ajustado à tela; tocar nas bordas vira a página;
2. um toque no meio mostra a barra com o título, os botões de sumário e de aparência, e a porcentagem lida
   embaixo; outro toque, ou o voltar, esconde;
3. sumário: tocar num capítulo vai até ele;
4. aparência: claro, sépia e escuro mudam as cores na hora; − e + mudam o tamanho do texto; "Rolar em vez de
   virar páginas" troca para rolagem contínua; tudo continua igual ao abrir outro livro;
5. feche no meio de um capítulo e abra de novo, pela obra e pelo Histórico: volta ao mesmo ponto;
6. gire a tela: continua no mesmo ponto;
7. no Histórico aparece o livro com a hora da leitura; na tela da obra, o capítulo mostra a página;
8. chegue à última página: o capítulo fica lido e o status automático vira "Concluído";
9. com o modo anônimo ligado, leia e feche: nem a posição nem o histórico mudam;
10. um EPUB de imagens e um PDF continuam abrindo no leitor de quadrinhos;
11. um EPUB de texto aberto por "Abrir arquivo", ou posto em `local/`, também abre no leitor de documentos e
    guarda a posição.

**Detecção pelo conteúdo** (o motivo da escolha de leitor aparece no logcat como `… opens as COMIC/BOOK: …`):
1. numa pasta de documentos, um PDF ou EPUB sem extensão aparece na Biblioteca e abre;
2. por "Abrir arquivo", um EPUB renomeado para `.zip` abre como livro, e a cópia em `local/` termina em `.epub`;
3. por "Abrir arquivo", um `.docx` ou `.mobi` mostra "Arquivos DOCX/MOBI ainda não podem ser abertos.";
4. um arquivo danificado (por exemplo, um EPUB cortado ao meio) mostra erro sem fechar o app;
5. um mangá em EPUB com uma página de créditos em texto continua no leitor de quadrinhos;
6. um livro em EPUB com capa e introdução em imagem (como "A República") abre no leitor de documentos.
