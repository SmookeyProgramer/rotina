-- Fim exclusivo e início inclusivo da janela ampliada.
SELECT id, categoria_id, titulo, dias_mascara, inicio_min, duracao_min, vigente_desde, vigente_ate
FROM compromissos_fixos
WHERE vigente_desde < ? AND (vigente_ate IS NULL OR vigente_ate >= ?)
ORDER BY vigente_desde, id;
