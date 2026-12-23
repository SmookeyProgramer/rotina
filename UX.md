# Rotina · Plano de interface

A ordem abaixo vale para Windows e Android. Os ensaios usam agendas fictícias.

| Prioridade | O que muda | Como conferir |
|---|---|---|
| 1. Leitura | Fundo preto, painéis em cinza quente, textos em branco-osso e dourado envelhecido para a seleção e a ação principal. Títulos com serifa, campos e horários sem serifa. | Ler nomes, valores, erros, itens concluídos e botões em tela pequena e grande. A folha impressa continua branca. |
| 2. Orientação | Tornar visíveis a seção atual, o período, a data e o caminho de volta. Explicitar os destinos do menu e a sequência de distribuir horas, detalhar tarefas e gerar horários. | Alternar entre dia, semana e mês. Abrir checklist, geração, impressão e ajustes sem perder a referência da data. |
| 3. Hierarquia | Resumo de horas, agenda com horários fáceis de localizar, ações destrutivas separadas das frequentes e estados vazios com uma ação sugerida. | Criar um bloco, salvar cotas, editar uma tarefa e encontrar as opções de cada item. |
| 4. Identidade | Ampulheta desenhada em linhas finas, motivos Memento Mori e Esto Vir em posições discretas. Conservar a cor de identificação escolhida para cada categoria. | Verificar consistência dos ícones, margens e títulos e legibilidade da seleção sem depender só da cor. |
| 5. Validação | Repetir os ensaios locais, gerar as capturas do Windows e exercitar os controles do Android com a biblioteca Rust. | Validar os pacotes e registrar as limitações de teste em aparelho físico. |

Os cálculos, os dados gravados, as regras da agenda, o formato de backup e a composição do PDF permanecem fora deste trabalho visual.

## Decisões visuais

O tema escuro é fixo nas duas plataformas. A ampulheta identifica o Rotina. No Windows, os lemas acompanham o menu lateral. No Android, ficam na tela **Mais** para preservar espaço na agenda. Os títulos usam Georgia quando disponível no Windows e a família com serifa no Android. Os controles mantêm as fontes de leitura do sistema.

| Uso | Texto | Fundo | Contraste calculado |
|---|---|---|---|
| Texto principal | `#F4EFE3` | `#0F0F10` | 16,70 para 1 |
| Texto secundário no painel | `#B7B3AB` | `#1B1B1C` | 8,24 para 1 |
| Seleção | `#D5B57C` | `#362E22` | 6,83 para 1 |
| Ação principal | `#0F0F10` | `#D5B57C` | 9,79 para 1 |

Os valores acima comparam a luminância relativa das cores sólidas. A categoria aparece pelo nome junto ao marcador colorido. O botão ativo recebe também uma forma de destaque.

## Caminhos principais

| Ação | Windows | Android |
|---|---|---|
| Abrir uma data | **Calendário** ou setas ao lado da data | Toque na data ou nas setas |
| Distribuir horas e detalhar tarefas | **Planejamento → Organogramas → Checklist** | **Horas → Salvar cotas → Checklist** ou **Lista** |
| Editar um horário | Clique no título ou em **Opções** | Toque em **•••** no bloco |
| Criar uma série | **Compromissos fixos → Novo compromisso** | **Fixos → Novo compromisso** |
| Revisar o que vai para o papel | **Impressão** ou **Ctrl+P** | **Imprimir** ou **Mais → Impressão e PDF** |

O [relatório de validação](Validacao.md) registra os testes, as capturas e as limitações.
