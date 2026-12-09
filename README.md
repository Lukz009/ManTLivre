<div align="center">

# 📖 ManTLivre

### Mangás, quadrinhos, PDFs e livros num só lugar, no seu Android

Um fork pessoal e independente do **[Mihon](https://github.com/mihonapp/mihon)**, com leitor de livros EPUB, pastas de documentos,
anotações, notas por página, junção de obras e muito mais.

[![Baseado no Mihon](https://img.shields.io/badge/baseado%20no-Mihon-0877d2?labelColor=27303D)](https://github.com/mihonapp/mihon)
[![Licença: Apache-2.0](https://img.shields.io/badge/licen%C3%A7a-Apache--2.0-0877d2?labelColor=27303D)](./LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?labelColor=27303D&logo=android&logoColor=white)](#-instala%C3%A7%C3%A3o)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?labelColor=27303D&logo=kotlin&logoColor=white)](#-como-compilar)
[![Uso pessoal](https://img.shields.io/badge/projeto-uso%20pessoal-946300?labelColor=27303D)](#-sobre-este-projeto)

[Sobre](#-sobre-este-projeto) •
[Funcionalidades](#-funcionalidades) •
[Instalação](#-instala%C3%A7%C3%A3o) •
[Como compilar](#-como-compilar) •
[Créditos](#-cr%C3%A9ditos) •
[Licença](#-licen%C3%A7a)

</div>

---

## 💡 Sobre este projeto

O **ManTLivre** é uma versão do Mihon que eu adaptei para o **meu uso pessoal**. Ele mantém tudo o que o Mihon já faz
(biblioteca, extensões, leitor de mangá, rastreadores, backup) e acrescenta o que eu sentia falta no dia a dia: ler
**PDFs e livros EPUB** na mesma biblioteca, **anotar** o que é interessante e **organizar** volumes que chegam
espalhados.

> [!NOTE]
> Este **não é um produto oficial do Mihon** e não tem nenhuma relação com a equipe dele. O nome, o ícone e o
> identificador do app (`app.mantlivre`) são próprios, então ele pode ser instalado **ao lado** do Mihon sem
> substituí-lo.

**Quem quiser baixar e usar, fique à vontade!** 🙌 Só tenha em mente que é um projeto pessoal: as funcionalidades
seguem o que eu preciso, não há prazos nem garantia de suporte, e algumas novidades ainda estão sendo testadas no
aparelho (veja [Estado do projeto](#-estado-do-projeto)).

> [!IMPORTANT]
> Encontrou um problema? Abra uma *issue* **aqui**. Por favor, **não** reporte problemas deste fork ao Mihon: eles não
> mantêm este código.

---

## ✨ Funcionalidades

### 🧩 Tudo o que vem do Mihon

O ManTLivre parte da versão **0.21.3** do Mihon e mantém tudo que ela oferece:

- **Biblioteca** com categorias, filtros, ordenação e busca.
- **Leitor de mangá** configurável: páginas da direita para a esquerda ou o contrário, vertical, *webtoon*, zoom, gestos e
  pré-carregamento.
- **Extensões** para buscar obras em fontes online, com repositórios que você mesmo adiciona.
- **Leitura local**: pastas com imagens, CBZ, CBR, ZIP, RAR e EPUB de quadrinhos.
- **Atualizações** programadas de novos capítulos e **downloads** para ler offline.
- **Rastreadores**: MangaBaka, MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi e Hikka.
- **Histórico**, temas claro e escuro, **backup** e restauração.

### 🆕 O que o ManTLivre acrescenta

<details open>
<summary><b>📂 Abrir arquivos de qualquer lugar</b></summary>

<br>

- Botão **Abrir arquivo** (ícone de pasta na Biblioteca) para escolher um PDF, EPUB ou quadrinho no aparelho.
- **Abrir com → ManTLivre** a partir de outros apps (gerenciador de arquivos, navegador, mensageiros).
- O arquivo é copiado para a fonte local, entra na biblioteca e o leitor abre na hora.
- Abrir o mesmo arquivo de novo **reaproveita a cópia** que já existe, sem duplicar.
- **Volumes da mesma série ficam juntos**: `Vagabond - Volume 20` e `Vagabond - Volume 21` entram na mesma obra,
  *Vagabond*, cada um como um capítulo. O app avisa: *"Adicionado a Vagabond"*.
- O **formato é reconhecido pelo conteúdo**, não pela extensão. Um arquivo `.cbr` que na verdade é ZIP, ou um arquivo
  sem extensão, abre do mesmo jeito.

</details>

<details open>
<summary><b>📄 PDF na fonte local</b></summary>

<br>

- PDFs de mangá e quadrinhos abrem no leitor de mangá, **página a página como imagem**.
- A **capa** é gerada a partir da primeira página.

</details>

<details open>
<summary><b>📚 Leitor de livros EPUB</b></summary>

<br>

Livros EPUB de texto ganham um leitor próprio, feito com o [Readium](https://readium.org/):

- Modo **paginado** ou **rolagem contínua**.
- **Sumário** para pular entre capítulos.
- Temas **claro, sépia e escuro** e **tamanho do texto** ajustável.
- A **posição de leitura é salva** e aparece no histórico como qualquer outra obra.
- O app **identifica sozinho** se um EPUB é livro de texto ou quadrinho e escolhe o leitor certo.

</details>

<details open>
<summary><b>🗂️ Pastas de documentos</b></summary>

<br>

- No menu ⋮ da Biblioteca, escolha **pastas do aparelho**: cada PDF, EPUB e quadrinho que estiver nelas entra sozinho
  na biblioteca, na categoria **Documentos**, com capa.
- Cada arquivo é reconhecido por uma **impressão digital do conteúdo**: renomear ou mover o arquivo de pasta **mantém
  o progresso**.
- Arquivos que sumiram ficam marcados, em vez de desaparecer com seu histórico.
- As pastas (e subpastas) são verificadas quando o app abre, e o botão **Procurar arquivos novos** faz isso na hora.

</details>

<details open>
<summary><b>🖍️ Destaques, notas e central de Anotações</b></summary>

<br>

- No leitor de EPUB, selecione um trecho para **Destacar** (6 cores) ou **Anotar**.
- **Marque páginas** pela barra de cima e veja a lista de anotações do livro.
- A central **Anotações** (menu Mais) reúne tudo:
  - **busca** em destaques e notas, sem diferenciar acentos nem maiúsculas;
  - **filtros** por tipo (marcadores, destaques, com nota, páginas), por cor e por livro;
  - edição, **compartilhamento** de citações e **exportação** em Markdown ou texto simples.

</details>

<details open>
<summary><b>⭐ Estrela nos capítulos e 📝 notas por página</b></summary>

<br>

- Marque um capítulo ou volume com **estrela** e filtre a lista por **Com estrela**.
- No leitor de mangá, o botão na barra de cima abre a **nota da página atual**. Funciona com obras de extensões,
  locais e arquivos abertos de fora.
- As notas de página aparecem na central de Anotações (filtro **Páginas**), entram na busca e na exportação, e tocar
  numa delas **abre o capítulo naquela página**.

</details>

<details open>
<summary><b>🔗 Juntar obras</b></summary>

<br>

Volumes da mesma série espalhados em várias obras? Junte tudo numa só:

1. Na Biblioteca, selecione **duas ou mais obras locais** e toque em ⋮ → **Juntar obras**.
2. Confira cada obra (capa, título, autor, número de capítulos e pasta).
3. Defina o **nome final** (o app sugere o nome da série) e escolha **capa**, **autor** e **descrição** quando as obras
   forem diferentes.
4. Veja a **prévia**: quantos arquivos serão movidos, quantos são repetidos e quantos serão renomeados.
5. Toque em **Juntar**.

O que fica garantido:

- **Nada se perde**: capítulos lidos, página em que parou, estrelas, histórico, categorias, status de leitura e notas
  de página passam para a obra final.
- **Nenhum arquivo é apagado.** Pastas que ficam vazias vão para uma pasta oculta (`.mantlivre-merged`).
- **Arquivos repetidos** (mesmo conteúdo) ficam numa cópia só, com o progresso das duas somado. Arquivos com o mesmo
  nome e conteúdo diferente são mantidos, um deles com " (2)" no nome.
- Se o app fechar no meio da junção, ela é **concluída ou revertida** na próxima abertura.
- **Desfazer última junção** (menu da Biblioteca) devolve as obras como eram, sem perder o que você leu depois.

O app também entende melhor os nomes de arquivo: separa **volume** (`Vol`, `v.20`, `Tomo`) de **capítulo** (`Cap`,
`Capítulo`, `ch.`) e ignora o autor que vem depois do número. Números ambíguos (`#98` ou um número solto no fim, como em
*Mob Psycho 100*) **não criam uma série por engano**.

</details>

<details open>
<summary><b>🏷️ Status de leitura, favoritos e filtros</b></summary>

<br>

- Cada obra mostra o **status de leitura**: automático pelo progresso (*Não iniciado*, *Lendo*, *Concluído*) ou
  escolhido por você, incluindo *Pausado* e *Arquivado*.
- Chip de **Favorito** na tela da obra.
- **Filtros** por status e por favorito no painel da Biblioteca.
- **Filtro de origem no Histórico**: *Documentos*, *Local* e *Extensões*, combináveis e lembrados entre aberturas.

</details>

<details open>
<summary><b>💾 Backup completo</b></summary>

<br>

O backup do Mihon passa a incluir também os dados do ManTLivre:

- status de leitura e favoritos;
- posição nos livros;
- destaques, notas, marcadores e notas de página.

Ao restaurar, vale a alteração mais recente: uma anotação editada depois do backup não é sobrescrita por uma versão
antiga.

</details>

<details open>
<summary><b>🧱 Extensões</b></summary>

<br>

- Extensões feitas para a **biblioteca de extensões 1.4** continuam funcionando.
- Um repositório de extensões da comunidade (Keiyoushi) é adicionado **uma única vez**, na primeira abertura. Se você o
  remover, ele não volta.

</details>

---

## 📲 Instalação

1. Abra a página de **[Releases](../../releases)** deste repositório.
2. Baixe o APK do seu aparelho. Na dúvida, use o **`universal`**, que funciona em todos. A maioria dos celulares atuais
   usa o **`arm64-v8a`**.
3. Abra o APK e permita a instalação de fontes desconhecidas, se o Android pedir.

*Requer **Android 8.0** ou mais recente.*

> [!TIP]
> O ManTLivre usa um identificador próprio (`app.mantlivre`), então **não substitui o Mihon**: os dois podem ficar
> instalados ao mesmo tempo. Para trazer sua biblioteca, crie um backup no Mihon e restaure no ManTLivre
> (*Mais → Configurações → Dados e armazenamento*).

---

## 🛠️ Como compilar

Você vai precisar de:

- **JDK 21** (por exemplo, [Eclipse Temurin](https://adoptium.net/));
- **Android SDK** com a plataforma e as *build-tools* pedidas pelo Gradle.

```bash
git clone <url-deste-repositório>
cd <pasta-do-repositório>

# APK de teste (instala como "app.mantlivre.dev")
./gradlew :app:assembleDebug

# Testes unitários, lint e formatação
./gradlew check
```

No Windows, use `gradlew.bat` no lugar de `./gradlew`. Os APKs ficam em `app/build/outputs/apk/`.

Mais detalhes em [`TESTING.md`](./TESTING.md). As decisões técnicas de cada funcionalidade estão em
[`TECHNICAL_DECISIONS.md`](./TECHNICAL_DECISIONS.md).

---

## 🧭 Estado do projeto

| Área | Situação |
|---|---|
| PDF na fonte local, **Abrir arquivo**, status, favoritos, filtros e backup de status | ✅ Testado no aparelho |
| Leitor de EPUB, pastas de documentos, anotações e backup das anotações | 🧪 Compila e passa nos testes, falta testar no aparelho |
| Estrela nos capítulos, notas por página, filtro do Histórico, agrupamento por série | 🧪 Compila e passa nos testes, falta testar no aparelho |
| **Juntar obras** e desfazer | 🧪 Motor coberto por testes automáticos (incluindo bibliotecas grandes), falta testar no aparelho |
| Desktop e iOS | 💭 Só em avaliação, sem suporte |

---

## 🔒 Privacidade

- O ManTLivre **não coleta dados**: não tem análise de uso, anúncios nem envio de relatórios de falha. A versão
  compilada deste repositório vem sem telemetria.
- Biblioteca, progresso, anotações e backups ficam **no seu aparelho**, nas pastas que você escolher.
- O app só se conecta à internet para o que você usa: as **extensões** acessam os sites delas, os **rastreadores**
  (AniList, MyAnimeList etc.) recebem o que você sincroniza, e a lista de extensões vem das lojas que você adicionou.
  Cada um desses serviços tem a sua própria política de privacidade.

---

## 🙏 Créditos

Este app só existe graças ao trabalho incrível do **[Mihon](https://github.com/mihonapp/mihon)** e de toda a sua
comunidade. O Mihon continua o **Tachiyomi**, criado por Javier Tomás, e é mantido pelo *Mihon Open Source Project*.
Praticamente tudo o que o ManTLivre faz de leitura, biblioteca, extensões e backup é obra deles. 💙

<a href="https://github.com/mihonapp/mihon/graphs/contributors">
    <img src="https://contrib.rocks/image?repo=mihonapp/mihon" alt="Contribuidores do Mihon" title="Contribuidores do Mihon" width="800"/>
</a>

Se você gostou deste app, considere **apoiar o projeto original**: [mihon.app](https://mihon.app) ·
[GitHub do Mihon](https://github.com/mihonapp/mihon).

Também agradeço a:

- **[Readium](https://readium.org/)**, pelo kit de leitura de EPUB (licença BSD-3-Clause);
- **[Material Symbols](https://fonts.google.com/icons)**, do Google, pelos ícones (Apache 2.0);
- todas as bibliotecas de código aberto das quais o Mihon e este fork dependem, listadas na tela de licenças do app
  (*Mais → Sobre → Licenças de código aberto*).

---

## ⚠️ Aviso

Este aplicativo **não hospeda nenhum conteúdo** e não tem relação com os provedores de conteúdo acessíveis por
extensões. O que você lê, e de onde, é responsabilidade sua. O ManTLivre não contorna *paywalls*, DRM nem nenhum outro
mecanismo de proteção de conteúdo.

---

## 📜 Licença

O ManTLivre é distribuído sob a mesma licença do Mihon, a **Apache License 2.0**. O texto completo está em
[`LICENSE`](./LICENSE). Os arquivos alterados ou criados por este fork estão registrados no histórico do Git e em
[`TECHNICAL_DECISIONS.md`](./TECHNICAL_DECISIONS.md).

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project
Modificações do ManTLivre © 2026 ManTLivre

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>

<div align="center">

Feito com ☕ para uso pessoal, compartilhado para quem quiser.

</div>
