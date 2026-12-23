-- Rotina | Ocorrências por data e horário, com progresso diário de tarefas.
PRAGMA foreign_keys = ON;
BEGIN IMMEDIATE;
-- INICIO DO CORPO
CREATE TABLE horarios_fixos (
    compromisso_id INTEGER NOT NULL REFERENCES compromissos_fixos(id) ON DELETE CASCADE,
    inicio_min INTEGER NOT NULL CHECK (typeof(inicio_min)='integer' AND inicio_min BETWEEN 0 AND 1439),
    PRIMARY KEY (compromisso_id, inicio_min)
);
CREATE TABLE repeticoes_tarefas (
    tarefa_id INTEGER PRIMARY KEY REFERENCES tarefas(id) ON DELETE CASCADE,
    desde TEXT NOT NULL CHECK (length(desde)=10 AND date(desde,'+0 days') IS desde),
    ate TEXT CHECK (ate IS NULL OR (length(ate)=10 AND date(ate,'+0 days') IS ate AND ate>=desde)),
    referencia TEXT NOT NULL CHECK (length(referencia)=10 AND date(referencia,'+0 days') IS referencia AND referencia<=desde),
    unidade TEXT NOT NULL CHECK (unidade IN ('DIA','SEMANA','MES','ANO')),
    intervalo INTEGER NOT NULL CHECK (typeof(intervalo)='integer' AND intervalo BETWEEN 1 AND 9999),
    dias INTEGER NOT NULL CHECK (typeof(dias)='integer' AND dias BETWEEN 1 AND 127),
    vezes INTEGER NOT NULL CHECK (typeof(vezes)='integer' AND vezes BETWEEN 1 AND 999)
);
CREATE TABLE progresso_tarefas (
    tarefa_id INTEGER NOT NULL REFERENCES repeticoes_tarefas(tarefa_id) ON DELETE CASCADE,
    dia TEXT NOT NULL CHECK (length(dia)=10 AND date(dia,'+0 days') IS dia),
    feitas INTEGER NOT NULL CHECK (typeof(feitas)='integer' AND feitas BETWEEN -1 AND 999),
    PRIMARY KEY(tarefa_id,dia)
);

-- Recriar a restrição de unicidade sem perder os IDs e as parcelas realizadas.
-- A migração inteira usa a mesma transação, com as chaves estrangeiras ativas.
CREATE TEMP TABLE copia_blocos AS SELECT * FROM blocos;
CREATE TEMP TABLE copia_realizado AS SELECT * FROM realizado_diario;
DROP VIEW estado_blocos;
DROP TRIGGER validar_bloco_inserido;
DROP TRIGGER validar_bloco_alterado;
DROP VIEW conflitos_blocos;
DROP TABLE realizado_diario;
DROP TABLE blocos;

CREATE TABLE blocos (
    id INTEGER PRIMARY KEY,
    categoria_id INTEGER NOT NULL REFERENCES categorias(id) ON DELETE RESTRICT,
    data_inicio TEXT NOT NULL CHECK (data_inicio GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    inicio_min INTEGER NOT NULL CHECK (typeof(inicio_min) = 'integer' AND inicio_min BETWEEN 0 AND 1439),
    duracao_min INTEGER NOT NULL CHECK (typeof(duracao_min) = 'integer' AND duracao_min BETWEEN 1 AND 1440),
    titulo TEXT NOT NULL DEFAULT '',
    descricao TEXT NOT NULL DEFAULT '',
    origem TEXT NOT NULL CHECK (origem IN ('FIXO','GERADO','MANUAL')),
    compromisso_id INTEGER,
    editado INTEGER NOT NULL DEFAULT 0 CHECK (editado IN (0,1)),
    travado INTEGER NOT NULL DEFAULT 0 CHECK (travado IN (0,1)),
    CHECK ((origem = 'FIXO' AND compromisso_id IS NOT NULL) OR
           (origem <> 'FIXO' AND compromisso_id IS NULL)),
    FOREIGN KEY (compromisso_id, categoria_id)
        REFERENCES compromissos_fixos(id, categoria_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    UNIQUE (compromisso_id, data_inicio, inicio_min)
);
-- @comando
CREATE INDEX blocos_por_inicio ON blocos(data_inicio, inicio_min);
-- @comando
CREATE INDEX blocos_por_categoria ON blocos(categoria_id, data_inicio);

-- Os inícios de dois blocos em conflito distam no máximo um dia civil.
-- @comando
CREATE VIEW conflitos_blocos AS
SELECT a.id AS bloco_id, b.id AS outro_id
FROM blocos a JOIN blocos b
  ON b.data_inicio BETWEEN date(a.data_inicio,'-1 day') AND date(a.data_inicio,'+1 day')
 AND b.id <> a.id
WHERE CASE
    WHEN b.data_inicio < a.data_inicio THEN b.inicio_min + b.duracao_min > 1440 + a.inicio_min
    WHEN b.data_inicio > a.data_inicio THEN a.inicio_min + a.duracao_min > 1440 + b.inicio_min
    ELSE a.inicio_min < b.inicio_min + b.duracao_min AND b.inicio_min < a.inicio_min + a.duracao_min
END;

-- @comando
CREATE TRIGGER validar_bloco_inserido AFTER INSERT ON blocos
BEGIN
    SELECT RAISE(ABORT,'DATA_INVALIDA') WHERE date(NEW.data_inicio,'+0 days') IS NOT NEW.data_inicio;
    SELECT RAISE(ABORT,'SOBREPOSICAO') WHERE EXISTS
        (SELECT 1 FROM conflitos_blocos WHERE bloco_id = NEW.id);
END;

-- @comando
CREATE TRIGGER validar_bloco_alterado AFTER UPDATE OF data_inicio, inicio_min, duracao_min ON blocos
BEGIN
    SELECT RAISE(ABORT,'DATA_INVALIDA') WHERE date(NEW.data_inicio,'+0 days') IS NOT NEW.data_inicio;
    SELECT RAISE(ABORT,'SOBREPOSICAO') WHERE EXISTS
        (SELECT 1 FROM conflitos_blocos WHERE bloco_id = NEW.id);
END;

-- Cada parcela pertence ao dia local indicado. Um registro de zero também conclui.
-- Limites reais opcionais em ISO-8601 com offset. O fuso IANA orienta o corte por dia.
-- @comando
CREATE TABLE realizado_diario (
    bloco_id INTEGER NOT NULL REFERENCES blocos(id) ON DELETE RESTRICT,
    dia TEXT NOT NULL CHECK (dia GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    minutos INTEGER NOT NULL CHECK (typeof(minutos) = 'integer' AND minutos >= 0),
    inicio_real TEXT,
    fim_real TEXT,
    fuso TEXT,
    PRIMARY KEY (bloco_id, dia),
    CHECK ((inicio_real IS NULL AND fim_real IS NULL AND fuso IS NULL) OR
           (inicio_real IS NOT NULL AND fim_real IS NOT NULL AND fuso IS NOT NULL
            AND inicio_real GLOB '????-??-??T??:??*' AND fim_real GLOB '????-??-??T??:??*'
            AND length(trim(fuso)) > 0))
);
-- @comando
CREATE INDEX realizado_por_dia ON realizado_diario(dia, bloco_id);

-- @comando
CREATE VIEW estado_blocos AS
SELECT b.id AS bloco_id,
       EXISTS (SELECT 1 FROM realizado_diario r WHERE r.bloco_id = b.id) AS concluido,
       (SELECT sum(r.minutos) FROM realizado_diario r WHERE r.bloco_id = b.id) AS realizado_min
FROM blocos b;


INSERT INTO blocos SELECT * FROM copia_blocos;
INSERT INTO realizado_diario SELECT * FROM copia_realizado;
DROP TABLE temp.copia_blocos;
DROP TABLE temp.copia_realizado;
-- FIM DO CORPO
PRAGMA user_version = 4;
COMMIT;
