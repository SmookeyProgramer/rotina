# Rotina · Validação e plano de testes

## Interface Memento Mori e Esto Vir

O [plano de UX](UX.md) descreve as prioridades e as cores. Os ensaios usaram agendas fictícias. Os arquivos abaixo foram gerados localmente.

| Plataforma | Imagens para conferência |
|---|---|
| Windows, janela inicial | [Agenda](windows/dist/0.4.0/ensaio-20261222-235030-651/Tela-00.png) · [Organogramas](windows/dist/0.4.0/ensaio-20261222-235030-651/Tela-04.png) · [Checklist](windows/dist/0.4.0/ensaio-20261222-235030-651/Tela-05.png) |
| Windows, janela mínima | [Agenda](windows/dist/0.4.0/compacto-20261222-235101-071/Tela-00.png) · [Formulário](windows/dist/0.4.0/compacto-20261222-235101-071/Tela-10.png) · [Impressão](windows/dist/0.4.0/compacto-20261222-235101-071/Tela-08.png) |
| Android, telefone simulado | [Agenda](mobile/dist/interface-api-34/agenda-360.png) · [Organogramas](mobile/dist/interface-api-34/horas-320.png) · [Checklist](mobile/dist/interface-api-34/tarefas-360.png) |
| Android, telas largas simuladas | [Agenda](mobile/dist/interface-api-34/agenda-800.png) · [Compromisso fixo](mobile/dist/interface-api-34/fixo-840.png) |

O Windows gerou 12 capturas em cada tamanho de janela, 1150 × 755 e 890 × 555 pontos. O comando de ensaio aceita `--ensaio "caminho-para-uma-pasta-nova" --compacto` para reproduzir o segundo tamanho. A tela de impressão manteve a página branca.

O [teste Android](mobile/tests/InterfaceTest.java) usa o Robolectric e a biblioteca Rust local nas APIs 26 e 34. O fluxo passa pela criação de um bloco, mudança do período, edição de cotas, conclusão de uma tarefa, impressão, seleção da unidade de repetição e descarte de um formulário. Ele verifica controles em larguras de 320, 360, 600, 800 e 840 dp. A verificação compara os limites dos controles com as margens internas e mede os botões e campos de texto contra o mínimo de 48 dp.

As capturas da API 34 usam a atividade e os controles do app com o tema base escuro do Android. Elas mostram o conteúdo da janela, sem as barras de sistema. A avaliação em dispositivo físico continua pendente.

## Android 0.4.0 em Rust

O [APK de ensaio](mobile/dist/Rotina-Android-Rust-0.4.0.apk) usa o mesmo identificador da versão 0.3.0. Os ensaios foram locais, com agendas sintéticas. A versão anterior e os dados pessoais ficaram preservados.

### Ensaios no computador

- Os 24 testes Rust da biblioteca móvel passaram. Os [testes do celular](mobile/src/flows.rs) percorrem as nove telas principais, salvam cotas, conferem o limite de horas, preenchem a checklist, simulam, regeneram e apagam um dia sem alterar as outras listas ou os horários.
- Uma agenda do esquema 2 com a tabela `android_metadata` e uma anotação foi aberta pelo código do celular. O migrador criou uma cópia antes de atualizar a estrutura. A nota original continuou acessível após a migração.
- Foram comparados o texto da prévia e o conteúdo dos PDFs. Uma tarefa semanal sem data apareceu uma vez na semana e ficou fora da folha do dia. O teste de uma série bimestral conferiu a primeira e a última ocorrência, um mês intermediário, uma exceção e uma data após o fim. A revisão rejeitou a remoção e a mudança de horário do compromisso protegido.
- O [ensaio JNI](mobile/Testar-Ponte.ps1) usou a biblioteca Rust compilada para Windows e duas execuções da JVM. Ele verificou anotações, tarefas, acentos, cotas, PDF e a reabertura do banco. No caso de um símbolo ausente da fonte padrão, o Rust enviou as instruções de desenho para o Android. A renderização com as fontes do aparelho depende de teste em Android.
- A suíte Windows passou nos 23 testes de lançamento, incluindo o de impressão virtual.

### Conferência do pacote

O [verificador](mobile/Verificar-Apk.ps1) confirmou que o APK de 4.268.792 bytes tem o mesmo pacote `br.com.rotina.android` e o mesmo certificado do APK 0.3.0 de ensaio. O código da versão subiu de 3 para 4. O Android mínimo é a API 26 e o alvo é a API 36. O manifesto não solicita permissões. O pacote passou na verificação de assinatura e no alinhamento ZIP.

O verificador extraiu do APK as bibliotecas para `arm64-v8a`, `armeabi-v7a` e `x86_64`. Em todas, confirmou a arquitetura, a entrada JNI, o alinhamento ELF de 16 KiB e as dependências nativas. O código das telas Java da versão anterior ficou fora do DEX. Consulte o [relatório local com o SHA-256](mobile/dist/Verificacao.txt).

### Conferências pendentes em aparelho

Não houve instalação em celular ou emulador. Em um dispositivo de teste com uma agenda fictícia, conferir a atualização sobre a versão 0.3.0, a abertura sem conexão, os controles de toque e teclado, a rotação, a leitura por TalkBack, as fontes ampliadas, os diálogos do sistema e a volta do seletor de documentos. Na impressão, conferir a visualização de caracteres especiais, páginas selecionadas e a saída em papel. O pacote tem assinatura de desenvolvimento.

## Windows 0.4.0 em Rust

A suíte em [windows/src/tests.rs](windows/src/tests.rs), [app.rs](windows/src/app.rs), [edit.rs](windows/src/edit.rs) e [native.rs](windows/src/native.rs) passou nos 23 testes de lançamento com o driver Microsoft Print to PDF. O ensaio em [trial.rs](windows/src/trial.rs) gerou dois documentos A4 e doze capturas das dez telas, do formulário e da revisão adicional.

- A comparação com o gerador Java usou [48 agendas de referência](windows/geracao-referencia.tsv). Os identificadores das categorias, as datas, os horários e as durações de todos os blocos coincidiram. Foram três tipos de período, quatro passos e quatro distribuições de cotas.
- Foi testada a abertura de bancos dos esquemas 1, 2 e 3. Uma cópia local do esquema 2 foi migrada para o 3. Os dados lidos após a migração coincidiram com os da cópia de segurança. O arquivo original permaneceu intacto. Os testes opcionais com cópias externas usam a variável `ROTINA_AMOSTRAS` apontando para uma pasta de teste com `java.db` e `local.db`.
- A versão anterior leu dois arquivos de ensaio produzidos pelo Rust. Houve verificação de troca de arquivo após a prévia de restauração e de alteração da agenda por outra conexão.
- O ensaio incluiu intervalos diários, semanais, mensais e anuais, vigência, cancelamento e conflito futuro, horários de verão, blocos noturnos, cotas, reservas, tarefas, desfazer, rascunhos de impressão e paginação.
- Os três testes em [app.rs](windows/src/app.rs) verificam a preservação de anotações e cotas ao mudar o calendário e desfazer, o tratamento das edições na transferência de categorias e o descarte seletivo ao salvar ou restaurar. A transferência de 60 para 90 minutos resultou em 150 minutos e preservou o rascunho de outra categoria.
- O [verificador de pacotes](windows/Verificar-Pacotes.ps1) confirmou por SHA-256 que o ZIP e o MSI contêm o mesmo executável da distribuição portátil. A versão e os destinos dos atalhos do menu Iniciar e da área de trabalho foram conferidos no MSI. Tanto o portátil quanto o programa extraído pelo Windows Installer abriram com o PATH restrito às pastas do Windows. O relatório de cada ensaio inclui os hashes dos arquivos verificados.
- A extração administrativa não testa a instalação, a criação efetiva de atalhos ou a desinstalação. A impressão em papel também não foi executada. O aviso ICE91 do WiX corresponde à instalação por usuário.

Para repetir os ensaios no Windows, execute `& '.\windows\Compilar.ps1' -SemRede -Verificar`. Os resultados abaixo registram as versões históricas em Java.

## Rotina 0.3.0 · Checklist e repetição por intervalo

O [guia de uso](README.md) descreve a atualização, o backup e os novos controles. Os resultados da [Etapa 4](Etapa-4.md) referem-se à versão 0.1.0. O SDK 36 está instalado e foi usado na compilação offline.

| Verificação | Resultado |
|---|---|
| Testes do projeto | 59 do núcleo, 20 com SQLite no Windows e 5 da lógica Android. Todos os 84 passaram, sem testes ignorados. |
| Migração e backup | Bancos de teste dos esquemas 1 e 2 atualizados e restaurados no esquema 3. A repetição semanal antiga e as tarefas da versão 2 foram preservadas. |
| Interface Windows | Duas execuções consecutivas do percurso das dez telas. Cadastro de tarefa e compromisso a cada dois meses, conferência das próximas datas e comparação dos textos da prévia com o modelo de impressão. |
| PDF | Os dois exemplos em `desktop/build/reports/telas` foram renderizados e inspecionados. Cada um tem uma página A4. A reunião bimestral ocorre uma vez e a tarefa semanal sem data aparece apenas na semana. |
| Android | Compilação offline, verificação das assinaturas de teste e lint com zero erros e cinco avisos. Há um aviso de dependência, dois de layout e dois de construtores de componentes visuais. |
| Ensaios locais complementares | Seis cenários em Robolectric, API 34 simulada, separados da suíte Gradle. Incluem edição e exclusão da checklist, PDF semanal, um compromisso bimestral com mês intermediário livre e backup Windows → Android → Windows. |
| Pacote Windows | Uma abertura com agenda de teste nova levou 5,187 s até o campo Anotações, acima da meta de 2,5 s. Pico de 185.294.848 bytes no processo da janela. O MSI foi gerado e teve a versão conferida, sem instalação. |

Permanecem pendentes os testes com celular físico, impressão em papel e instalação pelo MSI. Não foram usados dados pessoais nos ensaios.

### Como repetir a conferência

1. Em uma agenda de teste, salve cotas de um dia e de uma semana. Crie uma tarefa diária com duração, anotação e ícone e outra semanal sem data. Marque a primeira e gere novamente os horários.
2. Em **Compromissos fixos**, crie uma série em 31 de dezembro de 2027 a cada dois meses. Confira 29 de fevereiro e 30 de abril de 2028 e a ausência de uma ocorrência em janeiro. Cancele abril e confira 30 de junho. Altere só o horário mantendo o ciclo.
3. Compare as prévias diária e semanal com os PDFs. Confirme que o compromisso aparece uma vez na data prevista e que seu horário está protegido. Verifique o estado das caixas e a tarefa sem dia definido.
4. Cancele a exclusão da lista diária e reabra a tela. Depois confirme a exclusão e confira as tarefas de outros períodos, os fixos e o tempo realizado.
5. Exporte uma cópia e restaure em outra agenda de teste. Confira as próximas datas da série, as exceções e as tarefas. Os testes integrados de banco estão em [ChecklistTest](desktop/src/test/java/br/com/rotina/desktop/sqlite/ChecklistTest.java) e os testes de calendário em [RepeticaoTest](core/src/test/java/br/com/rotina/core/RepeticaoTest.java).

> As seções de planejamento registram o estado da Etapa 0 antes da implementação. Para executar os módulos, consultar os resultados atuais ou publicar a partir do Git já inicializado, siga o [README](README.md).

[Voltar ao projeto técnico](Etapa-0.md) · [Esquema executável](core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql) · [Dependências](Dependencias.md)

## 1. Evidências obtidas

Foram usados bancos descartáveis e apenas dados sintéticos. O SQLite 3.54.1 disponível no Node.js 26.15.1 executou o arquivo integral. O ensaio de integridade usou memória. O ensaio de tamanho usou um arquivo temporário em disco com WAL, removido após a medição.

| Verificação | Resultado observado |
|---|---|
| Estrutura | 10 tabelas, 7 índices explícitos, 6 gatilhos, 3 visões e `user_version = 1` |
| Primeira abertura | 5 categorias, segunda-feira e 15 minutos |
| 60 asserções sobre o SQL | Todas passaram. Incluem os seis limites de capacidade, inserção e atualização, chaves, restrições de tipo, colisão, exceção, parcelas reais e reversão de transação. |
| Calendário | Aceitou 40.320, 41.760, 43.200 e 44.640 min nos meses de teste. Rejeitou 29/02/2026 e uma semana iniciada na terça com segunda configurada. |
| Virada do ano | Aceitou 23h–07h seguido de 07h–08h. Rejeitou início às 06h59 e colisão inserida a partir da véspera. |
| Conclusão | Um bloco sem parcelas retornou pendente e total nulo. Com uma parcela de 0 min, retornou concluído e total zero. Duas parcelas de 60 e 420 totalizaram 480. |
| Proteção | O banco recusou apagar categoria vinculada, compromisso materializado ou bloco com realizado. A reversão de uma exclusão de organograma recuperou seus itens. |
| Plano de consulta | A consulta de conflitos por ID usou a chave primária para o bloco e `blocos_por_inicio` para o intervalo de vizinhos. |
| Integridade | `integrity_check` retornou `ok` e `foreign_key_check` retornou zero linhas em ambos os ensaios. |

Essas verificações exercitaram apenas o SQL. O script de ensaio foi temporário. Não houve execução de Java, JUnit, SQLite JDBC nem Android API 26. O SQLite local difere das versões de destino. A validação nos dois adaptadores continua obrigatória.

### Carga de dois anos

**5.021.696 bytes, cerca de 5,02 MB**, em 1.226 páginas de 4.096 bytes após `wal_checkpoint(TRUNCATE)`, sem `VACUUM`. O teto proposto é **8 MB para este cenário**, com margem para variações de índices e preenchimento. Não é limite de armazenamento imposto ao usuário.

Para repetir a medição em arquivo novo e isolado, manter a configuração original, inserir em ordem crescente em uma transação e usar os seguintes dados.

1. Usar os 730 dias de 01/01/2025 a 31/12/2026. Gerar um organograma para cada dia, um para cada segunda-feira e um para cada primeiro dia de mês. Total de 858.
2. Em cada organograma, inserir as cinco categorias por ID crescente, com 240 min por categoria no dia, 1.680 na semana e 6.720 no mês. São 4.290 itens.
3. Para cada dia de índice 0 a 729, inserir 20 blocos gerados de 60 min, das 00h às 20h, alternando IDs de categoria de 1 a 5 a cada hora. Usar o índice do dia como título decimal de 24 posições e a hora como descrição de 48 posições, ambos com zeros à esquerda.
4. Por ordem de ID, concluir os 14.600 blocos com uma parcela cada, de 60 min e horários ISO com precisão de minuto, deslocamento −03:00 e fuso `America/Sao_Paulo`. Inserir uma nota diária com o índice decimal do dia em 120 posições.
5. Confirmar, verificar integridade, fazer checkpoint sem outros leitores e medir o arquivo principal. Registrar separadamente o pico do WAL no ensaio futuro.

O cenário não simula texto ilimitado, rotatividade de edições, séries de fixos, cópias de backup ou o pico do arquivo WAL. Repetir com ambos os adaptadores na Etapa 4, incluindo esses fatores em uma carga complementar.

### Inspeção independente do esquema

Com o utilitário `sqlite3` instalado, na pasta dos arquivos, o comando abaixo carrega a proposta em memória. É um procedimento de reprodução da estrutura. A sessão atual usou o mecanismo embutido do Node.

```powershell
sqlite3 -bail ":memory:" ".read core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql" "PRAGMA user_version" "PRAGMA foreign_key_check" "PRAGMA integrity_check" "SELECT nome FROM categorias ORDER BY id" "EXPLAIN QUERY PLAN SELECT 1 FROM conflitos_blocos WHERE bloco_id = 5"
```

Para conferir manualmente os limites, abrir `sqlite3 ":memory:"`, usar `.read core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql`, criar no editor SQL um organograma diário para uma data válida e tentar lançar 1.440 min em uma categoria e mais 1 em outra. Esperar `COTA_EXCEDIDA` e soma igual a 1.440. Repetir por alteração com duas cotas de 720 min, elevando a segunda a 721. Conferir também os limites da tabela de calendário.

## 2. Comandos previstos para as etapas de implementação

**Nenhum build foi executado nesta etapa.** Os módulos e o wrapper ainda não existem. JDK, Gradle e adb não estavam disponíveis no PATH da sessão. Os comandos seguintes são o contrato de execução proposto para Windows PowerShell, na raiz do futuro projeto. Usar JDK 17, com `JAVA_HOME` e PATH configurados. O primeiro download exige acesso aos repositórios. As execuções offline do Gradle pressupõem o cache preenchido.

### Etapa 1 · Núcleo

Gerar o wrapper inicialmente com Gradle 8.11.1 instalado. Versionar os dois scripts, o JAR e o arquivo de propriedades. O valor abaixo foi consultado na [soma oficial do Gradle 8.11.1 bin](https://services.gradle.org/distributions/gradle-8.11.1-bin.zip.sha256). [Guia do wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html)

```powershell
java -version
gradle --version
gradle wrapper --gradle-version 8.11.1 --distribution-type bin --gradle-distribution-sha256-sum f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6
.\gradlew.bat --version
.\gradlew.bat :core:clean :core:test :core:jar
.\gradlew.bat :core:dependencies --configuration testRuntimeClasspath
.\gradlew.bat --offline :core:test --rerun-tasks
```

O núcleo é uma biblioteca. O teste é sua forma de execução nesta etapa. Abrir `core/build/reports/tests/test/index.html`. A primeira entrega inclui README e .gitignore cobrindo os builds, .gradle, IDEs, local.properties, bancos, WAL, backups, chaves e segredos.

### Etapa 2 · Desktop sem SDK Android

Em uma máquina sem SDK e sem variáveis Android, compilar e executar com JDK 17. O modo padrão exclui o módulo Android da configuração. Confirmar que `projects` lista apenas o núcleo e o desktop como subprojetos.

```powershell
.\gradlew.bat projects
.\gradlew.bat :core:test :desktop:build
.\gradlew.bat :desktop:dependencies --configuration runtimeClasspath
.\gradlew.bat :desktop:run
.\gradlew.bat --offline :desktop:run
```

Para medir inicialização, usar o executável empacotado na Etapa 4. O tempo de partida do Gradle contaminaria o resultado.

### Etapa 3 · Android

Usar Android SDK Command-line Tools, `ANDROID_HOME` configurado e os executáveis de `cmdline-tools/latest/bin`, `platform-tools` e `emulator` no PATH. Os exemplos de emulador são para Windows x64 com virtualização. Se o AGP rejeitar caracteres acentuados no caminho atual, usar um clone em pasta ASCII, como `C:\dev\rotina`, sem desativar a verificação do plugin.

```powershell
sdkmanager.bat "platform-tools" "platforms;android-36" "build-tools;35.0.0" "emulator" "system-images;android-26;google_apis;x86_64" "system-images;android-36;google_apis;x86_64"
avdmanager.bat create avd -n Rotina26 -k "system-images;android-26;google_apis;x86_64"
avdmanager.bat create avd -n Rotina36 -k "system-images;android-36;google_apis;x86_64"
emulator.exe -avd Rotina26
```

Com um emulador iniciado ou um único aparelho USB autorizado, usar outro terminal. Nome de pacote proposto `br.com.rotina.android` e atividade inicial `.telas.MainActivity`. Repetir no segundo emulador com `emulator.exe -avd Rotina36` após fechar o primeiro.

```powershell
adb devices
.\gradlew.bat -PcomAndroid=true :core:test :android:lintDebug :android:testDebugUnitTest :android:assembleDebug
.\gradlew.bat -PcomAndroid=true :android:dependencies --configuration releaseRuntimeClasspath
.\gradlew.bat -PcomAndroid=true :android:dependencyInsight --dependency kotlin-stdlib --configuration releaseRuntimeClasspath
adb install -r .\android\build\outputs\apk\debug\android-debug.apk
adb shell am start -W -n br.com.rotina.android/.telas.MainActivity
apkanalyzer.bat manifest permissions .\android\build\outputs\apk\debug\android-debug.apk
```

Conferir se o grafo não traz Kotlin no aplicativo e se o manifesto final não inclui `android.permission.INTERNET`, permissões amplas de armazenamento, serviços ou receptores desnecessários. Examinar também o APK final. [Emulador](https://developer.android.com/studio/run/emulator-commandline), [adb](https://developer.android.com/tools/adb) e [APK Analyzer](https://developer.android.com/tools/apkanalyzer)

### Versionamento condicionado à aprovação

A pesquisa do plugin GitHub não retornou repositório chamado `rotina` nas instalações acessíveis. Isso não comprova disponibilidade do nome fora desse conjunto. A pasta inicial não era um repositório Git. Não houve inicialização, commit, criação remota nem push. Confirmar a conta e o nome antes do primeiro envio. Se houver um projeto existente, verificar sua identidade e histórico antes de qualquer integração.

Comandos de referência para a primeira publicação privada **apenas depois de aprovada a Etapa 0**, se o nome estiver livre. Conferir identidade de autor e e-mail privado do GitHub. Revisar os quatro arquivos antes de confirmar o commit. [GitHub CLI](https://cli.github.com/manual/gh_repo_create)

```powershell
gh auth status
git init -b main
git add -- Etapa-0.md Dependencias.md Validacao.md schema-v1.sql
git diff --cached --check
git diff --cached
git commit -m "Documenta a arquitetura e o esquema inicial do Rotina"
gh repo create rotina --private --source=. --remote=origin --push
gh repo view --json name,visibility
```

Nas demais etapas, revisar e adicionar somente os arquivos da entrega aprovada. Migrar a fonte SQL para o recurso de `core` sem duplicação e atualizar os links. Incluir o `gradle-wrapper.jar` no primeiro commit de implementação. Fazer commit com mensagem em português e `git push origin main` após cada aprovação.

## 3. Casos de aceitação planejados

### JUnit 5 no núcleo

1. Aceitar exatamente 1.440 e 10.080 min, bloquear um minuto a mais, indicar excesso e manter valores menores com saldo livre. Cobrir fevereiro comum e bissexto, abril e janeiro.
2. Cortar uma noite de 23h a 07h nos limites de dia, semana, mês e ano. Verificar intervalos adjacentes, lacuna e hora repetida no fuso de Nova York. Manter os minutos civis ao trocar o fuso.
3. Exercitar todas as prioridades de fonte e ausência de referência. Testar semana entre meses, maiores restos, empates por ID e mudança de passo que deixe saldo parcial.
4. Verificar séries com vencimento, sem fim, cancelamento, mudança excepcional, colisão de madrugada e excesso de fixo sem cota. Recusar sobreposição manual e duplicação da ocorrência.
5. Repetir a mesma entrada em ordem diferente, com semente fixa 20261222. Comparar horários, categorias e avisos. Validar ausência de interseções, cotas, mínimos e máximos. Conferir que a geração impossível produza diagnóstico.
6. Regenerar preservando manuais, editados, travados, concluídos e faixas removidas. Gerar do zero mantendo concluídos e fixos. Cancelar ambas as prévias sem gravar.
7. Recusar exclusão de categoria com cada tipo de vínculo. Testar arquivamento e reatribuição, junção de cotas e preservação do realizado.
8. Conferir zero realizado, horários ausentes, rateio entre dias, total por categoria e percentual sem base. Verificar se o realizado é contado uma só vez.
9. Paginar 29 itens curtos em uma folha e 30 em duas. Testar descrição longa, cabeçalho repetido, caixa vetorial, rodapé extenso, caracteres PT-BR e símbolo incompatível. Comparar posições fixas sem APIs de tela.

### Desktop · Roteiro manual

Na Etapa 2, execute os itens 1 a 7. Para reproduzir o ensaio automatizado em sessão gráfica, use `.\gradlew.bat --offline :core:test :desktop:test :desktop:verificarTelas`. As imagens e o PDF ficam em `desktop/build/reports/telas`. Use os dados fictícios para comparar o checklist com a prévia. O teste não envia documentos à impressora.

1. Iniciar sem rede com banco novo → cinco categorias, vazio útil e nenhum acesso a serviço externo.
2. Usar apenas teclado e alternar tema do sistema → foco evidente, textos legíveis, atalhos e ações de edição acessíveis.
3. Tentar salvar um fevereiro com 15 min a mais → excesso mostrado, salvar bloqueado e orçamento anterior preservado.
4. Criar sono 23h–07h, arrastar outro bloco sobre o sono e ajustar uma série → cortes de 60/420 min, colisão bloqueada e exceção refletida.
5. Dividir, duplicar, travar, editar e remover blocos. Regenerar e comparar com “Gerar do zero” → preservação e confirmação conforme a matriz.
6. Concluir com tempo diferente do plano → Hoje, Semana e Mês concordam nas somas e diferenças.
7. Abrir Ctrl+P, corrigir o rascunho e salvar PDF sem impressora → agenda intacta. Testar uma e duas folhas, impressão física quando disponível, cancelamento e aplicação explícita.
8. Em Ajustes, exportar, cancelar importação, testar cópia inválida e restaurar cópia válida → original preservado até a confirmação e valores equivalentes após reabertura.

### Android · Verificação da Etapa 3

O projeto Gradle inclui o Android somente com `-PcomAndroid=true`. O script [Compilar Android.ps1](Compilar%20Android.ps1) fez a resolução offline de `debugRuntimeClasspath` em uma cópia sem acentos. O SDK oficial ainda depende de aceite da licença. A compilação de verificação usou classes do Android 14, AAPT2, o gerador de ViewBinding, Java 17, D8 e apksig localmente. Os [comandos para o SDK 36](README.md#compilar-com-o-sdk-oficial) reproduzem o build padrão do projeto depois de instalado o SDK.

| Ensaio em 22/12/2026 | Resultado |
|---|---|
| Regressão após extrair a persistência comum | 49 testes do núcleo e 7 do SQLite JDBC aprovados. |
| Entrada e intervalos de impressão | 5 testes JUnit 5 aprovados em execução isolada na JVM, com as classes Android compiladas. |
| Robolectric 4.13 em API 34 simulada | 3 cenários aprovados. Cobriram as nove telas, gravação de bloco e anotação, conclusão, simulação e aplicação preservando o concluído. O ensaio de rotação chamou a mudança de configuração para paisagem e confirmou a manutenção da edição e o bloqueio da cota de 1.441 minutos. |
| Exportação pelo seletor simulado | O intent pediu a criação de um PDF. Um provedor de teste recebeu o arquivo pelo URI escolhido. O pdfinfo reconheceu uma página A4, 595,276 × 841,89 pt, PDF 1.4. |
| APK de teste | 853.124 bytes. Assinaturas v2 e v3 verificadas. Mínimo 26, alvo 36, tabela de recursos alinhada em 4 bytes, 16 recursos SQL, sem permissões declaradas. |

O Robolectric usou SQLite em modo legado. A primeira execução expôs a ausência de `PRAGMA data_version` nessa versão, tratada por uma revisão adicional do processo. A execução final emitiu o aviso `Invalid ID 0x00000000` ao abrir a Activity, sem impedir as asserções. Não houve renderização nativa, inspeção visual em aparelho, impressão física, teste em modo avião ou medição de desempenho móvel. A assinatura é de teste e o tamanho acima não representa a distribuição final.

Relatórios locais em `android/build/reports/testes-jvm/` e `android/build/reports/simulacao/`. A segunda pasta contém o ensaio independente, o registro de execução, o resumo do manifesto e o PDF com dados fictícios. Os artefatos de teste são ignorados pelo Git.

### Android · Roteiro manual

1. Instalar nos níveis 26 e 36, iniciar em modo avião → primeira abertura completa e manifesto sem INTERNET.
2. Ativar fonte grande, tema escuro e TalkBack → sem cortes, alvos de pelo menos 48 dp, ações nomeadas e informações independentes da cor.
3. Salvar um orçamento válido e tentar excedê-lo → livre permanece visível ao rolar e o excesso impede a gravação.
4. Editar por campos e toque longo, girar a tela durante a simulação e sair da tela → nenhuma alteração duplicada ou perda silenciosa do rascunho.
5. Criar conflito entre fixos, resolver por exceção, travar e remover blocos → o relatório identifica a data e aplica a política de preservação.
6. Marcar concluído com zero e depois informar um intervalo real cruzando a meia-noite → resumo correto por data e categoria.
7. Imprimir só a segunda folha, cancelar e depois salvar o PDF pelo seletor local → páginas corretas, sem alterações no cronograma e sem pedido de acesso amplo.
8. Em Mais → Ajustes, importar a cópia de desktop após prévia. Exportar de volta, testar arquivo truncado e cancelar → restauração válida compatível e rejeição sem perda do banco local.

## 4. Metas e como medir

Repetir em versões de distribuição, sem depurador, anotando aparelho, sistema, CPU, RAM e versões. Para latências, registrar 20 amostras por cenário, mediana, p95 e maior valor. Como regra de aceite proposta, comparar o p95 às metas de tempo, sem omitir os máximos. Para memória, usar o maior valor observado. Registrar separadamente abertura inicial com migração e abertura fria com banco existente.

| Meta | Procedimento | Evidência atual |
|---|---|---|
| Desktop ≤ 2,5 s | Partir de processo encerrado. Medir do lançamento do pacote até a primeira tela Hoje com dados e controles ativos. Usar relógio externo e JFR para localizar atrasos. | Acima da meta nas três partidas do pacote final |
| Android ≤ 1,5 s em aparelho intermediário de 4 GB | Encerrar processo, usar `am start -W` e comparar o tempo inicial com o marcador da tela plenamente carregada. Repetir em aparelho físico. | Pendente |
| Hoje ≤ 100 ms com 1.000 blocos | Medir de antes da consulta até o primeiro quadro com dados, incluindo ida e volta da thread gráfica. Separar consulta, montagem e pintura. Examinar quadros perdidos durante rolagem. | Mediana de 195,93 ms com captura no desktop. Android pendente |
| Mês < 300 ms | Cronometrar com `System.nanoTime` da entrada imutável à proposta com relatório. Medir 31 dias, passo 5 e 15, casos normal, saturado e fragmentado. | Maior p95 de 279,52 ms com C1 |
| PDF de uma página < 500 ms | Medir modelo, quebra, serialização e fechamento de arquivo local, separando a espera pelo seletor ou impressora. | p95 de 4,57 ms com C1 |
| APK ≤ 8 MB | Medir o APK assinado em bytes. Repetir inspeção do manifesto e das dependências. | Ensaio otimizado de 365.248 bytes e debug de 970.817 bytes |
| Android ≤ 120 MB, desktop ≤ 200 MB | Acompanhar PSS no Android e pico de memória residente no Windows durante agenda, geração e prévia. Verificar também memória nativa. | 179,16 MB na abertura do Windows. Outros cenários pendentes |
| Banco ≤ 8 MB na carga definida | Repetir o ensaio da seção 1 e medir o banco fechado após checkpoint. | **5,02 MB em SQLite local** |
| Repouso sem trabalho periódico | Observar 10 minutos em primeiro plano sem interação e 10 minutos em segundo plano. Inspecionar tarefas, threads, CPU, alarmes, serviços e wakelocks atribuíveis ao aplicativo. | Pendente |

Comandos auxiliares para medições futuras. Executar as capturas enquanto o cenário ocorre. Uma única leitura de memória não mede o pico. A conferência de APK abaixo usa a saída sem assinatura como referência preliminar. Na entrega final medir o arquivo assinado de distribuição. [Diagnóstico do Android com dumpsys](https://developer.android.com/tools/dumpsys)

```powershell
adb shell am force-stop br.com.rotina.android
adb shell am start -W -n br.com.rotina.android/.telas.MainActivity
adb shell dumpsys meminfo br.com.rotina.android
adb shell dumpsys gfxinfo br.com.rotina.android framestats
adb shell dumpsys batterystats br.com.rotina.android
adb shell dumpsys activity services br.com.rotina.android
adb shell dumpsys alarm | Select-String 'br.com.rotina.android'
.\gradlew.bat -PcomAndroid=true :android:assembleRelease
Get-Item .\android\build\outputs\apk\release\android-release-unsigned.apk | Select-Object Name, Length
jcmd -l
Get-Process -Name Rotina | Select-Object Id, WorkingSet64, PeakWorkingSet64
```

Os critérios globais de funcionamento offline, assinatura, clone limpo, publicação privada e execução em aparelhos reais só podem ser marcados como atendidos quando existirem os respectivos artefatos e resultados.

## 5. Recursos consultados

As orientações instaladas de SQLite e Android do Agentic Awesome Skills ajudaram a revisar transações, compatibilidade e separação da interface. O ECC orientou o registro das alternativas, consequências e decisões em aberto. O Plugin Management foi consultado para identificar recursos adicionais. Nenhuma instalação foi necessária. A consulta do GitHub foi somente de leitura.

O catálogo local VoltAgent apontou duas referências externas da TestMu AI para testes unitários com [JUnit 5](https://github.com/LambdaTest/agent-skills/tree/main/junit-5-skill) e testes de interface Android com [Espresso](https://github.com/LambdaTest/agent-skills/tree/main/espresso-skill). São links de catálogo. Não instalei essas habilidades nem acrescentei bibliotecas de automação. O escopo atual prevê JUnit 5 no núcleo e roteiros manuais nas plataformas.
