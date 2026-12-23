# Rotina · Etapa 4

**Em validação local** · Windows x64 e Android, versão 0.1.0. O [README](README.md) contém os comandos de compilação e uso. Para abrir o aplicativo no computador sem instalar, extraia o ZIP inteiro e dê dois cliques em `Rotina.exe`.

## O que mudou

- Em **Ajustes → Backup manual** no Windows e **Mais → Ajustes → Backup manual** no celular, é possível salvar, inspecionar e restaurar uma agenda inteira. O aplicativo não envia dados automaticamente.
- O [código comum](core/src/main/java/br/com/rotina/core/persistencia/Backup.java) cria uma base nova pelo esquema local e copia apenas as dez tabelas de dados, em uma leitura transacional. Isso inclui as gravações confirmadas que ainda estão no WAL. Evita substituir o arquivo aberto ou copiar páginas antigas com dados já excluídos. O custo é executar uma inserção por registro e usar espaço temporário adicional.
- O usuário escolhe o arquivo. No desktop, o programa recusa o banco ativo e seus arquivos auxiliares. Escreve em arquivo temporário e solicita ao sistema uma substituição atômica. Se o volume não suportar essa operação, a exportação pode falhar. No Android, o seletor solicita documentos locais e concede acesso apenas ao arquivo escolhido. Se o provedor interromper a gravação, descarte a cópia incompleta.
- O formato é SQLite `.db` sem senha. O limite de 64 MiB por arquivo restringe o uso de disco durante a validação e comporta mais de doze vezes a amostra de dois anos. Reserve espaço para a entrada, o ensaio de restauração e o diário do banco. O limite vale para a cópia e não impede que o banco em uso cresça.
- Antes da confirmação, o aplicativo verifica cabeçalho, versão 1, estrutura, integridade, chaves estrangeiras, tipos, datas, parcelas de realização, vínculos e as regras aplicadas nas inserções. Reconstrói a agenda em uma cópia temporária usando comandos locais e parâmetros. A prévia mostra totais. Nenhuma alteração é aplicada ao banco de destino ao cancelar.
- Ao confirmar, o aplicativo confere o conteúdo do arquivo novamente com SHA-256 e compara a revisão da agenda. Só então substitui os registros em transação, verifica as contagens, a integridade e as regras antes de confirmar a gravação. Qualquer falha dentro da transação desfaz as alterações. O arquivo original da agenda continua aberto. A proteção contra interrupção fica a cargo do diário transacional do SQLite. Após a confirmação, para voltar à agenda anterior é preciso uma cópia salva pelo usuário.
- A primeira execução do Windows sobrepõe a abertura do banco e a leitura do tema ao carregamento da interface. O pacote usa Java 17 com heap de até 128 MiB, coletor serial e compilação C1. A escolha favoreceu o uso de memória observado na abertura. O tempo de partida ainda varia bastante.

## Verificação em 22/12/2026

| Ensaio | Resultado |
|---|---|
| JUnit 5 | 49 testes de núcleo, 13 de persistência desktop e 5 Android. Todos passaram, sem casos ignorados. |
| [Backup no JDBC](desktop/src/test/java/br/com/rotina/desktop/sqlite/BackupTest.java) | Seis casos. Cópia com WAL e troca de banco, cancelamento, arquivos ou agenda alterados após prévia, entrada truncada, versões ou registros inválidos e falha injetada na última tabela com reversão. |
| JavaFX | As nove telas abriram com dados sintéticos. A verificação inclui banco vazio, registros feitos pelo formulário, memória da anotação e reabertura. A captura de Ajustes mostra as duas ações de backup. |
| SDK oficial | Android 36, Build Tools 35.0.0, AGP 8.10.1. As variantes debug e ensaio têm minSdk 26, targetSdk 36 e 16 arquivos SQL. O AAPT não encontrou permissões. O apksigner confirmou a mesma assinatura v2 de desenvolvimento nos dois APKs. A variante de ensaio passou pelo R8 e não permite depuração. |
| Lint de debug | Zero erros. A compilação offline registrou cinco avisos, um de dependência, dois de layout e dois de construtores para o editor de Views. Na primeira execução com rede, houve mais dois avisos de atualização de ferramentas. O build também notificou uso de API obsoleta e diferença de versão do XML do SDK. O Gradle concluiu as 97 tarefas offline mesmo com aviso de limite de memória do processo de compilação. |
| Robolectric 4.13, Android 14, SQLite simulado | Quatro testes passaram. Três exercitaram navegação, edição, orçamento, giro e impressão. Um confirmou a leitura da cópia JDBC, cancelamento implícito antes da decisão, importação, alteração e exportação pelo adaptador Android. O JDBC restaurou o arquivo de volta e conferiu o texto alterado com acentos. |
| Pacote Windows | Executável testado com um banco isolado. ZIP verificado com 171 arquivos. MSI aberto para leitura da identificação do produto e da versão. A instalação no sistema não foi executada. |

A simulação é um ensaio complementar local. Não comprova o comportamento do SQLite do fabricante, do seletor de documentos, da impressora nem de um aparelho Android 26 ou 36. Os [roteiros manuais](Validacao.md) cobrem esses casos.

## Medições

Windows x64, Intel Core i3-10110U, 4 GB de RAM e Amazon Corretto 17.0.21.1. Valores em MB decimais. Cada caso de gerador e PDF teve 5 aquecimentos e 20 amostras, sem outra compilação intencional em paralelo. O p95 é a 19ª amostra ordenada. O gerador mediu um mês de 31 dias. O PDF mediu layout, escrita local e fechamento da página de 20 itens. Os tempos variam com a carga do computador.

| Ensaio do núcleo com a configuração do pacote | Mediana | p95 | Máximo |
|---|---:|---:|---:|
| Normal, 15 min | 21,83 ms | 29,90 ms | 31,02 ms |
| Saturado, 15 min | 19,98 ms | 21,74 ms | 21,79 ms |
| Fragmentado, 15 min | 50,80 ms | 55,42 ms | 58,51 ms |
| Normal, 5 min | 77,81 ms | 92,79 ms | 95,37 ms |
| Saturado, 5 min | 91,95 ms | 141,95 ms | 249,45 ms |
| Fragmentado, 5 min | 200,14 ms | 279,52 ms | 357,70 ms |
| PDF de uma página | 1,64 ms | 4,57 ms | 5,07 ms |

Os seis p95 ficaram abaixo de 300 ms com C1, embora o pior caso tenha ultrapassado a meta. O PDF ficou abaixo de 500 ms. Com a JVM padrão do ensaio Gradle, os p95 de 5 minutos nos casos saturado e fragmentado foram 420,12 e 412,40 ms. Para repetir a execução com os parâmetros do pacote depois de compilar o núcleo, use PowerShell na raiz.

~~~powershell
Push-Location core
try {
    java.exe -Xmx128m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -cp 'build/libs/core-0.1.0.jar;build/classes/java/test' br.com.rotina.core.Medicao
} finally { Pop-Location }
~~~

| Meta | Resultado observado |
|---|---|
| Abertura do Windows em até 2,5 s | Acima da meta. O executável final levou 8,308 s com criação da agenda, depois 6,122 s e 3,219 s com banco existente. São apenas três partidas. O relógio vai do lançamento do processo ao controle Anotações disponível pela automação de acessibilidade. |
| Hoje em até 100 ms | Acima da meta. Com 1.000 blocos, 20 visíveis no dia e janela de 1.136 × 743, mediana de 195,93 ms e p95 de 307,21 ms. Inclui consulta, montagem e captura renderizada do quadro. A captura acrescenta trabalho e não mede a fluidez da rolagem. Antes do ajuste a mediana foi de 314,46 ms. |
| Pico de RAM de até 200 MB no Windows | Máximo observado na abertura de 179.163.136 bytes no processo da janela. Não inclui o processo lançador nem os demais cenários de uso prolongado. |
| Banco de dois anos de até 8 MB | Banco JDBC fechado e cópia com 5.021.696 bytes cada. WAL de 5.112.952 bytes logo depois da carga. Foram 14.600 blocos com realização, 858 organogramas e 730 notas. |
| Pacote do Windows | Pasta portátil de 117.014.231 bytes, ZIP de 66.975.746 bytes e instalador MSI de 55.560.948 bytes. |
| APK de até 8 MB | O APK de ensaio otimizado ocupa 365.248 bytes. O APK debug ocupa 970.817 bytes. Os dois usam chaves de teste, sem assinatura de distribuição. |
| Android e repouso | Sem dispositivo conectado no ADB. Faltam a abertura em até 1,5 s, RAM até 120 MB, fluidez, tempo de tela, carga de dois anos no SQLite nativo e ensaio prolongado em repouso nas duas plataformas. |

## Roteiro rápido para o usuário

1. Em um banco de teste, crie uma anotação com acentos e um bloco que passe da meia-noite. Registre os minutos realizados.
2. Em Ajustes, salve uma cópia na pasta local escolhida. Faça uma edição identificável na agenda.
3. Selecione a cópia e cancele na prévia. A edição nova deve continuar na agenda.
4. Selecione uma cópia truncada. O aplicativo deve recusar a entrada. Selecione a válida, confirme a substituição e reabra o aplicativo. O estado exportado deve voltar, inclusive os dois trechos do bloco.
5. Repita nos dois sentidos com agendas de teste no computador e no celular. Em modo avião, confira a criação do checklist PDF e a visualização em A4. Para imprimir em papel, selecione uma impressora disponível localmente.

**Versionamento** · A Etapa 3 está no commit local `76874ec`. O código da Etapa 4 aguarda validação do usuário antes do commit. A publicação no GitHub foi suspensa a pedido do usuário.
