SELECT (SELECT count(*) FROM blocos WHERE categoria_id = ?) AS blocos,
       (SELECT count(*) FROM itens_organograma WHERE categoria_id = ?) AS cotas,
       (SELECT count(*) FROM compromissos_fixos WHERE categoria_id = ?) AS fixos,
       (SELECT count(*) FROM tarefas WHERE categoria_id = ?) AS tarefas;
