-- Tipo e início da referência. O LEFT JOIN preserva um plano vazio.
SELECT o.id, o.tipo, o.inicio, i.categoria_id, i.cota_min
FROM organogramas o LEFT JOIN itens_organograma i ON i.organograma_id = o.id
WHERE o.tipo = ? AND o.inicio = ? ORDER BY i.categoria_id;
