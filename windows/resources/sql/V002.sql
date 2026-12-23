-- Rotina | Checklist por período, independente do cronograma e das cotas.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
-- @comando
CREATE TABLE tarefas (
    id INTEGER PRIMARY KEY CHECK (id > 0),
    tipo TEXT NOT NULL CHECK (tipo IN ('DIA','SEMANA','MES')),
    inicio TEXT NOT NULL CHECK (length(inicio)=10 AND date(inicio,'+0 days') IS inicio),
    categoria_id INTEGER REFERENCES categorias(id) ON DELETE RESTRICT,
    dia TEXT CHECK (dia IS NULL OR (length(dia)=10 AND date(dia,'+0 days') IS dia AND dia >= inicio)),
    titulo TEXT NOT NULL CHECK (length(trim(titulo)) > 0),
    nota TEXT NOT NULL DEFAULT '',
    icone TEXT NOT NULL CHECK (icone IN ('NENHUM','DESTAQUE','PRIORIDADE','ACAO','CONTATO','EXTRA')),
    minutos INTEGER CHECK (minutos IS NULL OR (typeof(minutos)='integer' AND minutos BETWEEN 1 AND 44640)),
    concluida INTEGER NOT NULL DEFAULT 0 CHECK (concluida IN (0,1)),
    CHECK (tipo <> 'DIA' OR dia IS inicio),
    CHECK (tipo <> 'MES' OR substr(inicio,9,2)='01'),
    CHECK (dia IS NULL OR tipo='DIA' OR
        (tipo='SEMANA' AND dia < date(inicio,'+7 days')) OR
        (tipo='MES' AND substr(dia,1,7)=substr(inicio,1,7)))
);
-- @comando
CREATE INDEX tarefas_periodo ON tarefas(tipo,inicio);
-- @comando
CREATE INDEX tarefas_data ON tarefas(dia);
-- @comando
CREATE INDEX tarefas_categoria ON tarefas(categoria_id);
-- FIM DO CORPO
PRAGMA user_version = 2;
COMMIT;
