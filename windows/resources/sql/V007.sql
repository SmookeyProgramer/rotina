-- Metas antigas continuam agendáveis. A interface deixa as novas como referência.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
ALTER TABLE itens_organograma ADD COLUMN agendar INTEGER NOT NULL DEFAULT 1 CHECK (agendar IN (0,1));
DROP VIEW orcamentos;
CREATE VIEW orcamentos AS
SELECT o.id AS organograma_id,
       CASE o.tipo WHEN 'DIA' THEN 1440 WHEN 'SEMANA' THEN 10080
            ELSE 1440 * CAST(strftime('%d', o.inicio,'+1 month','-1 day') AS INTEGER)
       END AS limite_min,
       COALESCE((SELECT sum(i.cota_min) FROM itens_organograma i
                 WHERE i.organograma_id = o.id AND i.agendar = 1),0) AS distribuido_min
FROM organogramas o;

-- Uma folga vale para a mesma data nas visões de dia, semana e mês.
CREATE TABLE dias_sem_cotas (
    dia TEXT PRIMARY KEY NOT NULL CHECK (length(dia)=10 AND date(dia,'+0 days') IS dia)
);
-- FIM DO CORPO
PRAGMA user_version = 7;
COMMIT;
