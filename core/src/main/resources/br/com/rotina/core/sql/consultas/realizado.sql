-- Incluir parcelas por data real e todas as parcelas dos blocos da janela planejada.
SELECT r.bloco_id, b.categoria_id, r.dia, r.minutos, r.inicio_real, r.fim_real, r.fuso
FROM realizado_diario r JOIN blocos b ON b.id = r.bloco_id
WHERE r.dia >= ? AND r.dia < ?
UNION
SELECT r.bloco_id, b.categoria_id, r.dia, r.minutos, r.inicio_real, r.fim_real, r.fuso
FROM blocos b JOIN realizado_diario r ON r.bloco_id = b.id
WHERE b.data_inicio >= ? AND b.data_inicio < ?
ORDER BY 1, 3;
