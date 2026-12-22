SELECT b.id, b.data_inicio, EXISTS(SELECT 1 FROM realizado_diario r WHERE r.bloco_id=b.id) AS concluido
FROM blocos b WHERE b.compromisso_id=? AND b.data_inicio>=? ORDER BY b.data_inicio;
