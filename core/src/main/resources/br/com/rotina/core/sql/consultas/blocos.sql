-- Para geração, incluir dois dias anteriores e o dia imediatamente seguinte.
SELECT id, categoria_id, data_inicio, inicio_min, duracao_min, titulo, descricao,
       origem, compromisso_id, editado, travado
FROM blocos WHERE data_inicio >= ? AND data_inicio < ?
ORDER BY data_inicio, inicio_min, id;
