SELECT data_inicio, inicio_min, duracao_min, titulo FROM blocos
WHERE data_inicio>=? AND data_inicio<? AND compromisso_id IS NULL ORDER BY data_inicio,inicio_min;
