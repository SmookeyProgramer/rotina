-- Fim exclusivo e início inclusivo da janela ampliada.
SELECT id, categoria_id, titulo, dias_mascara, inicio_min, duracao_min, vigente_desde, vigente_ate,
       COALESCE(unidade, 'SEMANA'), COALESCE(intervalo, 1), COALESCE(referencia, vigente_desde)
FROM compromissos_fixos
LEFT JOIN repeticoes_fixas ON compromisso_id = id
WHERE vigente_desde < ? AND (vigente_ate IS NULL OR vigente_ate >= ?)
ORDER BY vigente_desde, id;
