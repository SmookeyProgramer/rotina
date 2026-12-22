# Rotina

Planejamento pessoal offline em português do Brasil. Um organograma distribui a cota de minutos de cada categoria. O gerador cria blocos de agenda, respeita compromissos fixos e explica o que não conseguiu alocar. O histórico registra o tempo realmente utilizado.

**Etapa 3 em validação** · O Rotina tem uma versão JavaFX para Windows e uma versão Android em Java com Views XML. Cada aparelho guarda a própria agenda em SQLite. O backup manual, o instalador de distribuição e as medições finais ficam para a Etapa 4.

**Para abrir nesta máquina**, dê dois cliques em [Abrir Rotina.bat](Abrir%20Rotina.bat). A distribuição local já compilada roda sem Gradle. O arquivo do banco fica em `%LOCALAPPDATA%\Rotina\rotina.db`, separado das saídas de build. A primeira abertura cria cinco categorias. Os dados de demonstração são exclusivos dos testes.

### Primeiro uso

1. Em **Hoje**, pressione **Ctrl+N** para criar um bloco. Informe início e fim no formato de 24 horas. Um fim anterior ao início representa o dia seguinte. Escolha **Dia completo** para reservar 24 horas.
2. Em **Organogramas**, escolha dia, semana ou mês, distribua os minutos e salve. O gráfico e o tempo livre mudam ao digitar. Se a soma ultrapassar a capacidade, o botão Salvar fica indisponível e a tela mostra o excesso.
3. Cadastre as séries e exceções em **Compromissos fixos**. Use **Ctrl+G** para simular, confira os avisos e escolha **Aplicar ao cronograma**. Gerar do zero descarta edições, travas e reservas após confirmação. Os fixos e os concluídos permanecem.
4. Arraste o título para cima ou para baixo para ajustar o horário por intervalos. Um clique abre o editor. O menu de três pontos permite dividir, duplicar, travar ou registrar o tempo realizado. A caixa à esquerda conclui com a duração planejada. Use **Comparar categorias** para ver as diferenças.
5. **Ctrl+T** retorna a Hoje. Salve as anotações diárias no painel à direita. **Ctrl+P** abre a revisão do dia selecionado. Faça os ajustes na lista e escolha **Salvar PDF** ou **Imprimir**. Aplique ao cronograma somente se quiser gravar títulos, horários e remoções permitidas. A ordem e os nomes de categoria impressos pertencem apenas ao rascunho.

Na navegação por teclado, use Tab e Shift+Tab para percorrer os campos, Espaço para acionar controles e Esc para cancelar formulários. Em Ajustes, configure o intervalo de edição e o início da semana. O tema acompanha a configuração do Windows ao abrir e ao voltar à janela.

## Executar no Android

O APK de verificação desta máquina está em `android/build/outputs/apk/verificacao/Rotina-teste.apk`. Ele usa uma assinatura de desenvolvimento. A versão de teste foi compilada com os recursos e as classes do Android 14 do Robolectric, com mínimo 26 e alvo 36. O build normal do projeto usa a plataforma 36. O resultado ainda precisa de validação pelo SDK oficial, pelo Lint e em um aparelho. Evite usar esta versão de teste como única cópia de uma agenda importante. O backup ainda não está disponível.

No celular, use **Hoje** para a agenda. Alterne **Dia**, **Semana** e **Mês** no topo. As setas mudam o período e um toque na data abre o calendário. Toque no botão **+** para adicionar um bloco. Um toque longo no título ou o botão de três pontos abre as ações. A caixa de seleção registra a duração planejada, e **Registrar** aceita minutos ou horários reais com fuso.

Em **Plano**, toque em uma categoria para mudar a cota e pressione **Salvar cotas**. **Gerar** abre a simulação. **Mais** contém o menu completo, inclusive categorias, compromissos fixos e ajustes. Em **Imprimir**, toque na página para ampliar. Corrija, mova ou retire itens e escolha **Salvar PDF**. Para manter o arquivo no celular, escolha uma pasta do armazenamento interno no seletor do sistema. Confirme **Aplicar ao cronograma** somente para gravar as alterações permitidas.

### Compilar com o SDK oficial

Use JDK 17, Gradle Wrapper 8.11.1, Android Gradle Plugin 8.10.1 e um SDK devidamente licenciado. As versões seguem a [tabela de compatibilidade do Android](https://developer.android.com/build/releases/agp-8-10-0-release-notes). Consulte os [termos do Android SDK](https://developer.android.com/studio/terms). Os comandos pressupõem a instalação das ferramentas de linha de comando na pasta padrão do Android Studio. Se o SDK já estiver em outro local, preserve o valor correto de `ANDROID_HOME`.

~~~powershell
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$env:Path = "$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:Path"
sdkmanager.bat "platforms;android-36" "build-tools;35.0.0" "platform-tools"
& '.\Compilar Android.ps1'
~~~

O [script PowerShell 7](Compilar%20Android.ps1) cria uma cópia de compilação em caminho sem acentos, pois o plugin Android bloqueou o nome da pasta original no Windows. Copia o APK e os relatórios de volta para `android/build` e mostra o diretório temporário usado. Se necessário, indique `-PastaTemporaria C:\dev\builds`. Para verificar apenas a resolução das dependências, use `& '.\Compilar Android.ps1' -ApenasDependencias`. Com o cache já preenchido, acrescente `-SemRede`.

Em uma pasta sem acentos, o comando equivalente usa diretamente o Wrapper.

~~~powershell
.\gradlew.bat --max-workers=2 -PcomAndroid=true :core:test :android:testDebugUnitTest :android:lintDebug :android:assembleDebug
~~~

### Instalar e iniciar

Com um único aparelho de teste autorizado por USB ou um emulador, execute na raiz do projeto. O [roteiro de validação](Validacao.md) detalha os emuladores para os níveis 26 e 36.

~~~powershell
adb devices
$apk = '.\android\build\outputs\apk\verificacao\Rotina-teste.apk'
adb install -r $apk
adb shell am start -W -n br.com.rotina.android/.telas.MainActivity
~~~

Para o build do SDK oficial, use `$apk = '.\android\build\outputs\apk\debug\android-debug.apk'` antes de instalar. As chaves de teste podem ser diferentes. Se o Android recusar a atualização por divergência de assinatura, use outro aparelho ou emulador de teste. Desinstalar uma versão apaga a agenda local.

### Organização do módulo Android

- [Interface e fluxo de impressão](android/src/main/java/br/com/rotina/android/telas), [layout e recursos locais](android/src/main/res) e [manifesto](android/src/main/AndroidManifest.xml).
- [SQLite nativo](android/src/main/java/br/com/rotina/android/sqlite/Banco.java) e [mapeamento comum aos dois bancos](core/src/main/java/br/com/rotina/core/persistencia/BaseSqlite.java). O Android usa `SQLiteOpenHelper`, WAL e um executor dedicado. A conexão JDBC continua exclusiva do desktop.
- [Testes de entrada e seleção de páginas](android/src/test/java/br/com/rotina/android/telas/EntradaTest.java). A impressão entrega o PDF compartilhado ao [PrintDocumentAdapter](https://developer.android.com/reference/android/print/PrintDocumentAdapter). A exportação usa [ACTION_CREATE_DOCUMENT](https://developer.android.com/training/data-storage/shared/documents-files) sem acesso amplo ao armazenamento.

## Executar no Windows

Na pasta do projeto, usar PowerShell e um JDK 17. Nesta máquina, a cópia portátil do Amazon Corretto fica fora do repositório. O primeiro bloco seleciona essa cópia apenas para o terminal atual. Em outro computador com JDK 17 já configurado, começar pelo segundo bloco.

```powershell
$env:JAVA_HOME = Join-Path $env:LOCALAPPDATA 'RotinaDev\jdk17.0.21_1'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

```powershell
java -version
.\gradlew.bat --version
.\gradlew.bat :core:build :desktop:build :desktop:installDist
.\gradlew.bat :desktop:run
```

Em uma cópia nova, o primeiro build pode baixar o Gradle, JavaFX, SQLite e as bibliotecas de teste. O iniciador chama `:desktop:installDist` se a distribuição estiver ausente. Depois de alterar o código, execute essa tarefa de novo para atualizar o iniciador. O Gradle só inclui Android quando solicitado pela propriedade `comAndroid`. Para testar sem novos downloads após preencher o cache, execute os comandos abaixo.

```powershell
.\gradlew.bat --offline :core:build :desktop:build :desktop:installDist
.\gradlew.bat --offline :desktop:verificarTelas
.\gradlew.bat --offline :core:medir
jdeps -s .\core\build\libs\core-0.1.0.jar
.\gradlew.bat --offline :desktop:run
```

O núcleo pode ser testado isoladamente com `.\gradlew.bat --offline :core:test`. A tarefa `verificarTelas` requer uma sessão gráfica, abre janelas de teste e usa arquivos SQLite temporários. A tarefa `medir` executa os cenários de ensaio do núcleo. Em Linux ou macOS, usar `./gradlew :core:build :desktop:run` com JDK 17. O desktop foi validado apenas no Windows x64.

| Saída local após o build | Conteúdo |
|---|---|
| `core/build/libs/core-0.1.0.jar` | Biblioteca, migração e comandos SQL |
| `core/build/reports/tests/test/index.html` | Relatório JUnit 5 com detalhes de cada caso |
| `core/build/reports/checklist-teste.pdf` | Exemplo de duas páginas, gerado pelos testes |
| `core/build/reports/checklist-medicao.pdf` | Exemplo de uma página, gerado por `:core:medir` |
| `desktop/build/install/Rotina/` | JARs e scripts de desenvolvimento |
| `desktop/build/reports/tests/test/index.html` | Testes de integração com o SQLite real |
| `desktop/build/reports/telas/` | Capturas das nove telas, do formulário e da primeira execução |
| `desktop/build/reports/telas/Checklist.pdf` | Exemplo A4 da agenda de teste do desktop |

Os PDFs usam dados sintéticos para exercitar fonte, acentos, caixa vetorial, margens e paginação. A tarefa `clean` apaga as saídas geradas.

### Wrapper

O projeto inclui os scripts, o JAR e as propriedades do Gradle Wrapper. Para reproduzir a geração com Gradle 8.11.1 instalado, executar o comando a seguir. A soma da distribuição vem do [serviço oficial do Gradle](https://services.gradle.org/distributions/gradle-8.11.1-bin.zip.sha256).

```powershell
gradle wrapper --gradle-version 8.11.1 --distribution-type bin --gradle-distribution-sha256-sum f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6
```

## Estrutura do desktop

- [Janela, adaptador SQLite e telas](desktop/src/main/java/br/com/rotina/desktop). A conexão pertence a um executor dedicado. As consultas usam parâmetros e a gravação em lote acontece em transação. A interface recebe o resultado pela thread do JavaFX.
- [FXML, CSS, mensagens e fontes locais](desktop/src/main/resources/br/com/rotina/desktop). A estrutura principal é carregada por FXML. Os controles dinâmicos, o gráfico e a página A4 são montados em Java.
- [Testes de banco e interface](desktop/src/test/java/br/com/rotina/desktop). As ocorrências de séries são projetadas ao navegar e podem ser registradas ao gerar ou concluir. As mudanças de séries ativas preservam o passado e bloqueiam a perda de ocorrências concluídas.

## O que o núcleo entrega

| Área | Comportamento |
|---|---|
| [Domínio](core/src/main/java/br/com/rotina/core/dominio) e [tempo](core/src/main/java/br/com/rotina/core/tempo) | Categorias, configuração, cotas, recorrência e exceções. Intervalos civis com fim exclusivo. Horários reais com deslocamentos explícitos e parcelas por dia. |
| [Validação](core/src/main/java/br/com/rotina/core/validacao) | Nomes normalizados, bloqueio de exclusão com vínculos, conflitos de séries e de edição manual. |
| [Geração](core/src/main/java/br/com/rotina/core/geracao) | Fonte direta ou derivada, maiores restos, preservação, verificação de colisões, distribuição por dia, janelas e limites de duração. Avisos e saldos por categoria. |
| [Aplicação](core/src/main/java/br/com/rotina/core/aplicacao) | Comparação, divisão, duplicação, reservas de remoção e aplicação transacional de propostas com controle de revisão. |
| [Impressão](core/src/main/java/br/com/rotina/core/impressao) | Rascunho independente, medição Courier, geometria A4 e escritor PDF 1.4 WinAnsi. Texto incompatível é recusado antes da exportação. |
| [Portas](core/src/main/java/br/com/rotina/core/portas) e [SQL](core/src/main/resources/br/com/rotina/core/sql) | Contrato de sessão e transação, migração versionada, 14 consultas e 25 gravações parametrizadas. |
| [Testes e medição](core/src/test/java/br/com/rotina/core) | JUnit 5, dados de teste com semente fixa e medições reproduzíveis na JVM. |

A arquitetura, as decisões de produto e as alternativas de impressão estão no [projeto técnico](Etapa-0.md). Consulte o [inventário de dependências](Dependencias.md) e o [roteiro de validação por plataforma](Validacao.md).

### Contrato dos adaptadores

1. Ativar chaves estrangeiras em todas as conexões. Usar WAL com acesso serializado. O [V001.sql](core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql) integral serve para um banco vazio autônomo. Em uma transação do adaptador, usar `Sql.migracoes(versaoAtual, Sql.VERSAO)`, que preserva os gatilhos e exclui a moldura externa. Atualizar a versão somente quando a migração terminar com êxito.
2. Carregar todas as categorias referenciadas e as cotas candidatas do período. Para o gerador, incluir os dois dias anteriores e o dia imediatamente seguinte para verificar compromissos que atravessam a borda. Fornecer IDs persistidos positivos. Os negativos são temporários e devem receber uma nova chave ao salvar. Validar alterações de série junto com suas ocorrências existentes.
3. Executar a simulação fora da transação de escrita. O resultado apresenta blocos do período e remoções propostas. Se `aplicavel` for falso, manter a agenda original e exibir o diagnóstico. Nesse caso, os contadores de tempo disponível têm valor −1, indicando que não foram calculados.
4. Confirmar perdas previstas e verificar a revisão novamente na transação. Invalidar propostas após gravações de qualquer origem. Cada alteração de cotas, de parcelas reais ou de faixas reservadas deve ser atômica. Atualizar fixos antes de reatribuir blocos não fixos e reunir cotas coincidentes antes de regravá-las.
5. Exibir aos usuários as mensagens localizadas correspondentes aos códigos retornados. As telas fornecem os rótulos do checklist em recursos de idioma. A prévia e a impressão direta usam as posições do modelo de página.

## Verificação em 22/12/2026

- **49 testes do núcleo e 7 do SQLite desktop**. A compilação desses módulos usa Java 17, `-Xlint:all`, `-Werror` e `-proc:none`. O `jdeps` listou somente `java.base` para o JAR de produção do núcleo.
- **5 testes da lógica Android na JVM**. Cobrem datas e horários, diferenças negativas, impressão de uma página escolhida, seleção completa e intervalos sobrepostos. Os ensaios adicionais com Robolectric e o procedimento manual estão em [Validação](Validacao.md).
- O ensaio JavaFX abriu as nove telas, simulou um dia com excesso de fixos e manuais, gravou um bloco pelo formulário, concluiu a atividade e preservou uma anotação pendente. A reabertura confirmou os dados salvos. O iniciador foi exercitado com um banco de teste isolado.
- A execução independente em SQLite 3.54.1 repetiu 60 verificações da estrutura. Também foram preparados os 28 comandos do corpo da migração, as 9 consultas e as 25 gravações. Um ensaio de reatribuição confirmou a preservação dos minutos realizados. Esses ensaios SQL foram executados separadamente dos testes Java.
- O leitor externo `pdfinfo` reconheceu os dois exemplos como PDF 1.4 em papel A4, com uma e duas páginas. Conferir visualmente a prévia, a impressão física e o comportamento em Android nas etapas respectivas.

### Latência observada

Windows x64, Intel Core i3-10110U e 4 GB de RAM. Amazon Corretto 17.0.21.1, Gradle 8.11.1, JVM de medição limitada a 128 MB de heap. A rotina `:core:medir` faz cinco aquecimentos e 20 medições por caso, com `System.nanoTime`. O p95 é a 19ª amostra em ordem crescente. Cada simulação recebe o mês de dezembro de 2026 com três categorias. O cenário saturado distribui toda a capacidade civil. O fragmentado protege um trecho de cada hora. A latência representa o cálculo, incluindo o relatório, sem consultar SQLite nem renderizar a tela.

| Cenário | Blocos | Mediana | p95 | Máximo |
|---|---:|---:|---:|---:|
| Normal, 15 min | 137 | 46,119 ms | 75,205 ms | 76,515 ms |
| Saturado, 15 min | 179 | 32,099 ms | 35,408 ms | 37,641 ms |
| Fragmentado, 15 min | 619 | 55,754 ms | 67,042 ms | 67,575 ms |
| Normal, 5 min | 137 | 50,312 ms | 58,582 ms | 68,285 ms |
| Saturado, 5 min | 179 | 44,322 ms | 45,407 ms | 46,656 ms |
| Fragmentado, 5 min | 558 | 125,220 ms | 152,880 ms | 171,481 ms |
| PDF A4 de 20 itens, 4.863 bytes | 20 | 4,919 ms | 8,996 ms | 14,218 ms |

A medição de PDF inclui layout, serialização, escrita e fechamento do arquivo local. Essas amostras atenderam às metas de 300 ms e 500 ms no ambiente descrito. Ainda faltam medições dos aplicativos empacotados em cada plataforma. O limite de heap usado no ensaio não mede a RAM total do processo.

### Limites e decisões

- O gerador é guloso e determinístico. Uma sobra indica o que o algoritmo não conseguiu encaixar. Não há garantia de solução ótima. Se houver espaço, ele evita deixar um saldo menor que a duração mínima. Cotas de 75 minutos com limites de 30 e 60 podem usar blocos de 45 e 30.
- O exemplo da Etapa 0 foi corrigido após um teste. Ao dividir 105 e 165 minutos semanais por sete com passo 10, os pisos já usam os três passos disponíveis, resultando em 10 e 20 minutos.
- A impressão física, o comportamento com leitores de tela, a fonte ampliada do sistema e a operação em modo avião ainda exigem verificação manual. O build offline utiliza dependências já em cache. O PDF usa Courier base-14 e a prévia usa Liberation Mono nas coordenadas do núcleo. A aparência dos caracteres pode variar ligeiramente. O aplicativo rejeita caracteres fora de WinAnsi na impressão e permite corrigi-los no rascunho.
- Continuam pendentes a validação do APK em Android 26 e 36, o SQLite dos aparelhos e o serviço de impressão do sistema. O backup operacional fica para a Etapa 4.

## Publicação privada

O GitHub é usado somente durante o desenvolvimento. O Git local contém as Etapas 0, 1 e 2 aprovadas. O plugin conectado não oferece criação de repositórios e a CLI local precisa de autenticação. Caso o repositório privado `rotina` ainda não exista na conta correta, estes comandos publicam somente os commits locais. O primeiro é interativo. Nunca colar tokens, senhas ou chaves em arquivos do projeto.

```powershell
gh auth login --hostname github.com --git-protocol https --web
gh auth setup-git
gh auth status
git log -1 --oneline
gh repo create rotina --private --source=. --remote=origin --push
gh repo view --json name,visibility
```

Com o remoto privado já configurado, revisar os arquivos da Etapa 3 e fazer o commit e o envio apenas após sua aprovação.

```powershell
git status --short
git add -- "Compilar Android.ps1" README.md Dependencias.md Validacao.md settings.gradle gradle.properties core/src desktop/src android
git diff --cached --check
git diff --cached --stat
git commit -m "Implementa o Android offline e compartilha a persistência SQLite da Etapa 3"
git push -u origin main
```
