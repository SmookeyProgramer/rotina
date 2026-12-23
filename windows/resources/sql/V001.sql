-- Rotina | Etapa 1 | Migração 0 -> 1 para banco novo.
-- Uso avulso: executar com interrupção no primeiro erro e rollback em caso de falha.
-- A moldura externa é para o SQLite autônomo. O adaptador que já possui
-- a transação executa somente o corpo, comando a comando (gatilho inteiro).
PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;
BEGIN IMMEDIATE;

-- INICIO DO CORPO
-- @comando
CREATE TABLE configuracoes (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    granularidade_min INTEGER NOT NULL DEFAULT 15 CHECK (granularidade_min IN (5,10,15,30)),
    primeiro_dia_semana INTEGER NOT NULL DEFAULT 1
        CHECK (typeof(primeiro_dia_semana) = 'integer' AND primeiro_dia_semana BETWEEN 1 AND 7)
);

-- @comando
CREATE TABLE categorias (
    id INTEGER PRIMARY KEY,
    nome TEXT NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(nome)) > 0),
    cor TEXT NOT NULL CHECK (cor GLOB '#[0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F][0-9A-F]'),
    arquivada INTEGER NOT NULL DEFAULT 0 CHECK (arquivada IN (0,1)),
    janela_inicio_min INTEGER,
    janela_fim_min INTEGER,
    bloco_minimo_min INTEGER
        CHECK (bloco_minimo_min IS NULL OR
              (typeof(bloco_minimo_min) = 'integer' AND bloco_minimo_min BETWEEN 1 AND 1440)),
    bloco_maximo_min INTEGER
        CHECK (bloco_maximo_min IS NULL OR
              (typeof(bloco_maximo_min) = 'integer' AND bloco_maximo_min BETWEEN 1 AND 1440)),
    CHECK (bloco_minimo_min IS NULL OR bloco_maximo_min IS NULL OR bloco_minimo_min <= bloco_maximo_min),
    CHECK ((janela_inicio_min IS NULL AND janela_fim_min IS NULL) OR
           (typeof(janela_inicio_min) = 'integer' AND janela_inicio_min BETWEEN 0 AND 1439
            AND typeof(janela_fim_min) = 'integer' AND janela_fim_min BETWEEN 0 AND 1439
            AND janela_inicio_min <> janela_fim_min))
);

-- @comando
CREATE TABLE organogramas (
    id INTEGER PRIMARY KEY,
    tipo TEXT NOT NULL CHECK (tipo IN ('DIA','SEMANA','MES')),
    inicio TEXT NOT NULL CHECK (inicio GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    CHECK (tipo <> 'MES' OR substr(inicio,9,2) = '01'),
    UNIQUE (tipo, inicio)
);

-- @comando
CREATE TRIGGER validar_periodo AFTER INSERT ON organogramas
BEGIN
    SELECT RAISE(ABORT,'DATA_INVALIDA') WHERE date(NEW.inicio,'+0 days') IS NOT NEW.inicio;
    SELECT RAISE(ABORT,'INICIO_SEMANAL_INVALIDO')
    WHERE NEW.tipo = 'SEMANA' AND
          CAST(strftime('%w',NEW.inicio) AS INTEGER) IS NOT
          (SELECT primeiro_dia_semana % 7 FROM configuracoes WHERE id = 1);
END;

-- Copiar para outro período exige inserir outro cabeçalho e revalidar as cotas.
-- @comando
CREATE TRIGGER manter_periodo BEFORE UPDATE OF tipo, inicio ON organogramas
WHEN NEW.tipo <> OLD.tipo OR NEW.inicio <> OLD.inicio
BEGIN
    SELECT RAISE(ABORT,'PERIODO_IMUTAVEL');
END;

-- @comando
CREATE TABLE itens_organograma (
    organograma_id INTEGER NOT NULL REFERENCES organogramas(id) ON DELETE CASCADE,
    categoria_id INTEGER NOT NULL REFERENCES categorias(id) ON DELETE RESTRICT,
    cota_min INTEGER NOT NULL CHECK (typeof(cota_min) = 'integer' AND cota_min BETWEEN 0 AND 44640),
    PRIMARY KEY (organograma_id, categoria_id)
);
-- @comando
CREATE INDEX itens_por_categoria ON itens_organograma(categoria_id);

-- @comando
CREATE VIEW orcamentos AS
SELECT o.id AS organograma_id,
       CASE o.tipo WHEN 'DIA' THEN 1440 WHEN 'SEMANA' THEN 10080
            ELSE 1440 * CAST(strftime('%d', o.inicio,'+1 month','-1 day') AS INTEGER)
       END AS limite_min,
       COALESCE((SELECT sum(i.cota_min) FROM itens_organograma i WHERE i.organograma_id = o.id),0)
           AS distribuido_min
FROM organogramas o;

-- @comando
CREATE TRIGGER limitar_cota_inserida AFTER INSERT ON itens_organograma
BEGIN
    SELECT RAISE(ABORT,'COTA_EXCEDIDA') FROM orcamentos
    WHERE organograma_id = NEW.organograma_id AND (limite_min IS NULL OR distribuido_min > limite_min);
END;

-- @comando
CREATE TRIGGER limitar_cota_alterada AFTER UPDATE ON itens_organograma
BEGIN
    SELECT RAISE(ABORT,'COTA_EXCEDIDA') FROM orcamentos
    WHERE organograma_id = NEW.organograma_id AND (limite_min IS NULL OR distribuido_min > limite_min);
END;

-- Bit 0 = segunda, bit 6 = domingo. A data de início da ocorrência define a vigência.
-- @comando
CREATE TABLE compromissos_fixos (
    id INTEGER PRIMARY KEY,
    categoria_id INTEGER NOT NULL REFERENCES categorias(id) ON DELETE RESTRICT,
    titulo TEXT NOT NULL CHECK (length(trim(titulo)) > 0),
    dias_mascara INTEGER NOT NULL CHECK (typeof(dias_mascara) = 'integer' AND dias_mascara BETWEEN 1 AND 127),
    inicio_min INTEGER NOT NULL CHECK (typeof(inicio_min) = 'integer' AND inicio_min BETWEEN 0 AND 1439),
    duracao_min INTEGER NOT NULL CHECK (typeof(duracao_min) = 'integer' AND duracao_min BETWEEN 1 AND 1440),
    vigente_desde TEXT NOT NULL CHECK (vigente_desde GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    vigente_ate TEXT CHECK (vigente_ate IS NULL OR
        (vigente_ate GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]' AND vigente_ate >= vigente_desde)),
    UNIQUE (id, categoria_id)
);
-- @comando
CREATE INDEX fixos_por_categoria ON compromissos_fixos(categoria_id);
-- @comando
CREATE INDEX fixos_por_vigencia ON compromissos_fixos(vigente_desde, vigente_ate);

-- @comando
CREATE TABLE excecoes_fixas (
    compromisso_id INTEGER NOT NULL REFERENCES compromissos_fixos(id) ON DELETE CASCADE,
    data_ocorrencia TEXT NOT NULL CHECK (data_ocorrencia GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    acao TEXT NOT NULL CHECK (acao IN ('CANCELAR','ALTERAR')),
    inicio_min INTEGER,
    duracao_min INTEGER,
    PRIMARY KEY (compromisso_id, data_ocorrencia),
    CHECK ((acao = 'CANCELAR' AND inicio_min IS NULL AND duracao_min IS NULL) OR
           (acao = 'ALTERAR' AND typeof(inicio_min) = 'integer' AND inicio_min BETWEEN 0 AND 1439
            AND typeof(duracao_min) = 'integer' AND duracao_min BETWEEN 1 AND 1440))
);
-- @comando
CREATE INDEX excecoes_por_data ON excecoes_fixas(data_ocorrencia);

-- Um bloco é uma única entidade mesmo se cruzar a meia-noite.
-- Fim exclusivo = data_inicio à 00:00 + inicio_min + duracao_min.
-- @comando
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
    UNIQUE (compromisso_id, data_inicio)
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

-- Reserva da faixa removida apenas contra geração automática. Cortar à meia-noite.
-- @comando
CREATE TABLE faixas_livres (
    dia TEXT NOT NULL CHECK (dia GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    inicio_min INTEGER NOT NULL CHECK (typeof(inicio_min) = 'integer' AND inicio_min BETWEEN 0 AND 1439),
    fim_min INTEGER NOT NULL CHECK (typeof(fim_min) = 'integer' AND fim_min BETWEEN 1 AND 1440),
    CHECK (inicio_min < fim_min),
    PRIMARY KEY (dia, inicio_min)
);

-- @comando
CREATE TABLE anotacoes (
    dia TEXT PRIMARY KEY NOT NULL CHECK (dia GLOB '[0-9][0-9][0-9][0-9]-[01][0-9]-[0-3][0-9]'),
    texto TEXT NOT NULL CHECK (length(trim(texto)) > 0)
);

-- Dados editáveis da primeira abertura. Os códigos de erro são traduzidos pela UI.
-- @comando
INSERT INTO configuracoes(id) VALUES (1);
-- @comando
INSERT INTO categorias(id, nome, cor) VALUES
    (1,'Sono','#45558C'),
    (2,'Estudo','#12685C'),
    (3,'Alimentação','#994C16'),
    (4,'Tempo livre','#6B4B88'),
    (5,'Hobby','#9B3458');
-- FIM DO CORPO

PRAGMA user_version = 1;
COMMIT;
