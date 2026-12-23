# Rotina — Checklist por categoria

Implemente uma aba **Checklist** em **Planejamento**. Depois de salvar o organograma, quero detalhar o que farei com as horas de cada categoria, mesmo antes de gerar o cronograma.

Mantenha o Rotina offline, em português, no Windows e no Android. O organograma define as cotas, a checklist descreve as tarefas e o cronograma organiza os horários. Preserve os dados atuais, o backup local e a revisão de impressão. Continue sem autenticar ou publicar no GitHub.

## Requisitos

1. Permita escolher dia, semana ou mês. Respeite a duração real do período e o início de semana configurado.
2. Carregue todas as categorias e cotas salvas para o período escolhido, inclusive as que ainda não têm tarefas. Não exija redigitação nem transforme a cota em horas extras.
3. Em cada categoria, permita adicionar, editar, marcar e excluir itens de checklist.
4. Permita detalhar cada tarefa com texto, anotação, ícone e duração opcional. Ao dividir as horas entre tarefas, mostre o total atribuído ao lado da cota.
5. Os exemplos do pedido não devem virar conteúdo padrão.
6. Inclua tarefas avulsas, inclusive sem horário. Uma tarefa semanal pode ficar sem dia definido e deve aparecer uma vez naquela semana, sem se repetir automaticamente.
7. Salve cada planejamento por período e permita reabrir dias anteriores.
8. Permita editar ou apagar o planejamento de um dia com confirmação antes de excluir. Preserve outros dias, cotas, compromissos fixos e histórico realizado.
9. Ofereça **Imprimir hoje** e **Escolher data**, usando a data local atual ou o planejamento salvo para o dia escolhido. Nunca fixe a data do exemplo.
10. Em **Imprimir semana**, selecione a semana e inclua as horas do organograma semanal por categoria, as tarefas e os itens sem data.
11. Mostre na prévia, no PDF A4 e no papel as tarefas salvas, anotações, durações, ícones e caixas de seleção com o estado de conclusão. Garanta legibilidade em preto e branco.
12. Nos compromissos fixos, permita definir início e fim de vigência e selecionar qualquer combinação de dias, de segunda a domingo.
13. Na geração e nas impressões diária e semanal, inclua cada ocorrência fixa uma única vez, na data e no horário corretos. Respeite os dias escolhidos, a vigência e as exceções. Proteja os fixos contra remoção ou mudança de horário na revisão.

**Verificação**

Confira que salvar e reabrir mantém as tarefas, que regenerar horários preserva a checklist e que apagar um dia deixa os demais intactos. Compare prévia e PDF de um dia e de uma semana com tarefas avulsas e um compromisso dentro e fora da vigência.