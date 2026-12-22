# Rotina · Dependências

[Voltar à Etapa 0](Etapa-0.md) · Seção E · Dependências de execução dos três módulos

O núcleo em produção usa **zero bibliotecas externas**. A interface e o acesso ao banco ficam nos adaptadores. O download de dependências acontece no build. Os arquivos da aplicação ficam disponíveis localmente desde a primeira abertura.

## O que foi verificado

Os links dos artefatos apontam aos POMs dos repositórios oficiais. Em 22/12/2026, comparei os metadados com os JARs e AARs resolvidos. Valores em kB e MB decimais, arredondados. Os JARs JavaFX usam o classificador `win`. Os totais são somas dos arquivos selecionados, antes de empacotar, remover código ou incluir o runtime Java. Os tamanhos finais de distribuição serão medidos na Etapa 4.

| Grupo | Arquivos consultados | Soma |
|---|---:|---:|
| Desktop, JavaFX e driver | 5 | 21,70 MB |
| Android, incluindo transitivas resolvidas | 10 | 1,30 MB |
| Testes do núcleo e desktop, só na JVM | 7 | 1,16 MB |

## Desktop

| Artefato | Versão | Tamanho | Função e alternativa |
|---|---|---:|---|
| [javafx-controls](https://repo.maven.apache.org/maven2/org/openjfx/javafx-controls/17.0.21/javafx-controls-17.0.21.pom) | 17.0.21 | 2,55 MB | Controles de tela e listas virtuais. Swing exigiria outra interface e perderia o fluxo FXML. |
| [javafx-fxml](https://repo.maven.apache.org/maven2/org/openjfx/javafx-fxml/17.0.21/javafx-fxml-17.0.21.pom) | 17.0.21 | 130 kB | Carrega as telas FXML solicitadas. Montar cenas em Java dispensaria FXML e contrariaria a especificação. |
| [javafx-graphics](https://repo.maven.apache.org/maven2/org/openjfx/javafx-graphics/17.0.21/javafx-graphics-17.0.21.pom) | 17.0.21 | 5,88 MB | Cena, desenho, impressão e binários nativos. Java2D não implementa o contrato de cena dos controles. |
| [javafx-base](https://repo.maven.apache.org/maven2/org/openjfx/javafx-base/17.0.21/javafx-base-17.0.21.pom) | 17.0.21 | 745 kB | Propriedades e coleções observáveis requeridas por JavaFX. As coleções comuns não implementam essas interfaces. |
| [org.xerial:sqlite-jdbc](https://repo.maven.apache.org/maven2/org/xerial/sqlite-jdbc/3.55.0.0/sqlite-jdbc-3.55.0.0.pom) | 3.55.0.0 | 12,39 MB | JDBC e bibliotecas SQLite nativas. O JDK oferece a API JDBC e precisa de um driver SQLite. JNI próprio aumentaria o custo por arquitetura. |

Na Etapa 2, o Gradle confirmou o projeto `core` e os cinco JARs externos desta tabela no classpath de execução. Os arquivos externos totalizaram 21.696.863 bytes no Windows x64. O plugin `application` do Gradle seleciona os módulos JavaFX pela plataforma. O driver abriu e reabriu bancos novos sem SLF4J. Seu JAR original inclui bibliotecas nativas para diversas plataformas. [Projeto Xerial](https://github.com/xerial/sqlite-jdbc)

## Android

O Android usa uma `Activity` da plataforma com Views XML, estados de tela próprios e um adaptador para `RecyclerView`. Isso dispensa AppCompat, Fragment AndroidX e componentes de navegação. O ViewBinding gera o acesso ao layout principal sem processador de anotações do aplicativo. O Gradle resolveu 10 artefatos externos que totalizam 1.298.458 bytes. O grafo de execução não traz Kotlin. [Documentação do ViewBinding](https://developer.android.com/topic/libraries/view-binding)

| Artefato | Versão | Tamanho | Função e alternativa |
|---|---|---:|---|
| [recyclerview](https://dl.google.com/dl/android/maven2/androidx/recyclerview/recyclerview/1.2.1/recyclerview-1.2.1.pom) | 1.2.1 | 393 kB | Lista reciclável solicitada. ListView é nativo, mas não oferece o mesmo contrato de adaptador e atualização por item. |
| [databinding:viewbinding](https://dl.google.com/dl/android/maven2/androidx/databinding/viewbinding/8.10.1/viewbinding-8.10.1.pom) | 8.10.1 | 1,9 kB | Suporte às classes geradas. A busca manual por ID dispensa a biblioteca e perde as referências tipadas exigidas. |
| [core](https://dl.google.com/dl/android/maven2/androidx/core/core/1.3.2/core-1.3.2.pom) | 1.3.2 | 728 kB | Compatibilidade de Views e acessibilidade. O RecyclerView referencia essas classes mesmo com minSdk 26. |
| [customview](https://dl.google.com/dl/android/maven2/androidx/customview/customview/1.0.0/customview-1.0.0.pom) | 1.0.0 | 33 kB | Suporte a Views e estado salvo. A View nativa não substitui os tipos que o RecyclerView importa. |
| [annotation](https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.1.0/annotation-1.1.0.pom) | 1.1.0 | 28 kB | Anotações declarativas usadas pelas bibliotecas. As anotações do JDK têm outros nomes. Sem processador. |
| [collection](https://dl.google.com/dl/android/maven2/androidx/collection/collection/1.0.0/collection-1.0.0.pom) | 1.0.0 | 42 kB | Coleções compactas referenciadas por AndroidX. As equivalentes da plataforma usam outro pacote. |
| [lifecycle-runtime](https://dl.google.com/dl/android/maven2/androidx/lifecycle/lifecycle-runtime/2.0.0/lifecycle-runtime-2.0.0.pom) | 2.0.0 | 9,2 kB | Dependência de Core para ciclo de vida. Os callbacks da Activity não proveem os tipos AndroidX. |
| [lifecycle-common](https://dl.google.com/dl/android/maven2/androidx/lifecycle/lifecycle-common/2.0.0/lifecycle-common-2.0.0.pom) | 2.0.0 | 20 kB | Contratos do ciclo de vida. Exigidos pelo runtime anterior. |
| [arch.core:core-common](https://dl.google.com/dl/android/maven2/androidx/arch/core/core-common/2.0.0/core-common-2.0.0.pom) | 2.0.0 | 11 kB | Estruturas auxiliares do Lifecycle. Não há substituição binária por coleções do JDK. |
| [versionedparcelable](https://dl.google.com/dl/android/maven2/androidx/versionedparcelable/versionedparcelable/1.1.0/versionedparcelable-1.1.0.pom) | 1.1.0 | 31 kB | Serialização versionada usada pelo Core. O Parcelable nativo tem outro contrato. |

**Escolha do RecyclerView**. A restrição a Kotlin abrange a biblioteca padrão dentro do APK. A [versão 1.2.1](https://developer.android.com/jetpack/androidx/releases/recyclerview#1.2.1) tem um grafo pequeno sem Kotlin. A [1.3.2](https://dl.google.com/dl/android/maven2/androidx/recyclerview/recyclerview/1.3.2/recyclerview-1.3.2.pom) inclui [poolingcontainer 1.0.0](https://dl.google.com/dl/android/maven2/androidx/customview/customview-poolingcontainer/1.0.0/customview-poolingcontainer-1.0.0.pom), que declara `core-ktx` e `kotlin-stdlib`. A versão adotada abre mão de correções posteriores. Verificar rolagem, acessibilidade e restauração de estado nos aparelhos de destino.

### Ferramentas do ensaio da Etapa 3

O SDK oficial não estava instalado. Para testar os fontes localmente sem aceitar a licença em nome do usuário, usei as ferramentas a seguir fora do aplicativo. A compilação normal pelo Gradle continua configurada para a API 36. Os testes em JVM usam JUnit 5 no projeto. A simulação separada de Activity usa [Robolectric 4.13](https://robolectric.org/configuring/) em modo offline com JUnit 4.13.2 e dependências de ensaio, 37,14 MB ao todo, mais a imagem de classes abaixo.

| Artefato local de ensaio | Tamanho medido | Finalidade |
|---|---:|---|
| [android-all 14-robolectric-10818077](https://repo.maven.apache.org/maven2/org/robolectric/android-all/14-robolectric-10818077/) | 137,67 MB | Classes e recursos do Android 14 para a JVM, sem o SDK oficial. O JDK sozinho não fornece Views, SQLite Android ou PrintManager. |
| [AAPT2 8.10.1-12782657](https://dl.google.com/dl/android/maven2/com/android/tools/build/aapt2/8.10.1-12782657/aapt2-8.10.1-12782657.pom) | 2,10 MB | Compila e vincula recursos Android e inspeciona o manifesto binário. O compilador Java não processa esses recursos. |
| [R8 8.10.24](https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.10.24/r8-8.10.24.pom) | 18,03 MB | D8 converte as classes em DEX para Android. O javac gera bytecode para a JVM. |

O gerador de ViewBinding e o verificador de assinatura vieram dos componentes de desenvolvimento do AGP 8.10.1. A prévia usa uma cópia local da Liberation Mono, com licença incluída no APK. O restante da interface Android usa a tipografia do sistema.

SQLite, `java.time` nas APIs disponíveis desde 26, impressão, seletor de arquivos e desenho são da plataforma, com **0 bytes de biblioteca adicional**. O [Android lista SQLite 3.18 para API 26](https://developer.android.com/reference/android/database/sqlite/package-summary) e pode haver variação do fabricante. Sem permissão de rede ou de armazenamento amplo.

## Testes em JVM

Usar apenas Jupiter API para compilação de testes, Jupiter Engine e Platform Launcher em tempo de teste. Usar laços sobre tabelas de casos se bastarem. Evita o módulo de parâmetros, Mockito, banco e interfaces gráficas no classpath do núcleo. [Manual JUnit 5.12.2](https://docs.junit.org/5.12.2/user-guide/index.html)

| Artefato | Versão | Tamanho | Função e alternativa |
|---|---|---:|---|
| [junit-jupiter-api](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter-api/5.12.2/junit-jupiter-api-5.12.2.pom) | 5.12.2 | 233 kB | Define testes e asserções. O `assert` da JVM não oferece descoberta nem relatórios por caso. |
| [junit-jupiter-engine](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter-engine/5.12.2/junit-jupiter-engine-5.12.2.pom) | 5.12.2 | 292 kB | Executa os testes Jupiter. A API sozinha não os executa. |
| [junit-platform-launcher](https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-launcher/1.12.2/junit-platform-launcher-1.12.2.pom) | 1.12.2 | 208 kB | Integra o motor ao executor do Gradle com versão explícita. Evita depender do lançador embutido. |
| [junit-platform-commons](https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-commons/1.12.2/junit-platform-commons-1.12.2.pom) | 1.12.2 | 152 kB | Utilitários internos que a reflexão padrão não substitui diretamente. |
| [junit-platform-engine](https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-engine/1.12.2/junit-platform-engine-1.12.2.pom) | 1.12.2 | 256 kB | Contratos de descoberta e execução consumidos pelo motor Jupiter. Sem equivalente no JDK. |
| [apiguardian-api](https://repo.maven.apache.org/maven2/org/apiguardian/apiguardian-api/1.1.2/apiguardian-api-1.1.2.pom) | 1.1.2 | 6,8 kB | Anota a estabilidade das APIs JUnit. O JDK não define a anotação esperada. |
| [opentest4j](https://repo.maven.apache.org/maven2/org/opentest4j/opentest4j/1.3.0/opentest4j-1.3.0.pom) | 1.3.0 | 14 kB | Representa falhas estruturadas. Um AssertionError simples não contém os mesmos dados. |

## Ferramentas de construção e recurso gráfico

| Item | Versão | Tamanho | Uso e alternativa |
|---|---|---:|---|
| [Gradle bin](https://services.gradle.org/distributions/gradle-8.11.1-bin.zip) | 8.11.1 | 136,92 MB | Wrapper reproduzível e coordenação dos módulos. `javac` isolado não executa as tarefas Android. |
| [Android Gradle Plugin](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/8.10.1/gradle-8.10.1.pom) | 8.10.1 | 12,97 MB | Apenas o JAR principal do plugin. Compila recursos, gera bindings, executa D8/R8 e monta o APK. Ferramentas manuais exigiriam reproduzir essas etapas. |
| [Liberation Mono Regular](https://github.com/liberationfonts/liberation-fonts/releases/tag/2.1.5) | 2.1.5 | 319.508 bytes | Prévia e impressão direta com avanço fixo compatível com a grade do núcleo. A fonte monoespaçada padrão varia conforme o sistema. |
| [Liberation Sans Regular e Bold](https://github.com/liberationfonts/liberation-fonts/releases/tag/2.1.5) | 2.1.5 | 825.168 bytes no total | Textos, campos e títulos em PT-BR. Empacotar as duas faces evita depender das fontes instaladas e da síntese de negrito. [Licença SIL OFL 1.1](desktop/src/main/resources/br/com/rotina/desktop/fontes/LICENSE) |

Pré-requisitos da máquina de build, fora dos totais de bibliotecas do produto, são JDK 17 atualizado e, somente para Android, plataforma 36 com Build Tools 35.0.0 e Platform Tools. Variam por fornecedor e sistema. O Gradle e o AGP podem usar Kotlin internamente. A restrição proposta vale para fontes, arquivos Gradle em Groovy e artefatos de execução do aplicativo. [Compatibilidade oficial do AGP 8.10](https://developer.android.com/build/releases/agp-8-10-0-release-notes)

Na etapa de cada plataforma, registrar a árvore resolvida e comparar com estas tabelas antes de aceitar o build. Reavaliar qualquer binário adicional, inclusive os inseridos pelo plugin. Os comandos estão no [plano de validação](Validacao.md).
