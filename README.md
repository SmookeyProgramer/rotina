# Rotina para Windows e Android · 0.4.0

**Android** · [APK de ensaio em Rust](mobile/dist/Rotina-Android-Rust-0.4.0.apk) · [Instalação e uso no celular](#android-em-rust)

## Windows

Planejamento pessoal offline em português do Brasil. O organograma distribui as horas, a checklist detalha as tarefas e o gerador monta os horários. O aplicativo para Windows x64 foi migrado para Rust. O executável usa o SQLite do Windows e não precisa do Java, de um navegador ou de um servidor.

**Abrir nesta máquina** · Dê dois cliques em [Abrir Rotina.bat](Abrir%20Rotina.bat) ou abra [Rotina.exe](windows/dist/0.4.0/Rotina.exe). Para transportar, extraia [Rotina-Windows-x64.zip](windows/dist/0.4.0/Rotina-Windows-x64.zip). O [instalador opcional](windows/dist/0.4.0/Rotina-0.4.0.msi) instala para o usuário atual. Os pacotes locais não têm assinatura de editor.

**Primeira abertura** · A agenda continua em `%LOCALAPPDATA%\Rotina\rotina.db`. Se o banco estiver no esquema 1 ou 2, o Rotina salva uma cópia `antes-do-Rust-v…db` na mesma pasta antes de atualizar para o esquema 3. Um banco novo recebe cinco categorias e nenhum exemplo. Os dados de teste ficam em pastas separadas. Para atualizar com segurança, feche outras janelas do programa antes de abrir a nova versão.

### Primeiro uso

1. Em **Hoje**, pressione **Ctrl+N** para criar um bloco. Informe início e fim no formato de 24 horas. Um fim anterior ao início representa o dia seguinte. Escolha **Dia completo** para reservar 24 horas.
2. Em **Organogramas**, escolha dia, semana ou mês, distribua os minutos e salve. O gráfico e o tempo livre mudam ao digitar. Se a soma ultrapassar a capacidade, o botão Salvar fica indisponível e a tela mostra o excesso.
3. Cadastre as séries e exceções em **Compromissos fixos**. Use **Ctrl+G** e escolha **Simular**, confira os avisos e escolha **Aplicar ao cronograma**. Gerar do zero descarta edições, travas e reservas após confirmação. Os fixos e os concluídos permanecem.
4. Arraste o título para cima ou para baixo para ajustar o horário por intervalos. Um clique abre o editor. O menu **Opções** permite dividir, duplicar, travar ou registrar o tempo realizado. A caixa à esquerda conclui com a duração planejada. Use **Comparar categorias** para ver as diferenças.
5. **Ctrl+T** retorna a Hoje. Salve as anotações diárias abaixo da programação. **Ctrl+P** abre a revisão do dia ou da semana em exibição. Faça os ajustes na lista e escolha **Salvar PDF** ou **Imprimir**. Aplique ao cronograma somente se quiser gravar títulos, horários e remoções permitidas. A ordem e os nomes de categoria impressos pertencem apenas ao rascunho.

Use **Calendário** para escolher uma data ou digitá-la. Na navegação por teclado, use Tab e Shift+Tab para percorrer os campos, Espaço para acionar controles e Esc para cancelar formulários. Em Ajustes, configure o intervalo de edição e o início da semana.

O [tema Memento Mori e Esto Vir](UX.md) mantém a interface escura no Windows e no Android. O dourado destaca a seção ativa e as ações principais. A agenda preserva as cores das categorias. A impressão e os PDFs continuam com fundo branco.

**Edições pendentes** · Durante a sessão, as anotações e as cotas em edição continuam disponíveis ao salvar os ajustes do calendário. Se mudar o início da semana, volte à configuração anterior para ver as cotas daquela semana. **Copiar para edição** pede confirmação antes de substituir alterações. Ao transferir vínculos entre categorias, o programa soma as cotas já salvas. Salve primeiro as alterações que deseja incluir na soma. Antes de fechar ou restaurar um backup, salve o que quiser conservar.

## Checklist por categoria

1. Salve as cotas em **Organogramas** e abra **Checklist** pelo atalho. No Windows, ela também fica em **Planejamento**.
2. Selecione **Dia**, **Semana** ou **Mês** e a data desejada. Cada categoria mostra o tempo distribuído entre tarefas e a cota salva para o período. Você pode preencher a lista antes de gerar o cronograma.
3. Escolha **Nova tarefa** na categoria ou em **Tarefas avulsas**. Informe um título e, se quiser, uma anotação, um ícone ou a duração. Tanto `90` quanto `1:30` representam uma hora e meia. A duração detalha a cota. Marcar a tarefa altera a checklist e mantém os horários e o tempo realizado.
4. Para rever, editar ou excluir um item, volte à lista do período em que o criou. **Apagar checklist do dia** pede confirmação e exclui somente os itens dessa lista diária. Preserva as listas semanais e mensais, os outros dias, os blocos, as anotações da agenda, as cotas, os fixos e o histórico.

## Compromissos com intervalo

Em **Compromissos fixos → Novo compromisso**, informe o nome, a categoria, as horas e a vigência. Em **Repetir a cada**, digite um número inteiro positivo e escolha a unidade. O fim da vigência é opcional e inclui o último dia.

| Unidade | Como o Rotina determina as datas |
|---|---|
| Dias | Conta dias corridos a partir de **Vigente desde**. |
| Semanas | Marque um ou mais dias de segunda a domingo. A primeira semana segue o início de semana configurado ao criar a série. |
| Meses | Para um compromisso bimestral, informe **2** e selecione **Meses**. O dia de **Vigente desde** determina a data de cada ocorrência. |
| Anos | Usa o dia e o mês da data inicial. |

Se o dia não existir no mês, o compromisso cai no último dia desse mês. A data original volta a valer nos meses seguintes. Depois de salvar, confira até três próximas datas na lista. **Adicionar exceção** permite cancelar uma ocorrência ou mudar seu horário sem deslocar as demais.

Ao editar uma série já iniciada, deixe **Manter o ciclo** marcado para conservar as datas quando mudar apenas o horário ou o título. Desmarque para escolher uma nova data inicial. A programação anterior fica preservada até ontem. Os compromissos semanais de versões antigas mantêm os dias selecionados.

## Imprimir o dia ou a semana

Em **Impressão**, use **Imprimir hoje** para a data local, **Escolher data** para outro dia ou **Imprimir semana** para selecionar uma semana. A prévia, o PDF A4 e o papel usam o mesmo conteúdo. A revisão semanal é de leitura. Se precisar ajustar um bloco, abra a revisão do dia. O horário e a presença dos fixos ficam protegidos. Altere a série ou cadastre uma exceção em **Compromissos fixos**.

A folha inclui as cotas do período, horários, anotações, tarefas, durações, ícones monocromáticos e caixas de conclusão. Tarefas semanais e mensais com data aparecem também na impressão do dia e da semana correspondentes. Uma tarefa semanal sem data aparece uma única vez na semana. Itens mensais sem data continuam na lista do mês. Para imprimi-los, atribua uma data.

## Backup e restauração

1. Em **Ajustes → Backup manual**, selecione **Salvar cópia** e escolha uma pasta local. Dê um nome novo ao arquivo. Ele contém a agenda completa e os ajustes em texto claro, inclusive anotações e horários realizados.
2. Para trocar de aparelho, leve o arquivo `.db` ao destino manualmente. Guarde uma cópia da agenda de destino antes de substituí-la.
3. Selecione **Restaurar de um arquivo** e confira os totais. Para manter a agenda atual, escolha **Cancelar**. **Confirmar** substitui a agenda inteira sem mesclar registros. A aplicação volta a ler os ajustes e os dados restaurados.

O Rotina 0.4.0 importa cópias dos esquemas 1, 2 e 3 de até 64 MiB. Restaurar uma cópia antiga substitui inclusive dados criados em versões posteriores. O esquema 1 não contém tarefas e os esquemas 1 e 2 só incluem a repetição semanal original. Use o botão de exportação. Copiar o banco aberto pelo Explorador pode deixar gravações recentes no arquivo WAL. A exportação é manual. O aplicativo também salva uma cópia de segurança antes de restaurar.

## Desenvolvimento Windows

O [código do Windows](windows/src) é independente do Gradle e do SDK móvel. As migrações em [windows/resources/sql](windows/resources/sql) são empacotadas na compilação. A conexão SQLite pertence a uma thread de trabalho. O backup exige validação do esquema e da integridade do banco. O PDF usa fonte Courier base 14 e codificação WinAnsi. A prévia e a impressão usam a mesma geometria. Caracteres sem representação no PDF geram um aviso.

Para compilar no PowerShell 7 com Rust GNU x64 e as ferramentas de ligação GNU disponíveis, execute na raiz do projeto

```powershell
& '.\windows\Compilar.ps1' -SemRede -Verificar
```

O script usa a ferramenta local em `%LOCALAPPDATA%\RotinaDev\rust` quando disponível. No primeiro build em outro computador, omita `-SemRede` para obter as dependências do Cargo. A geração do MSI usa WiX 3. Para produzir apenas o EXE e o ZIP, passe `-SomentePortatil`.

Com `-Verificar`, o script testa a impressão virtual quando o driver Microsoft Print to PDF está instalado e compara o executável com o conteúdo dos pacotes. Se houver MSI na compilação, confere a versão e os destinos dos atalhos e abre o executável extraído sem instalar o aplicativo. O ensaio usa uma agenda fictícia. As capturas, os PDFs e o relatório `Verificacao.txt` ficam em uma nova pasta `ensaio-*` dentro de `windows/dist/0.4.0`. Para repetir só a verificação dos pacotes já gerados, execute `& '.\windows\Verificar-Pacotes.ps1' -Versao 0.4.0`.

O [relatório de validação](Validacao.md) detalha os testes e limites. Consulte também [as dependências](Dependencias.md). As etapas anteriores documentam o projeto em Java. O desktop legado foi retirado e a publicação no GitHub permanece suspensa.

## Android em Rust

O [APK de ensaio](mobile/dist/Rotina-Android-Rust-0.4.0.apk) reúne ARM64, ARM de 32 bits e x86-64 e requer Android 8.0 ou posterior. O código Rust define as telas, os formulários e as regras, grava os dados, gera os horários e prepara os PDFs. Um adaptador Java usa os controles, o seletor de documentos e a impressão do Android. O aplicativo funciona sem conta e sem internet.

### Instalar e manter sua agenda

1. Se já usa o Rotina, abra a versão atual e salve uma cópia da agenda em uma pasta de sua escolha. Guarde o arquivo `.db` fora da pasta do aplicativo.
2. Transfira o APK para o celular e abra-o no gerenciador de arquivos. Se o Rotina 0.3.0 já estiver instalado, procure a opção **Atualizar**. O pacote continua sendo `br.com.rotina.android`, com código de versão 4 e assinatura local de desenvolvimento.
3. Se o Android recusar a atualização, preserve o aplicativo instalado e o backup. Uma assinatura diferente impede a troca direta. A desinstalação apaga a agenda interna.
4. Ao abrir, confira as datas e as tarefas. O banco continua em `databases/rotina.db`. A atualização dos esquemas 1 e 2 cria uma cópia local antes da migração. Para trazer dados do Windows ou de outro aparelho, use **Mais → Ajustes e backup → Restaurar de um arquivo**. Confira os totais antes de confirmar. Restaurar substitui toda a agenda.

### Usar no celular

A barra inferior reúne as cinco áreas principais. Ao abrir um formulário, **Cancelar** e **Salvar** ficam na base da tela enquanto você percorre os campos. Toque em **‹** para voltar. O aplicativo pede confirmação para descartar as edições pendentes.

| Área | O que fazer |
|---|---|
| Agenda | Toque na data para abrir o calendário. Use **Concluir** para registrar a duração planejada ou **•••** no bloco para registrar outro tempo e ver as opções disponíveis. |
| Horas | Salve as cotas do organograma em minutos ou h:mm. A tela mostra o saldo enquanto você digita. Use **Gerar** para simular e confirmar o cronograma. |
| Lista | Detalhe cada categoria da checklist com tarefas, ícones, duração e observações. Uma tarefa semanal avulsa pode ficar sem data. |
| Fixos | Defina vigência, horário, intervalo em dias, semanas, meses ou anos e exceções. Em semanas, marque os dias desejados. Para repetir de dois em dois meses, escolha **2** e **Meses**. |
| Mais | Acesse categorias, impressão, ajustes, backup e desfazer. Em **Impressão**, escolha hoje, outro dia ou a semana. A revisão diária permite alterar a folha antes de gerar o PDF. |

As agendas ficam separadas no computador e no telefone. Use uma cópia manual para transferi-las. A [validação](Validacao.md) registra o que foi testado e o que ainda precisa de aparelho.

### Compilar e testar a versão Rust

Use PowerShell 7, JDK 17, plataforma Android 36, Build Tools 35.0.0, NDK r28c e Rust com os alvos `aarch64-linux-android`, `armv7-linux-androideabi` e `x86_64-linux-android`. Em outra máquina, defina `JAVA_HOME`, `ANDROID_HOME` e `ANDROID_NDK_HOME`. O script usa o certificado local de desenvolvimento. Para a primeira compilação sem cache, omita `-SemRede`.

~~~powershell
& '.\mobile\Compilar.ps1' -SemRede
& '.\mobile\Testar-Ponte.ps1'
& '.\mobile\Verificar-Apk.ps1'
~~~

O primeiro comando executa os testes locais e compila o APK de ensaio. O segundo exercita a comunicação JNI e reabre a agenda fictícia em outra JVM. O terceiro inspeciona o pacote final e compara sua assinatura com a anterior, se disponível. Os arquivos de desenvolvimento ficam em [mobile](mobile). Consulte [as dependências](Dependencias.md).

Para reproduzir o ensaio de interface com uma agenda fictícia, execute `& '.\mobile\Testar-Interface.ps1' -SemRede -Capturas`. A primeira execução em um computador sem as bibliotecas de teste requer acesso à rede e a omissão de `-SemRede`. As imagens da API 34 ficam em [mobile/dist/interface-api-34](mobile/dist/interface-api-34).

## Referência histórica do Android 0.3.0 em Java

Os comandos e os pacotes abaixo pertencem à versão anterior, preservada para consulta.

O APK otimizado para teste está em `android/build/outputs/apk/ensaio/android-ensaio.apk`. A versão para depuração está em `android/build/outputs/apk/debug/android-debug.apk`. Ambos foram compilados com o SDK oficial 36 e usam a mesma assinatura de desenvolvimento. O APK antigo da pasta `verificacao` é da Etapa 3 e não tem backup. Ainda falta a validação em aparelho físico.

No celular, use **Hoje** para a agenda. Alterne **Dia**, **Semana** e **Mês** no topo. As setas mudam o período e um toque na data abre o calendário. Toque no botão **+** para adicionar um bloco. Um toque longo no título ou o botão de três pontos abre as ações. A caixa de seleção registra a duração planejada, e **Registrar** aceita minutos ou horários reais com fuso.

Em **Plano**, toque em uma categoria para mudar a cota e pressione **Salvar cotas**. **Gerar** abre a simulação. **Mais** contém o menu completo, inclusive categorias, compromissos fixos e ajustes. Em **Imprimir**, toque na página para ampliar. Corrija, mova ou retire itens e escolha **Salvar PDF**. Para manter o arquivo no celular, escolha uma pasta do armazenamento interno no seletor do sistema. Confirme **Aplicar ao cronograma** somente para gravar as alterações permitidas.

### Compilar com o SDK oficial

Use JDK 17, Gradle Wrapper 8.11.1, Android Gradle Plugin 8.10.1 e um SDK devidamente licenciado. As versões seguem a [tabela de compatibilidade do Android](https://developer.android.com/build/releases/agp-8-10-0-release-notes). Consulte os [termos do Android SDK](https://developer.android.com/studio/terms). Os comandos usam o Android CLI de Command-line Tools 24.0 instalado nesta máquina. Em outro ambiente, configure `JAVA_HOME` e `ANDROID_HOME` para as pastas existentes. Com o SDK já preparado, basta executar o script de compilação.

~~~powershell
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = Join-Path $env:LOCALAPPDATA 'RotinaDev\jdk17.0.21_1' }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'RotinaDev\sdk' }
$env:Path = "$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\emulator;$env:Path"
android.exe --no-metrics "--sdk=$env:ANDROID_HOME" sdk install "platforms;android-36" "build-tools;35.0.0" "platform-tools"
& '.\Compilar Android.ps1'
~~~

O [script PowerShell 7](Compilar%20Android.ps1) cria uma cópia de compilação em caminho sem acentos, pois o plugin Android bloqueou o nome da pasta original no Windows. Copia o APK e os relatórios de volta para `android/build` e mostra o diretório temporário usado. Se necessário, indique `-PastaTemporaria C:\dev\builds`. Para verificar apenas a resolução das dependências, use `& '.\Compilar Android.ps1' -ApenasDependencias`. Com o cache já preenchido, acrescente `-SemRede`.

Para gerar também o APK de ensaio com remoção de código e recursos não utilizados, execute `& '.\Compilar Android.ps1' -Otimizado`. Essa variante usa uma chave local de teste. A variante `release` não tem chave de distribuição configurada. Não armazene credenciais no projeto.

Em uma pasta sem acentos, o comando padrão usa diretamente o Wrapper.

~~~powershell
.\gradlew.bat --max-workers=2 -PcomAndroid=true :core:test :android:testDebugUnitTest :android:lintDebug :android:assembleDebug
~~~

### Instalar e iniciar

Com um único aparelho de teste autorizado por USB ou um emulador, execute na raiz do projeto. O [roteiro de validação](Validacao.md) detalha os emuladores para os níveis 26 e 36.

~~~powershell
adb devices
$apk = '.\android\build\outputs\apk\ensaio\android-ensaio.apk'
if (-not (Test-Path -LiteralPath $apk)) { $apk = '.\android\build\outputs\apk\debug\android-debug.apk' }
adb install -r $apk
adb shell am start -W -n br.com.rotina.android/.telas.MainActivity
~~~

As chaves de teste podem ser diferentes. Se o Android recusar a atualização por divergência de assinatura, use outro aparelho ou emulador de teste. Desinstalar uma versão apaga a agenda local.

### Organização do módulo Android

- [Interface e fluxo de impressão](android/src/main/java/br/com/rotina/android/telas), [layout e recursos locais](android/src/main/res) e [manifesto](android/src/main/AndroidManifest.xml).
- [SQLite nativo](android/src/main/java/br/com/rotina/android/sqlite/Banco.java) e [mapeamento comum aos dois bancos](core/src/main/java/br/com/rotina/core/persistencia/BaseSqlite.java). O Android usa `SQLiteOpenHelper`, WAL e um executor dedicado. A conexão JDBC continua exclusiva do desktop.
- [Testes de entrada e seleção de páginas](android/src/test/java/br/com/rotina/android/telas/EntradaTest.java). A impressão entrega o PDF compartilhado ao [PrintDocumentAdapter](https://developer.android.com/reference/android/print/PrintDocumentAdapter). A exportação usa [ACTION_CREATE_DOCUMENT](https://developer.android.com/training/data-storage/shared/documents-files) sem acesso amplo ao armazenamento.
