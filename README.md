[README.md](https://github.com/user-attachments/files/36069556/README.md)
# ManTLivre — espaço de trabalho

Fork independente do [Mihon](https://github.com/mihonapp/mihon). Não é um produto oficial do Mihon.

Esta pasta organiza o desenvolvimento em paralelo do fork e da referência upstream. As regras do projeto estão em [CLAUDE.md](CLAUDE.md).

| Pasta | Uso |
|---|---|
| `upstream/` | Clone de `mihonapp/mihon` usado só como referência. Não se altera código aqui. Serve para comparar versões e revisar commits novos antes de sincronizar. |
| `app/` | Repositório do fork, onde o produto é desenvolvido. Tem só o remote `upstream`, que aponta para o Mihon e serve para receber atualizações. |
| `worktrees/` | `git worktree` de branches do `app/` que precisam ficar abertas ao mesmo tempo (ex.: uma feature e uma branch de sincronização com o upstream). |
| `docs/auditorias/` | Relatórios de auditoria somente leitura (módulos, dependências, matriz de portabilidade, riscos de upstream). |
| `docs/arquitetura/` | Planos de arquitetura e roadmap de funcionalidades (ex.: plataforma universal de leitura). |
| `docs/decisoes/` | Rascunhos de decisões técnicas antes de entrarem no `TECHNICAL_DECISIONS.md` do repositório. |
| `tools/` | Scripts locais do espaço de trabalho (ex.: comparar `upstream/` com `app/`). |

## Estado (2026-12-08)

- `upstream/`: clone de `mihonapp/mihon`, branch `main` no commit `0ea2a8a` (última tag `v0.21.3`). O push está bloqueado (`DISABLED`).
- `app/`: criado a partir do mesmo commit. O remote `upstream` aponta para o Mihon, com push bloqueado. A branch `main` acompanha `upstream/main`, e o trabalho do produto acontece em `develop`. Não há `origin`: é um projeto pessoal que fica só nesta máquina e não será publicado.
- O código é Apache License 2.0 (`LICENSE` no repositório). Não há arquivo `NOTICE` na raiz.
- O upstream traz seus próprios `CLAUDE.md` e `AGENTS.md` (convenções de código). Dentro de `app/` eles valem junto com o `CLAUDE.md` desta pasta.

### Mudanças próprias em `develop`

| Commit | O quê |
|---|---|
| `49df072` | `applicationId` `app.mantlivre` (debug: `app.mantlivre.dev`), nome "ManTLivre" e ícone próprio (livro aberto). O namespace `eu.kanade.tachiyomi` e os esquemas `mihon://` de login dos trackers foram mantidos. |
| `d9d0d89` | A fonte local lê PDF (páginas como imagem, capa da 1ª página). Testado no aparelho em 2026-12-08. |
| `5a95d27` | Teste de ida e volta do backup (`BackupRoundTripTest`). |
| `37d0270` | `TECHNICAL_DECISIONS.md` e `TESTING.md` no repositório. |
| `cbb0711` | Botão "Abrir arquivo" (ícone de pasta na Biblioteca) e "Abrir com → ManTLivre" para PDF, EPUB e quadrinhos: copia para `local/<nome>/`, adiciona à biblioteca e abre o leitor. Testado no aparelho (PDF) em 2026-12-08. |
| `9be86c1` | Fase 1: módulo `:mantlivre:data` com banco próprio `mantlivre.db` (status de leitura e favorito por obra). |
| `b59ec61` | Linha de status (automático ou escolhido) e chip "Favorito" na tela da obra. Testado no aparelho em 2026-12-08. |
| `e4611db` | Filtros de favorito e de status no painel da Biblioteca. Testado no aparelho em 2026-12-08. |
| `d84d983` | Status e favorito entram no backup (campos 1000/1001). Testado no aparelho em 2026-12-08. |
| `cb6577d` | Fase 2: tabela `document_file` e impressão digital dos arquivos (migração 1 do `mantlivre.db`). |
| `94db9c5` | Pastas de documentos (menu ⋮ da Biblioteca): cada PDF, EPUB e quadrinho entra sozinho na categoria "Documentos", com capa; mover o arquivo mantém o progresso; arquivo sumido fica marcado. Ainda não testado no aparelho. |
| `9823612` | Fase 3: tabela `document_progress` para a posição nos livros (migração 2 do `mantlivre.db`). |
| `798d38b` | Leitor de EPUB de texto com o Readium 3.4.0 (TD-007): paginado ou rolagem, sumário, temas claro/sépia/escuro, tamanho do texto, posição salva, histórico e capítulo lido. PDF continua no leitor de quadrinhos. Ainda não testado no aparelho. |
| `d5c4929`, `d0ee8e8` | EPUB de texto da fonte Local também abre no leitor de livros; correção do travamento ao abrir o leitor de livros. |
| `b88f809`, `966430f`, `72a4b8a` | Detecção pelo conteúdo (TD-008): formato pela assinatura, não pela extensão; EPUB classificado como livro ou quadrinho com evidências; formatos ainda não aceitos aparecem com o nome. Ainda não testado no aparelho. |
| `55638ea`, `4c729ed`, `8d61fd8` | Fase 4 (TD-009): tabelas `annotation` e `annotated_document` com busca FTS5 (migração 3 do `mantlivre.db`); no leitor de EPUB, "Destacar" e "Anotar" na seleção, 6 cores, notas, marcador da página e lista de anotações do livro; central "Anotações" (menu Mais) com busca, filtros por tipo, cor e livro, edição, citação compartilhada e exportação em Markdown e TXT. Ainda não testado no aparelho. |
| `e9bfa37ff` | Posição e anotações dos livros entram no backup (campo 1000 do `Backup`), com mesclagem por "alterado por último". Ainda não testado no aparelho. |
| `90fdd58` | Extensões da biblioteca 1.4 voltam a carregar, e a versão é lida pelo número da extensão quando o manifesto não diz (TD-010; desfaz no fork a parte do carregador do `33e2bf674` do upstream). Ainda não testado no aparelho. |
| `bbd2a35` | Loja de extensões da Keiyoushi adicionada uma vez ao abrir o app; se o usuário remover, não volta (TD-011). Ainda não testado no aparelho. |
| `cbe6789` | Filtro de origem no Histórico (Documentos, Local, Extensões), vários ao mesmo tempo e lembrado entre aberturas (TD-012). Ainda não testado no aparelho. |
| `1e0f8dd` | Volumes abertos de fora entram na obra da série (ex.: Vagabond), cada arquivo como capítulo; avisa "Adicionado a ..." (TD-013). Obras antigas ainda não são juntadas. Ainda não testado no aparelho. |
| `c94093b` | Marcador de capítulo aparece como estrela ("Marcar capítulo com estrela", filtro "Com estrela") (TD-014). Ainda não testado no aparelho. |
| `34092da` | Nota por página no leitor de mangá (botão na barra de cima); aparece na central de Anotações (filtro "Páginas"), na busca, exportação e backup, e abre o capítulo na página (TD-014). Ainda não testado no aparelho. |
| `244cc09` | Motor de "Juntar obras" locais (TD-015): move os arquivos para uma pasta, mantém leitura, estrelas, histórico, categorias, status e notas de página; diário no `mantlivre.db` (migração 4) com reversão, recuperação na abertura e desfazer da última junção; pastas vazias arquivadas em `.mantlivre-merged`, nada apagado. 19 testes do motor (incluindo biblioteca grande). |
| `082a4c1` | "Juntar obras" na seleção da biblioteca (menu ⋮, 2+ obras locais): tela com capa, autor, capítulos e pasta, nome final, escolha de capa/autor/descrição e prévia; "Desfazer última junção" no menu da biblioteca. Ainda não testado no aparelho. |
| `63655db` | Nomes de arquivo: separa volume, capítulo e ambíguo (`#`, número solto) e descarta o autor; nome ambíguo só entra numa série existente ao abrir (TD-015). |

### Ambiente de build (validado em 2026-12-08)

- JDK: Temurin 21 em `C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot`.
- Android SDK: `%LOCALAPPDATA%\Android\Sdk`, instalado com `tools/instalar-android-sdk.ps1`. Pacotes: `platforms/android-37.2`, `build-tools/37.0.0` (o AGP também baixou o 36.0.0), `platform-tools`, `ndk/29.0.14206865`.
- O `sdkmanager` agora é um atalho para o Android CLI do Google. Use `cmdline-tools\latest\bin\android.exe --no-metrics sdk install <pacote>`, com `/` no nome do pacote, para não enviar métricas de uso.
- Em um terminal aberto antes da instalação, defina `JAVA_HOME` e `ANDROID_HOME` à mão.

Resultados no código sem alterações (`0ea2a8a`):

| Comando (dentro de `app/`) | Resultado |
|---|---|
| `.\gradlew.bat :app:assembleDebug` | passou; APKs em `app/build/outputs/apk/debug/` |
| `.\gradlew.bat check --continue` | passou (testes unitários, lint e spotless das variantes debug) |

### Atualizar a referência

```powershell
git -C upstream pull --ff-only
git -C app fetch upstream --tags --prune
```
