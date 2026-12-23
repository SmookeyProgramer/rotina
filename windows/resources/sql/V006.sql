-- Os horários anteriores ficam como preferência para voltar ao modo com hora marcada.
-- A presença da meta diária desativa esses horários, exceto nas datas com substituição.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
CREATE TABLE fixos_sem_horario (
    compromisso_id INTEGER PRIMARY KEY REFERENCES compromissos_fixos(id) ON DELETE CASCADE,
    vezes INTEGER NOT NULL CHECK (typeof(vezes)='integer' AND vezes BETWEEN 1 AND 999)
);
CREATE TABLE progresso_fixos (
    compromisso_id INTEGER NOT NULL REFERENCES fixos_sem_horario(compromisso_id) ON DELETE CASCADE,
    dia TEXT NOT NULL CHECK (length(dia)=10 AND date(dia,'+0 days') IS dia),
    feitas INTEGER NOT NULL CHECK (typeof(feitas)='integer' AND feitas BETWEEN 1 AND 999),
    PRIMARY KEY(compromisso_id,dia)
);
-- FIM DO CORPO
PRAGMA user_version = 6;
COMMIT;
