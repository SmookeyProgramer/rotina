-- Blocos realizados no período, mas planejados fora da janela consultada.
SELECT b.id,b.categoria_id,b.data_inicio,b.inicio_min,b.duracao_min,b.titulo,b.descricao,
       b.origem,b.compromisso_id,b.editado,b.travado
FROM blocos b WHERE b.id IN (SELECT bloco_id FROM realizado_diario WHERE dia>=? AND dia<?)
AND (b.data_inicio < ? OR b.data_inicio >= ?);
