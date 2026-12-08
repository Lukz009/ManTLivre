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
| `gradlew … spotlessApply` | corrige a formatação |
| `gradlew … :app:assembleDebug` | APKs em `app/build/outputs/apk/debug/` |

## Testes próprios do fork

| Teste | Garante |
|---|---|
| `app/src/test/.../data/backup/BackupRoundTripTest.kt` | dados da biblioteca → criador → bytes → restaurador mantêm obra, capítulos, categorias, histórico, rastreamento e cenários excluídos; opções desmarcadas ficam de fora; campos `@ProtoNumber` ≥ 1000 são ignorados por quem não os conhece |

Do upstream, `BackupStreamTest` cobre a leitura e a escrita do formato em partes.

## O que não é coberto por testes automáticos

- **Restauração no banco** (`RestoreRepository` e o SQLDelight). O teste de ida e volta para no repositório
  simulado. O driver SQLite do projeto é o Android, e não há Robolectric, então testar o banco exige teste
  instrumentado ou um driver JVM. Isso fica para a fase 1, quando o `mantlivre.db` for criado.
- **Leitores.** O leitor de PDF (`PdfReader`, `PdfPageLoader`) depende do `PdfRenderer` da plataforma e só é
  verificado no aparelho.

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
