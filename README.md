# Rotina

Agenda pessoal em português para Windows e Android. Funciona sem conta e sem internet. A agenda fica no próprio dispositivo. O núcleo em Rust é compartilhado entre [Windows](windows/src) e [Android](mobile/src).

## Começar

**Windows** · Abra **Rotina** pelo menu Iniciar ou pelo atalho da Área de Trabalho. A instalação por usuário fica em `%LOCALAPPDATA%\Rotina Desktop`. Também é possível usar o executável portátil. O arquivo [Abrir Rotina.bat](Abrir%20Rotina.bat) abre o pacote local depois da compilação.

**Android** · Abra o APK no aparelho. Para atualizar uma instalação, faça uma cópia da agenda e use **Atualizar**. Se houver diferença de assinatura, preserve a instalação atual e o backup. O APK local usa uma assinatura de desenvolvimento.

### Organizar a rotina

1. **Categorias** começa vazia. Crie as suas com nome e cor. No celular, abra **Mais → Categorias**. É possível adicionar tarefas avulsas sem criar categorias.
2. Em **Organogramas** ou **Horas**, informe metas por categoria. Use `12:00` para doze horas ou `90` para noventa minutos. Uma meta nova serve de referência até você marcar **Agendar**.
3. **Checklist** ou **Lista** reúne tarefas por categoria e tarefas avulsas. Cada uma pode ter ícone, duração e anotação. O tempo das tarefas detalha a cota e não reserva blocos extras.
4. **Compromissos fixos** ou **Fixos** reserva horários com data inicial, fim opcional e repetição. Uma exceção pode cancelar todos os horários de uma data ou substituí-los por um horário específico.
5. Em **Gerar cronograma**, escolha **Só fixos e tarefas** ou **Incluir metas marcadas**. Confira a simulação e aplique as alterações desejadas.
6. **Agenda** reúne os horários e o progresso do dia. Use **Opções** ou **•••** para ajustar um bloco ou registrar o tempo realizado. As anotações diárias ficam abaixo da programação.

### Metas e dias livres

Na visão **Semana**, escolha os dias em que quer distribuir as horas. Uma meta semanal de `60:00` em cinco dias mostra uma média de 12 horas por dia. Desmarque os dias de folga e clique em **Salvar cotas**. Também é possível ajustar uma data pela visão **Dia**. Uma folga vale para essa data ao gerar o dia, a semana ou o mês. Os compromissos fixos e as tarefas continuam aparecendo.

- Deixe **Agendar** desmarcado para acompanhar uma referência sem ocupar horários. As metas criadas em versões anteriores mantêm a seleção de agendamento. A impressão identifica as referências.
- **Só fixos e tarefas** funciona sem organograma. Também permite ignorar as metas em uma simulação sem alterar as escolhas salvas. As tarefas aparecem com o progresso na lista, sem horários automáticos.
- **Incluir metas marcadas** tenta distribuir as horas selecionadas nos espaços disponíveis. A simulação avisa se faltou tempo. O organograma do período escolhido tem prioridade. Na ausência dele, o gerador consulta as datas individualmente e usa a média semanal ou mensal quando necessário.
- Salvar uma meta ou folga mantém a agenda existente até que você aplique uma simulação. Por padrão, os blocos gerados sem edições podem ser substituídos. Os manuais, editados, travados, fixos e concluídos são preservados. **Gerar do zero** também substitui blocos manuais, edições, travas e reservas após confirmação.

### Frequência e progresso

Em **Repetição**, escolha um dia específico ou um ciclo em dias, semanas, meses ou anos. Para três vezes por semana, selecione **Semanas**, intervalo **1**, uma vez por dia e o botão **3**. Ajuste os dias sugeridos. Com duas execuções por dia, a mesma seleção dá seis execuções por semana completa. As datas de vigência limitam a primeira e a última semana.

- Em uma tarefa, a duração vale para cada execução. **+1** registra uma execução e **−1** desfaz uma marcação na data escolhida. No celular, use **+1 execução** e **Desfazer 1**.
- Em **Compromissos fixos → Novo compromisso**, marque **Sem horário** ou apague os dois horários. O compromisso aparece na agenda, na checklist e no PDF nos dias escolhidos. Marque as execuções ao longo do dia. O tempo livre permanece disponível para o gerador. Uma exceção pode cancelar o compromisso ou reservar um horário em uma data específica.
- Para reservar tempo, mantenha **Sem horário** desmarcado e informe início e fim. Se houver mais de uma execução, separe os outros inícios por vírgulas ou deixe esse campo vazio para distribuí-los automaticamente. **Dia completo** reserva 24 horas.
- As tarefas aceitam duração em branco. A duração informada serve para comparar o tempo estimado com a cota da categoria.
- Para encerrar uma repetição mantendo o histórico, defina a data final. Excluir uma série de tarefas remove também seu progresso após confirmação. Apagar a checklist de um dia omite as repetições somente nessa data e mantém os outros dias.

### Imprimir e salvar PDF

Em **Impressão**, escolha hoje, outra data ou uma semana. A folha inclui horários, cotas, tarefas, progresso e anotações. Uma tarefa semanal sem data aparece uma vez na semana. Para incluí-la na folha de um dia, atribua a data. Os compromissos fixos são protegidos na revisão. Altere a série ou crie uma exceção para ajustar um horário fixo.

No Windows, use **Ctrl+N** para um bloco, **Ctrl+T** para hoje, **Ctrl+G** para o gerador e **Ctrl+P** para a impressão.

## Agenda e cópia de segurança

A agenda do Windows fica em `%LOCALAPPDATA%\Rotina\rotina.db`. No Android, fica na pasta privada do aplicativo. Os dispositivos mantêm agendas separadas. Use **Ajustes → Salvar cópia** ou **Mais → Ajustes e backup** para transferir o arquivo manualmente. Guarde o arquivo em local privado. **Restaurar** substitui a agenda de destino após confirmação.

Antes de atualizar, salve edições e feche as janelas antigas. O aplicativo cria uma cópia de segurança antes de migrar o banco. A [migração das categorias](windows/resources/sql/V005.sql) remove uma única vez as categorias originais não utilizadas e arquiva as originais ainda vinculadas a dados. É possível reativar as arquivadas ou transferir seus vínculos para outra categoria. Categorias personalizadas são preservadas.

## Compilar e testar

Execute os comandos na raiz do projeto no PowerShell 7. Use Rust GNU x64 e as ferramentas GNU de ligação. A primeira execução sem cache requer acesso à rede e a omissão de `-SemRede`. Os ensaios utilizam dados fictícios.

### Windows x64

O [pacote do Windows](windows/Cargo.toml) usa a biblioteca SQLite do sistema. O instalador requer WiX 3. Use `-SomentePortatil` para gerar somente o EXE e o ZIP.

~~~powershell
& '.\windows\Compilar.ps1' -SemRede -Verificar
~~~

Os pacotes locais ficam em `windows/dist/0.7.0`. A verificação compara os executáveis, confere os atalhos do instalador, gera capturas e valida os PDFs de teste.

### Android 8 ou posterior

O [módulo móvel](mobile/Cargo.toml) usa SQLite incorporado. O [adaptador nativo](mobile/android) conecta o Rust aos controles, ao seletor de arquivos e à impressão do Android. Para compilar, configure JDK 17, SDK 36, Build Tools 35.0.0, NDK r28c, a chave de desenvolvimento local e os alvos Rust `aarch64-linux-android`, `armv7-linux-androideabi` e `x86_64-linux-android`. Defina `JAVA_HOME`, `ANDROID_HOME` e `ANDROID_NDK_HOME`.

~~~powershell
& '.\mobile\Compilar.ps1' -SemRede
& '.\mobile\Testar-Ponte.ps1'
& '.\mobile\Verificar-Apk.ps1'
& '.\mobile\Testar-Interface.ps1' -SemRede -Capturas
~~~

O APK fica em `mobile/dist`. Os testes de interface usam Robolectric nas APIs 26 e 34. O verificador aceita `-Anterior` com o caminho de outro APK para comparar o certificado antes de atualizar. A instalação e a impressão em aparelho físico requerem validação separada.
