# Rotina · Etapa 0

> Projeto aprovado para iniciar a Etapa 1. Os arquivos de implementação, resultados e comandos atuais estão no [README](README.md).

**Proposta para aprovação** · 22 de dezembro de 2026 · Computador e Android · Português do Brasil

O Rotina distribui minutos entre categorias e transforma essas cotas em uma agenda. O usuário vê o que coube, o que ficou pendente e o que realmente fez. Cada aparelho trabalha com seu próprio banco local. A consulta, a geração e a exportação para PDF funcionam sem serviço externo no desenho proposto.

**Para decidir agora**, leia as [sete perguntas](#h-decisões-para-aprovação). Os padrões permitem aprovar o conjunto ou alterar só os pontos desejados. Toda escolha deste documento é uma proposta até a aprovação.

| Parte | Conteúdo |
|---|---|
| [A](#a-arquitetura) | Três módulos, responsabilidades e build independente |
| [B](#b-dados) | Diagrama, regras de integridade e [SQL completo](core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql) |
| [C](#c-telas) | Nove telas e interações nas duas plataformas |
| [D](#d-gerador) | Cotas, conversões, pseudocódigo, custo e exemplo |
| [E](#e-dependências) | [Inventário de versões, tamanhos e justificativas](Dependencias.md) |
| [F](#f-impressão) | Comparação das três estratégias e desenho da página |
| [G](#g-riscos) | Riscos, mitigação e critérios de validação |
| [H](#h-decisões-para-aprovação) | Decisões de produto com padrões |
| [Anexo](Validacao.md) | Ensaios SQL, comandos futuros, testes manuais e medições |

**Evidência desta etapa.** O SQL passou em 60 verificações locais. Em um banco de ensaio com 14.600 blocos concluídos, o arquivo ocupou 5.021.696 bytes após o checkpoint. As demais metas do aplicativo aguardam implementação. Os [dados e limites do ensaio](Validacao.md) permitem interpretar o resultado.

## A. Arquitetura

Árvore prevista. Esta etapa entrega documentos e SQL. A criação dos módulos começa depois da aprovação.

```text
rotina/
├── settings.gradle                    seleção dos módulos
├── build.gradle                       configurações comuns em Groovy
├── gradlew, gradlew.bat
├── gradle/wrapper/
│   ├── gradle-wrapper.jar
│   └── gradle-wrapper.properties
├── core/
│   ├── build.gradle
│   └── src/
│       ├── main/java/br/com/rotina/core/
│       │   ├── dominio/                categoria, organograma, fixo, bloco, realizado
│       │   ├── tempo/                  períodos, calendário civil e duração real
│       │   ├── validacao/              cotas, conflitos e exclusão
│       │   ├── geracao/                conversão, alocação e relatório
│       │   ├── aplicacao/              casos de uso e comparações
│       │   ├── portas/                 repositórios, transação e arquivos
│       │   ├── impressao/              rascunho, medição, páginas e PDF
│       │   └── persistencia/           catálogo SQL e plano de migrações
│       ├── main/resources/br/com/rotina/core/
│       │   ├── sql/migracoes/V001.sql
│       │   ├── sql/consultas/
│       │   └── impressao/              métricas, fonte local e licença
│       └── test/java/br/com/rotina/core/
├── desktop/
│   ├── build.gradle
│   └── src/main/
│       ├── java/br/com/rotina/desktop/
│       │   ├── inicializacao/
│       │   ├── telas/                  controladores e navegação
│       │   ├── sqlite/                 JDBC e executor dedicado
│       │   ├── impressao/              prévia e PrinterJob
│       │   └── backup/                 seletor de arquivos
│       └── resources/                  FXML, CSS, ícones e mensagens_pt_BR.properties
└── android/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/br/com/rotina/android/
        │   ├── telas/                  Activity, Views e adaptadores
        │   ├── sqlite/                 SQLiteOpenHelper e executor próprio
        │   ├── impressao/              prévia e PrintDocumentAdapter
        │   └── backup/                 Storage Access Framework
        └── res/                       layout, drawable, values, values-night e xml
```

**Direção das dependências.** `desktop → core ← android`. Uma ação de tela produz um pedido ao núcleo. O caso de uso valida o pedido e opera pelas portas. O adaptador executa SQL parametrizado e entrega os resultados à interface. O gerador recebe dados imutáveis e devolve uma proposta. Só o comando de aplicar inicia a gravação. Textos localizados ficam em recursos. O núcleo entrega valores e códigos de mensagem, incluindo o excesso exato em minutos.

**Java 17 e API 26.** O núcleo só usa classes e métodos existentes na API 26. Exemplos seguros incluem `LocalDate` e `YearMonth` nas operações básicas. Evitar APIs posteriores como `Stream.toList()`. A compilação JVM por si só não prova compatibilidade. Conferir assinaturas e executar os caminhos do núcleo em um dispositivo API 26. Manter o desugaring normal da linguagem pelo D8, sem dependência de *core library desugaring*. [Java no Android](https://developer.android.com/build/jdks) e [LocalDate na API 26](https://developer.android.com/reference/java/time/LocalDate)

**Desktop independente.** Incluir `core` e `desktop` por padrão. Acrescentar `android` somente com `-PcomAndroid=true`. Resolver o plugin Android exclusivamente dentro desse módulo. Não declarar AGP no build raiz nem acessar SDK, `local.properties` ou ferramentas Android durante a configuração padrão. A prova será executar `.\gradlew.bat :core:test :desktop:build` com JDK 17 e sem SDK em um clone limpo. O primeiro build pode baixar ferramentas e bibliotecas.

**Execução.** Um executor serial por banco, transações curtas e consultas delimitadas ao período visível. Fazer geração e paginação sobre uma cópia imutável fora da thread gráfica e fora da transação de escrita. Na aplicação, reler os dados relevantes e abortar se mudaram desde a prévia. Entregar resultados por `Platform.runLater` ou `Activity.runOnUiThread`, descartando retornos de telas encerradas. Carregar telas sob demanda e guardar apenas a última consulta por tela ativa, invalidada a cada gravação. Atualizar “hoje” ao abrir ou retomar a tela. Nenhum relógio em segundo plano.

## B. Dados

**[Abrir o esquema SQLite integral](core/src/main/resources/br/com/rotina/core/sql/migracoes/V001.sql)** · Versão 1 · 10 tabelas, 3 visões, 6 gatilhos e 7 índices explícitos, além dos criados por chaves únicas.

```text
organogramas         1 ─── 0..N itens_organograma
categorias           1 ─── 0..N itens_organograma
categorias           1 ─── 0..N compromissos_fixos
compromissos_fixos   1 ─── 0..N excecoes_fixas
categorias           1 ─── 0..N blocos
compromissos_fixos   0..1 ─ 0..N blocos
blocos               1 ─── 0..N realizado_diario

configuracoes     uma linha por instalação
anotacoes         até uma nota por dia
faixas_livres     zero ou mais trechos protegidos por dia

orcamentos        limite e soma de cotas por organograma
estado_blocos     conclusão e minutos realizados por bloco
conflitos_blocos  pares de blocos materializados que se interceptam
```

Um **cronograma** é a consulta dos blocos que intersectam o período. Não precisa de um cabeçalho que duplique datas. Um organograma pode ser alterado sem deslocar blocos já gravados. O histórico do planejado vem dos próprios blocos.

### Contratos de tempo

- O intervalo inclui o início e exclui o fim. Um bloco que termina às 09h permite outro às 09h. O dia tem 1.440 minutos civis. O limite semanal é 10.080. Os limites de 28, 29, 30 e 31 dias são 40.320, 41.760, 43.200 e 44.640 minutos.
- Armazenar a data ISO de início, o minuto do dia e a duração inteira. A hora final é derivada. Fim anterior ao início indica o dia seguinte. Horas iguais exigem a escolha explícita de dia completo. Proponho limitar um bloco a 24 horas civis e dividir atividades maiores após confirmação. A granularidade padrão é 15, ajustável para 5, 10 ou 30. Mudá-la preserva o histórico.
- Sono das 23h às 07h gera um registro de 480 minutos. O dia de início usa 60 e o seguinte usa 420. Consultar desde a véspera e recortar. Somar uma vez por interseção, inclusive entre semanas, meses e anos.
- Concluir em um toque sugere os minutos planejados. A pessoa pode informar outro valor, inclusive zero. Sem horários reais, ratear os minutos pelos trechos planejados em proporção à duração, com as maiores frações primeiro e empate pela data mais antiga. Gravar uma parcela de zero para uma conclusão de zero minutos. A ausência de parcelas indica pendência.
- Com horários reais, usar as duas extremidades com data, hora e deslocamento UTC explícito. Calcular os instantes e cortar nas meias-noites do fuso de referência da execução, inicialmente o do início. Se houver viagem, converter o fim ao mesmo referencial antes do corte, conservando o instante. Guardar em cada parcela as pontas do trecho com deslocamento, o fuso e os minutos. O realizado pertence ao dia real, mesmo se diferir do planejado. Validar precisão em minutos. Se os horários divergirem dos minutos digitados, pedir a correção antes de salvar.
- Em lacuna de horário de verão, pedir horário válido. Em hora repetida, mostrar as duas opções de deslocamento. Em Nova York, 01h30–03h30 em 08/03/2026 representa 120 minutos planejados e 60 decorridos. Em 01/11/2026, 00h30–02h30 representa 120 planejados e 180 decorridos. O histórico usa as parcelas gravadas, sem recalcular com o fuso atual. [Regras de fuso do Java](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/zone/ZoneRules.html#getValidOffsets(java.time.LocalDateTime))

### Integridade e persistência

| Responsável | Regra |
|---|---|
| SQLite | Chaves estrangeiras por conexão, intervalos inteiros, sinais, cores, pares de campos opcionais, período único, cotas por categoria, exceção e ocorrência únicas, proibição de sobreposição entre blocos armazenados, bloqueio de excesso ao inserir ou alterar cota. |
| Núcleo | Datas válidas com `java.time`, normalização de nomes em português, recorrência, conflitos com fixos ainda não materializados, cálculo de parcelas reais, faixas protegidas, arredondamento, coerência de importação e mensagens. O formato SQL de algumas datas é apenas estrutural. `NOCASE` sozinho não resolve todas as diferenças de caixa dos acentos. |
| Adaptadores | Ligar chaves estrangeiras e WAL, parametrizar e reutilizar instruções, capturar erros e desfazer a transação inteira em falha. Preparar primeiro as reduções de cota e depois os aumentos. Para trocar horários sem colisões temporárias, validar o estado final e substituir em lote apenas os registros permitidos, preservando identificadores e vínculos. |

**Recorrência.** Segunda é o bit 0 da máscara e domingo o bit 6. A vigência é inclusiva na data de início da ocorrência. Uma exceção cancela ou muda o horário dessa data. Ao editar uma série com histórico, encerrar a vigência antiga e criar outra para o futuro. Preservar ocorrências concluídas. A validação testa dias semanais compatíveis em vigências que se cruzam, inclusive deslocamentos de um dia. Para recorrências sem fim, procurar a primeira ocorrência comum sem exceção avançando de sete em sete sobre as exceções finitas. Testar também cada exceção alterada e seus vizinhos. Mostrar os primeiros conflitos com título, dia e faixa. A ocorrência materializada usa a chave do compromisso e a data de início. Reutilizar essa chave na regeneração.

**Exclusão.** Se a categoria tiver blocos, fixos ou cotas, bloquear sua exclusão. Oferecer arquivamento ou reatribuição após prévia e confirmação. No segundo caso, somar cotas coincidentes, validar o conjunto e mover os vínculos em transação. Arquivar mantém o histórico e os fixos vigentes, impede novas escolhas e sinaliza cotas ainda vinculadas. Excluir um organograma confirmado remove seus itens. Excluir uma série sem histórico remove suas exceções. A restrição em `realizado_diario` impede apagar o bloco concluído por acidente. Toda operação destrutiva mostra o impacto e pede confirmação. Guardar o estado anterior para desfazer a última operação simples enquanto os dados permanecerem iguais.

**Horário removido.** Ao remover um bloco comum, registrar o intervalo em `faixas_livres`, separado por dia e unindo trechos contíguos ou sobrepostos. O gerador ignora essa faixa. Se a pessoa criar um bloco manual nela, confirmar a liberação do trecho ocupado, preservando o restante. Um fixo posterior prevalece e gera aviso. Excluir só do rascunho de impressão não cria reserva.

**Migrações.** O arquivo SQL é autônomo para banco vazio. Na Etapa 1, o mesmo corpo passará ao recurso `V001.sql`. Separar comandos com marcadores explícitos preservando cada gatilho inteiro. No desktop, ativar `foreign_keys` e WAL antes da transação, ler `user_version`, aplicar versões consecutivas, validar integridade, atualizar a versão e confirmar. No Android, usar `onConfigure` e habilitar WAL no helper. Executar só o corpo nas transações de criação e atualização do `SQLiteOpenHelper`, que gerencia a versão. Evitar duas transações aninhadas. Em falha, manter a versão anterior. Recusar versão futura, preservar o original e testar cada caminho de atualização em cópia. [SQLiteOpenHelper](https://developer.android.com/reference/android/database/sqlite/SQLiteOpenHelper) e [chaves estrangeiras](https://sqlite.org/foreignkeys.html)

**Backup manual proposto.** Um `.db` SQLite portátil, sem sincronização. Parar novos pedidos ao executor, finalizar leituras e escritas, fazer checkpoint e fechar todas as conexões antes de copiar um banco WAL. Se houver bloqueio, adiar a exportação. Reabrir o original inclusive em cancelamento. Escrever uma cópia independente no destino escolhido. No Android, usar o seletor do sistema e preferir um destino local. Avisar que o arquivo contém dados pessoais em claro.

Na restauração, copiar a entrada para área temporária privada. Abrir a cópia isolada sem executar SQL trazido pelo arquivo. Verificar assinatura, tamanho, versão, esquema permitido, integridade, chaves, tipos e invariantes. Recusar estruturas inesperadas e versões futuras. Migrar só a cópia com migrações locais confiáveis, conferir a contagem por tabela e mostrar o resumo. Pedir confirmação antes de substituir. Manter uma cópia de recuperação local até reabrir e validar o banco novo. Em erro ou interrupção, restaurar a cópia anterior. Usar área interna sem backup automático, desabilitar Auto Backup e excluir dados de extração e transferência no Android. Conferir comportamento do fabricante. [Backup automático no Android](https://developer.android.com/identity/data/autobackup) e [WAL](https://sqlite.org/wal.html)

## C. Telas

Esboços de conteúdo com dados fictícios. No computador, usar navegação lateral e área de detalhe. No celular, Hoje, Semana e Mês ficam ao alcance do polegar e as demais telas aparecem em “Mais”. Abrir detalhes em tela própria quando faltar largura. Os controles entre colchetes representam ações.

### 1 · Hoje

```text
[‹]  Terça, 22 dez 2026  [›]             [Imprimir]
Estudo    Plano 2h00  Feito 0h45  Dif. −1h15 (−62,5%)
[✓] 08:00–09:00   Estudo  · Matemática     [45 min]
[ ] 12:00–13:00   Alimentação · Almoço       Fixo
[ ] 15:00–16:00   Estudo  · Exercícios       Travado
[+ Bloco]   [Gerar]   [Anotação do dia]   [Resumo]
```

Ao tocar em concluir, sugerir a duração planejada e permitir editar minutos e horas reais. No detalhe, mostrar título, descrição, categoria, data, início, fim, trava, mover, duplicar, dividir e remover. Arrastar com prévia de colisões no computador. Oferecer campos equivalentes por teclado, toque longo no celular e menu acessível sempre visível. Em dia vazio, oferecer “Criar primeiro bloco” e “Configurar organograma”.

### 2 · Semana

```text
[‹] 21–27 dez 2026 [›]                [Gerar semana]
        Seg    Ter    Qua    Qui    Sex    Sáb    Dom
08h     Sono   Est.   Est.    —     Est.    —      —
12h     Alm.   Alm.   Alm.   Alm.   Alm.   Alm.   Alm.
[Estudo ▾]  Plano 10h   Feito 6h   Dif. −4h (−40%)
[Ver dia]   [Comparar categorias]
```

No celular, seletor de dia e lista abaixo do resumo semanal. As abreviações têm nomes completos acessíveis. A semana inicia no dia configurado.

### 3 · Mês

```text
[‹] Dezembro 2026 [›]                    [Gerar mês]
Seg    Ter    Qua    Qui    Sex    Sáb    Dom
        1      2      3      4      5      6
 7      8      9     10     11     12     13
14     15     16     17     18     19     20
21    [22]    23     24     25     26     27
28     29     30     31
[Estudo ▾]  Plano 40h   Feito 30h   Dif. −10h (−25%)
[Ver dia 22]   [Comparar categorias]
```

Nas três visões, exibir total e detalhamento por categoria. Diferença = realizado − planejado. Percentual = diferença dividida pelo planejado × 100. Para plano zero, indicar “sem base” e mostrar a diferença em minutos. Usar apenas inteiros para o tempo e arredondar o percentual na apresentação.

### 4 · Categorias

```text
Categorias                         [+ Nova] [Arquivadas]
Sono | Estudo | Alimentação | Tempo livre | Hobby
Nome [Estudo]       Cor [#12685C]     Amostra ■
Preferência [08:00] até [11:00]      [Sem preferência]
Blocos      [30 min] a [90 min]
[Salvar]   [Arquivar]   [Reatribuir]   [Excluir]
```

Com vínculos, informar as contagens antes da escolha. Exemplo de mensagem “Há 32 blocos e 1 compromisso usando Estudo. Arquive ou reatribua para manter o histórico.”

### 5 · Organogramas

```text
[Dia] [Semana] [Mês]     22 dez 2026      [Copiar de]
Livre 11h00 de 24h00       Distribuído 13h00  (54,2%)
[█████████████░░░░░░░░░░░]  13h distribuídas | 11h livres
Categoria       Cota    % do dia   Usado    Saldo
Sono            8h00     33,3%     8h00     0h00
Estudo          2h00      8,3%     0h45     1h15
Alimentação     1h30      6,3%     0h30     1h00
Tempo livre     1h00      4,2%     0h00     1h00
Hobby           0h30      2,1%     0h00     0h30
[+ Categoria]                         [Salvar] [Gerar]
```

Fixar o saldo livre no topo durante a rolagem. O gráfico usa retângulos e legenda textual. No celular, cada linha pode ocupar duas linhas de texto. Saldo da categoria = cota − realizado no período. Livre = capacidade civil − soma das cotas. Ao passar 15 minutos do limite, substituir o saldo por “Excesso de 15 min”, apontar o campo e desabilitar Salvar.

### 6 · Compromissos fixos

```text
[+ Compromisso]     Almoço              Alimentação
[Seg] [Ter] [Qua] [Qui] [Sex]  Sáb   Dom
Das [12:00] às [13:00]    De [01/12/2026] a [Sem fim]
Exceções    25/12 · Cancelado              [+ Exceção]
[Ver conflitos]        [Salvar]        [Encerrar série]
```

Uma colisão lista os dois títulos, o intervalo comum e a data. Abrir a ocorrência ou a série para corrigir. Um fixo sem cota recebe aviso e continua válido.

### 7 · Gerar cronograma

```text
[Semana ▾]  21–27 dez 2026       Passo 15 min
Diário de 21/12 × 7           [Ver conversão]
(●) Regenerar preservando alterações   ( ) Gerar do zero
[Simular]     5 fixos · 2 travados · 3 concluídos
Estudo   Cota 14h   Planejado 12h   Faltam 2h
Agenda sem blocos 1h30 · Maior intervalo permitido 20 min
[Ver motivos]            [Cancelar]    [Aplicar proposta]
```

Distinguir conflitos que bloqueiam e avisos que permitem aplicar. Antes de gerar do zero, discriminar edições, travas e reservas a descartar. Confirmar o conjunto de alterações. A simulação não grava.

### 8 · Revisão de impressão

```text
22/12/2026   RASCUNHO · Só para esta impressão
[Editar texto e horário] [Subir] [Descer] [Remover]
08:00–09:00  Estudo       Matemática
12:00–13:00  Alimentação  Almoço
Resumo do organograma   13h distribuídas · 11h livres
┌────────────── Página 1 de 1 ────────────────┐
│ Terça-feira, 22 de dezembro de 2026         │
│ □ 08:00–09:00  Estudo        Matemática     │
│ □ 12:00–13:00  Alimentação   Almoço         │
│ Horas por categoria · Anotações             │
└─────────────────────────────────────────────┘
[Ampliar] [Imprimir] [Salvar PDF] [Aplicar ao cronograma]
```

O quadro ilustra a prévia. A página usa a geometria da seção F. Ao fechar com alterações, oferecer descarte confirmado. “Aplicar ao cronograma” apresenta diferenças e valida as mesmas regras da agenda. A ordem de impressão é exclusiva do rascunho. Bloquear a aplicação de mudanças em fixos e exclusões de concluídos. Direcionar a edição de série ao cadastro de fixos.

### 9 · Ajustes e backup

```text
Passo [15 min ▾]   Início da semana [Segunda ▾]
Tema do sistema · Banco local deste aparelho
[Exportar .db]                     [Importar .db]
Prévia da importação     Versão 1 · 5 categorias · 82 blocos
Substituir os dados locais deste aparelho
[Cancelar]                           [Confirmar substituição]
```

Só liberar a confirmação após validar a cópia. Manter a origem caso o seletor seja cancelado. Explicar no ajuste semanal que alterar o início da semana muda as próximas consultas e preserva os períodos anteriores por data.

**Critérios comuns.** Tema claro ou escuro conforme o sistema. Contraste AA, estado identificado por texto além de cor, foco visível e ordem de leitura lógica. Android com alvos de 48 × 48 dp, texto em sp, fonte grande e TalkBack. Desktop com Tab, Shift+Tab, Enter, Esc, Ctrl+N para novo bloco e Ctrl+P para revisão. Sem animações custosas.

## D. Gerador

### Fonte e arredondamento

Cada organograma pertence a um período. Recomendo manter a prioridade do pedido. Em multiplicações, usar como referência o diário ou a semana que contém o primeiro dia do destino e mostrar a origem. Permitir escolher outra referência antes da simulação. Assim, uma terça-feira atípica só será repetida se a pessoa aceitar a prévia.

| Destino | Preferência | Se faltar | Última opção |
|---|---|---|---|
| Dia | Diário da data | Semanal da data ÷ 7 | Mensal da data ÷ dias desse mês |
| Semana | Semanal com esse início | Diário do primeiro dia × 7 | Somar as frações mensais dos 7 dias usando o mês de cada dia |
| Mês | Mensal com esse início | Diário do dia 1 × dias do mês | Semanal que contém o dia 1 × dias do mês ÷ 7 |

- Não encadear conversões. Uma fonte com cotas zero continua sendo uma fonte. Se faltar um dos meses para converter uma semana, indicar o mês ausente. Sem fonte completa, mostrar os compromissos e blocos preservados, sem gerar nem apagar nada. Dar acesso ao editor.
- Usar razões de inteiros de 64 bits, com denominador comum para a conversão. Para cada categoria, calcular a parte inteira da cota convertida em passos de `g` minutos. Fixar o total de passos em `piso(soma exata / g)`. Repartir a diferença entre esse total e a soma dos pisos pelas maiores frações, um passo por categoria, com desempate pelo ID crescente. O resíduo total menor que um passo continua livre e aparece no relatório. Nunca elevar o total acima da conversão ou da capacidade do destino.
- Exemplo corrigido na Etapa 1. Para cotas semanais de 105 e 165 minutos com passo 10, os valores diários são 15 e 23 minutos e 4/7. Os pisos já distribuem os três passos completos em 10 e 20 minutos. Para 125 e 165 minutos semanais, há quatro passos completos e os pisos consomem três. O quarto vai à primeira categoria pelo maior resto, resultando em 20 e 20 minutos. Exibir a origem e o ajuste antes de aplicar.
- Cota direta é o teto original, inclusive após a troca do passo. Só o saldo para novos blocos é truncado na grade. Comparar o orçamento escolhido com as alternativas completas por categoria, antes do arredondamento, e informar divergências sem bloquear.
- Uma semana que cruza o mês usa o mês de cada data. Por exemplo, de 26/01 a 01/02/2026, cotas mensais de 620 e 840 min para Estudo dão `6 × 620/31 + 1 × 840/28 = 150 min`. O resultado para 15 min é exato.

### Preservação e conflitos

| Situação | Regenerar | Gerar do zero, após confirmar |
|---|---|---|
| Fixo vigente | Manter exatamente uma ocorrência | Manter |
| Concluído e realizado | Manter | Manter |
| Manual, editado ou travado sem conclusão | Manter | Descartar e recalcular |
| Automático sem proteção | Recalcular | Recalcular |
| Faixa deixada livre por remoção | Excluir dos horários candidatos | Limpar dentro do período |
| Bloco que cruza a borda externa do período | Preservar inteiro e debitar só a interseção | Mesma proteção, avisar e oferecer ampliar o período |

Se duas obrigações preservadas se chocam, exibir o conflito e parar antes de gravar. Não mover fixos. Para uma categoria sem cota ou acima da cota, manter seus fixos e avisar. Se edições prévias já excederem a cota, conservar o histórico e as proteções, destacar a inconsistência e bloquear **novos** minutos dessa categoria. Somar o tempo planejado, sem descontar o realizado uma segunda vez.

### Pseudocódigo

```text
SIMULAR(período, modo, dados, passo)
  ordenar entradas por data, minuto e identificador estável
  resolver orçamento, conversões, divergências e avisos
  expandir as séries desde a véspera, aplicar vigência e exceções
  reunir fixos e preservados pela chave da ocorrência ou ID do bloco
  verificar as bordas também contra os vizinhos fora do período
  detectar colisões por varredura de intervalos ordenados
  se houver conflito ou faltar fonte completa
      devolver diagnóstico e conservar o cronograma atual

  construir grade de passos inteiros do período, em ordem civil
  marcar como indisponível todo passo tocado por uma obrigação
  no modo regenerar, marcar também as faixas deixadas livres
  debitar das cotas os minutos exatos preservados, cortados por dia
  registrar excesso, ausência de cota e sobras menores que um passo

  para cada categoria ativa com saldo positivo
      mínimo ← arredondar mínimo para cima na grade, padrão um passo
      máximo ← arredondar máximo para baixo na grade, padrão um dia
      se mínimo > máximo ou saldo < mínimo
          registrar motivo e pular categoria
      contar passos disponíveis na janela preferida, ou no dia todo
  ordenar categorias por menor razão entre disponibilidade e demanda,
      depois por maior mínimo, depois pelo menor ID

  para cada categoria nessa ordem
      enquanto o saldo comportar o mínimo
          calcular os comprimentos livres a partir de cada passo, de trás para frente
          para cada início livre em ordem de data e horário
              limitar duração por trecho livre, máximo, saldo e borda do período
              considerar também o fim da janela, o alvo diário e a duração
                  que deixa exatamente o mínimo para um bloco posterior
              descartar durações fora dos limites ou fora da grade
              avaliar o candidato pelas prioridades abaixo
          se não existir candidato válido, registrar motivo e encerrar a categoria
          escolher o melhor, reservar a faixa e abater a duração do saldo
          dividir a carga diária na meia-noite, conservando um só bloco

  conferir cotas, preservação e sobreposições da proposta final
  devolver blocos ordenados, diferenças, minutos livres e motivos por categoria

APLICAR(proposta)
  pedir confirmação das perdas previstas, se houver
  revalidar que as entradas permanecem iguais na transação de escrita
  se mudaram, cancelar e pedir nova simulação
  gravar somente as diferenças em lote, ou desfazer tudo em caso de erro
```

**Como escolher um candidato.** Priorizar, nesta ordem, distribuição equilibrada, maior proporção na janela preferida, evitar resto positivo menor que o mínimo, adjacência à mesma categoria quando puder unir sem exceder o máximo, maior duração, data e início mais cedo. Nunca fundir com um fixo ou um preservado. Respeitar janelas que atravessam a meia-noite. Elas são preferências. Se necessário, sair da janela com aviso.

Para equilibrar, dividir a cota em passos pelos dias. O quociente forma a meta diária e os passos excedentes vão para os dias de menor carga preservada, com desempate por data. Usar como primeiro critério a maior redução do desvio quadrático em relação às metas, calculada apenas nos um ou dois dias tocados. Incluir, entre os comprimentos candidatos, o que aproxima a carga de cada dia de sua meta. Se os outros dias não comportarem mais blocos, admitir desvio. A cota do período continua obrigatória. Cada seleção consome pelo menos um passo e o número de candidatos é finito.

**Exemplo de relatório.** Estudo tem 120 min de cota, um fixo de 30 e um bloco editado de 45. O saldo gerável é 45. Com mínimo de 30, uma lacuna de 30 e outra de 15, a proposta aloca 30 e registra “Faltam 15 min de Estudo. O menor bloco permitido é de 30 min.” A agenda conserva 15 min disponíveis. Se o organograma distribuiu todas as 24 horas, o valor **livre no orçamento** continua zero. A categoria **Tempo livre** tem a própria cota e pode ocupar blocos como qualquer outra.

**Custo.** Seja `D` o número de dias, `F` o número de séries, `X` o total de exceções lidas, `N` o total de ocorrências, faixas e blocos consultados, `C` o de categorias, `S = 1440 × D / g` e `B` o número de novos blocos. Usar exceções ordenadas por série e data e mesclar em uma passagem. A expansão custa `O(F × (D + 2) + X)`. Ordenação e validação custam `O(N log N + C log C)` para apontar o primeiro conflito de cada intervalo. Para listar todos os pares, acrescentar o tamanho da saída. Com somas prefixadas da janela por categoria e comprimentos livres por varredura, avaliar um número constante de opções por início custa `O((C + B) × S)`. A memória de trabalho, reutilizando os vetores, é `O(S + N + X + C × D + B)` além das séries de entrada.

No pior caso de 31 dias e passo de 5 min há 8.928 posições e `B ≤ S`. O método é guloso, determinístico e pode deixar uma solução melhor sem explorar. O relatório deve dizer “não alocado com estas restrições” quando não houver prova de impossibilidade. Medir o caso de muitos blocos mínimos antes de decidir se vale indexar lacunas por comprimento.

## E. Dependências

A [tabela integral](Dependencias.md) discrimina versões, tamanhos, função, alternativas nativas e justificativas de cada biblioteca. A proposta separa as dependências de produção das de teste e construção.

| Uso | Seleção | Soma dos artefatos consultados |
|---|---|---:|
| Núcleo em execução | Java 17, subconjunto disponível no Android 26 | 0 B externos |
| Desktop Windows x64 | JavaFX 17.0.21 com FXML e SQLite JDBC 3.55.0.0 | 21,70 MB |
| Android | RecyclerView 1.2.1, ViewBinding 8.10.1 e oito transitivas previstas | 1,30 MB |
| Testes do núcleo | JUnit Jupiter 5.12.2 e plataforma correspondente | 1,16 MB |

Sem biblioteca de gráficos, ORM ou otimizador. Um recurso de fonte local para a impressão está orçado à parte. Os totais não permitem prever diretamente o tamanho do APK.

## F. Impressão

**Decisão proposta — opção B, escritor PDF mínimo compartilhado.** O checklist exige poucas primitivas. Uma página idêntica nas duas plataformas é mais útil aqui que um conjunto amplo de funções de edição de PDF.

| Estratégia | Custo e dependências | Fidelidade e manutenção |
|---|---|---|
| A · PDFBox | Como referência, PDFBox 3.0.5, FontBox, PDFBox IO e Commons Logging somam cerca de 3,82 MB em JARs para desktop. Há um porte separado para Android. | Bom suporte a fontes incorporadas e estruturas complexas. Seria preciso conciliar os dois ambientes e testar a identidade entre versões. |
| B · Escritor próprio no núcleo | Nenhum JAR de PDF adicional. Exige manter o escritor, suas métricas e testes de leitores. | Mesmo código gera o arquivo dos dois lados. Suporta linhas, caixas e texto WinAnsi. A fonte base pode ter desenho ligeiramente diferente entre leitores. |
| C · Só sistema | Sem dependência de PDF externa. Android tem impressão em PDF e o desktop depende do serviço de impressão disponível. | Menor custo inicial. Não garante salvar diretamente em PDF em todo computador nem gerar o mesmo arquivo nas duas plataformas. |

Referências para a comparação A incluem as [dependências do Apache PDFBox](https://pdfbox.apache.org/3.0/dependencies.html), os [artefatos da versão 3.0.5](https://repo.maven.apache.org/maven2/org/apache/pdfbox/pdfbox/3.0.5/) e o [porte para Android](https://github.com/TomRoush/PdfBox-Android). A opção B usa os conceitos de fontes padrão e WinAnsi da [referência PDF da Adobe](https://opensource.adobe.com/dc-acrobat-sdk-docs/pdfstandards/pdfreference1.3.pdf#page=322).

### Desenho e medição no núcleo

- A4 retrato, 210 × 297 mm, margens de 15 mm e área útil de 180 × 267 mm. Origem superior esquerda. Guardar geometria em milésimos de milímetro e converter somente no destino pela razão 72 pontos para 25,4 mm.
- Cabeçalho de 18 mm com data e número da página. Corpo de 205 mm. Rodapé reservado de 44 mm para totais por categoria e pautas. Um resumo excepcionalmente longo continua em outra página com cabeçalho repetido e espaço para notas no final.
- Linha com 8 mm para a caixa e respiro, 30 para o horário, 40 para a categoria e 102 para a tarefa. Desenhar um quadrado de 4 mm. Usar nomes em preto, separadores visíveis e fonte de 10,5 pt no corpo. Altura mínima de 7 mm por item, aumentando 5 mm por linha de continuação. Cabem 29 itens simples em 203 mm. O item 30 inicia outra folha. Levar itens de várias linhas inteiros à página seguinte quando possível. Se um item isolado ultrapassar a área útil, repetir o horário e marcar “continuação”, sem adicionar outra caixa.
- Usar Courier base-14 com avanço de 600 milésimos do corpo por caractere WinAnsi. Em 10,5 pt, cada avanço ocupa cerca de 2,22 mm. O núcleo normaliza texto em NFC, mede, quebra em espaços e divide palavras que excedam a coluna. A prévia usa fonte monoespaçada empacotada nas posições calculadas. O desenho local não recalcula quebras. Imprimir a caixa como retângulo, inclusive se a prévia textual usa um símbolo.
- Validar acentos, cedilha, parênteses, barra invertida e controles. Escapar os textos do fluxo PDF, calcular comprimentos e deslocamentos em bytes. Fixar a ordem dos objetos e omitir metadados variáveis. Caracteres sem correspondência, como certos emojis, são destacados no rascunho. Exigir a troca autorizada ou a edição só para impressão. Nunca alterar o título original em silêncio.
- Cada plataforma recebe a mesma lista imutável de páginas, textos posicionados, retângulos e linhas. Usar o mesmo rascunho também para o resumo por categoria e identificar separadamente as cotas originais. Comparar as coordenadas das duas prévias, o conteúdo e os bytes do PDF para entradas normalizadas idênticas. A aparência exata do glifo pode variar com a substituição de Courier. Se identidade de contorno ou Unicode amplo forem indispensáveis, reabrir a decisão da fonte antes de implementar.

### Destino

No desktop, renderizar a prévia e a folha física a partir do modelo em um nó JavaFX. Usar [PrinterJob](https://openjfx.io/javadoc/17/javafx.graphics/javafx/print/PrinterJob.html), validar área imprimível e tratar ausência de impressora, cancelamento e erro de página. Se a área real for insuficiente, avisar e refazer a prévia para uma margem compatível. Salvar o PDF pelo escritor do núcleo independentemente da impressora.

No Android, `PrintManager` recebe um [PrintDocumentAdapter](https://developer.android.com/reference/android/print/PrintDocumentAdapter). Em `onLayout` conferir papel, margens e quantidade de páginas. Em `onWrite` produzir somente as páginas pedidas, em executor próprio, verificar cancelamento e concluir o callback. O escritor B dispensa `PrintedPdfDocument`. Salvar diretamente pelo [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files) com `ACTION_CREATE_DOCUMENT` e `application/pdf`. Fechar os fluxos em sucesso, erro ou cancelamento. Não pedir acesso amplo ao armazenamento.

## G. Riscos

| Risco ou escolha | Decisão proposta e critério de revisão |
|---|---|
| Java 17 chamar API ausente no Android 8 | Rever assinaturas do núcleo, verificar o APK e exercitar os mesmos casos em API 26. Evitar funções SQL modernas como tabelas STRICT. |
| Uma atualização parcial apagar histórico | Executar migrações numa transação, conferir chaves e manter cópia recuperável em operações de risco. Testar interrupção durante importação e restauração. |
| Concorrência em WAL | Serializar escritas, impedir checkpoint concorrente com gravações ou outro checkpoint e fechar conexões antes de exportar. O [SQLite documenta uma falha rara em WAL](https://sqlite.org/wal.html#walreset) corrigida na linha 3.51.3 e posteriores, com alguns retroportes. Verificar o SQLite efetivo do aparelho. |
| Troca do dia inicial da semana | Manter a data original de cada semana gravada. Oferecer cópia explícita para a nova semana e avisar se a semana antiga se sobrepõe. |
| Plano inviável ou excessivamente fragmentado | Simular antes, informar resíduos por motivo e comparar com casos pequenos de solução conhecida. Medir mês saturado e janelas noturnas. |
| Dependências Android antigas para evitar Kotlin | Confirmar grafo, APK, navegação e acessibilidade no Android 8 e alvo 36. Rever antes da implementação se a versão escolhida impedir esses objetivos. |
| Tema no JavaFX 17 | No Windows, consultar a preferência local ao iniciar e ao voltar ao primeiro plano. Tratar falha com tema claro legível. Manter o adaptador de tema isolado para outros sistemas. |
| Papel fora de A4 ou caractere incompatível | Mostrar a limitação na prévia. Nunca cortar texto nem reduzir a fonte abaixo de 10 pt. Validar arquivos de uma e duas páginas em leitores independentes. |
| Medições preliminares confundidas com aceite | Só o banco sintético e os arquivos de dependências têm medidas nesta etapa. Abertura, RAM, consulta com renderização, geração, PDF, consumo ocioso e APK continuam pendentes. |

**Critério de passagem.** Aprovar os contratos, os padrões abaixo e as limitações de PDF. O [plano de validação](Validacao.md) separa ensaios concluídos, critérios das próximas etapas e comandos que só existirão após a criação dos módulos.

## H. Decisões para aprovação

| Nº | Pergunta | Padrão se não houver resposta específica |
|---|---|---|
| 1 | O organograma pertence a um período ou funciona como modelo reutilizável? | **Período específico**, com opção de copiar. Para multiplicar, sugerir a referência do primeiro dia e exibir a conversão antes de aplicar. |
| 2 | O que guardar em anotações? | **Uma nota de texto por dia**, editável em Hoje. Descrições ficam no bloco. O checklist mantém as pautas em branco. |
| 3 | O horário de um bloco removido pode ser preenchido na regeneração? | **Manter a faixa sem geração automática** até liberá-la ou confirmar “Gerar do zero”. A cota pode ser realocada em outro horário. Remover um fixo exige uma exceção da série. |
| 4 | Uma edição manual pode se sobrepor a um compromisso fixo? | **Bloquear** e apontar o conflito. Para liberar a faixa, alterar a série ou registrar uma exceção antes. |
| 5 | Trabalho e Aula entram como categorias iniciais? | **Manter as cinco originais.** Trabalho e Aula poderão ser cadastradas e associadas a fixos. |
| 6 | O backup de um aparelho deve abrir no outro? | **Sim**, como cópia manual integral em `.db`, validada e confirmada, preservando bancos independentes. |
| 7 | O PDF precisa aceitar caracteres fora do WinAnsi, como emojis? | **Usar WinAnsi para PT-BR**, destacar caracteres incompatíveis e permitir editá-los só no rascunho. Se forem essenciais, rever fonte e escritor antes da implementação. |

**Próximo passo após aprovação.** Etapa 1, com o núcleo Java, recursos SQL, testes JUnit 5, Gradle Wrapper, README e regras de exclusão do Git. As interfaces, o backup operacional e o empacotamento continuam nas etapas previstas.
