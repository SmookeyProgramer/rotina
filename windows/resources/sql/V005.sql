-- Rotina | Uma única limpeza das categorias distribuídas até a versão 0.5.0.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
-- Comparar inclusive maiúsculas e preferências. O nome por si só nunca basta.
CREATE TEMP TABLE categorias_originais AS
SELECT id FROM categorias
WHERE arquivada=0
  AND janela_inicio_min IS NULL AND janela_fim_min IS NULL
  AND bloco_minimo_min IS NULL AND bloco_maximo_min IS NULL
  AND (id, nome COLLATE BINARY, cor) IN (VALUES
    (1,'Sono','#45558C'),
    (2,'Estudo','#12685C'),
    (3,'Alimentação','#994C16'),
    (4,'Tempo livre','#6B4B88'),
    (5,'Hobby','#9B3458')
  );

-- Manter as referências dos períodos existentes, inclusive as de tarefas e séries.
UPDATE categorias SET arquivada=1
WHERE id IN (SELECT id FROM categorias_originais)
  AND (EXISTS (SELECT 1 FROM itens_organograma WHERE categoria_id=categorias.id)
    OR EXISTS (SELECT 1 FROM blocos WHERE categoria_id=categorias.id)
    OR EXISTS (SELECT 1 FROM compromissos_fixos WHERE categoria_id=categorias.id)
    OR EXISTS (SELECT 1 FROM tarefas WHERE categoria_id=categorias.id));
DELETE FROM categorias
WHERE id IN (SELECT id FROM categorias_originais) AND arquivada=0;
DROP TABLE temp.categorias_originais;
-- FIM DO CORPO
PRAGMA user_version = 5;
COMMIT;
