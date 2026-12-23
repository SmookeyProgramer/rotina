-- A ausência de uma regra mantém a série semanal das versões anteriores.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
-- @comando
CREATE TABLE repeticoes_fixas (
    compromisso_id INTEGER PRIMARY KEY REFERENCES compromissos_fixos(id) ON DELETE CASCADE,
    unidade TEXT NOT NULL CHECK (unidade IN ('DIA','SEMANA','MES','ANO')),
    intervalo INTEGER NOT NULL CHECK (typeof(intervalo)='integer' AND intervalo BETWEEN 1 AND 9999),
    referencia TEXT NOT NULL CHECK (length(referencia)=10 AND date(referencia,'+0 days') IS referencia)
);
-- FIM DO CORPO
PRAGMA user_version = 3;
COMMIT;
