-- =============================================================================
-- MAP (Minho Access Point) - Modulo de Validacao, Qualidade e Tempo Real
-- Esquema PostgreSQL 16 (N5) + Seed Inicial (T05)
-- Alinhado com M2 (4SRS + Diagrama de Classes), M01-M05 e Contratos v1.0
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Dominio e Configuracao ({O.5.0.1.d} Repositorio de Fontes e Regras)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS autoridades_transporte (
    autoridade_id          VARCHAR(64)  PRIMARY KEY,
    nome                   VARCHAR(160) NOT NULL,
    territorio_concessao   VARCHAR(160) NOT NULL,
    ativa                  BOOLEAN      NOT NULL DEFAULT TRUE,
    criado_em              TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS fontes_dados (
    id_fonte               VARCHAR(64)  PRIMARY KEY,
    autoridade_id          VARCHAR(64)  NOT NULL REFERENCES autoridades_transporte(autoridade_id),
    nome_fonte             VARCHAR(160) NOT NULL,
    tipo_fluxo             VARCHAR(16)  NOT NULL CHECK (tipo_fluxo IN ('ESTATICO', 'TEMPO_REAL')),
    is_sintetica           BOOLEAN      NOT NULL DEFAULT FALSE,
    formato_origem         VARCHAR(32)  NOT NULL CHECK (formato_origem IN ('CSV', 'JSON', 'GTFS', 'SIMULADOR')),
    conversor_codigo       VARCHAR(32)  NOT NULL,
    endpoint_origem        VARCHAR(255),
    ativa                  BOOLEAN      NOT NULL DEFAULT TRUE,
    atualizado_em          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS regras_validacao (
    codigo_regra           VARCHAR(32)  PRIMARY KEY,
    tipo_regra             VARCHAR(24)  NOT NULL CHECK (tipo_regra IN ('SINTATICA', 'SEMANTICA')),
    tipo_fluxo_alvo        VARCHAR(16)  NOT NULL DEFAULT 'AMBOS' CHECK (tipo_fluxo_alvo IN ('ESTATICO', 'TEMPO_REAL', 'AMBOS')),
    campo_alvo             VARCHAR(64)  NOT NULL,
    expressao_condicao     VARCHAR(255) NOT NULL,
    parametros_json        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    mensagem_nao_tecnica   TEXT         NOT NULL,
    ativa                  BOOLEAN      NOT NULL DEFAULT TRUE,
    atualizado_em          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 2. P1 - Registo de Rececao Bruta ({O.1.0.3.d})
--    Dono unico de escrita: {O.1.0.1.c} Controlador de Rececao (n1-ingestao)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS lotes_rececao (
    id_lote                VARCHAR(128) PRIMARY KEY,
    id_fonte               VARCHAR(64)  NOT NULL,
    autoridade_id          VARCHAR(64)  NOT NULL,
    formato_recebido       VARCHAR(32)  NOT NULL,
    total_registos_brutos  INTEGER      NOT NULL DEFAULT 0,
    estado_lote            VARCHAR(32)  NOT NULL CHECK (estado_lote IN ('ACEITE', 'RECUSADO', 'DUPLICADO')),
    motivo_recusa          TEXT,
    data_hora_rececao      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_lotes_autoridade_data
    ON lotes_rececao (autoridade_id, data_hora_rececao DESC);

-- -----------------------------------------------------------------------------
-- 3. P2 - Repositorio de Dados Normalizados/Validos ({O.2.0.4.d})
--    Dono unico de escrita: {O.2.0.3.c} Motor de Validacao Semantica (n2-validacao)
--    Nota M01: estado de exportacao NAP foi movido para conjuntos_exportacao ({O.3.0.4.d})
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS registos_validos (
    id_registo             VARCHAR(128) PRIMARY KEY,
    id_lote                VARCHAR(128) NOT NULL,
    id_fonte               VARCHAR(64)  NOT NULL,
    autoridade_id          VARCHAR(64)  NOT NULL,
    tipo_fluxo             VARCHAR(16)  NOT NULL CHECK (tipo_fluxo IN ('ESTATICO', 'TEMPO_REAL')),
    linha_id               VARCHAR(64)  NOT NULL,
    viagem_id              VARCHAR(64),
    paragem_id             VARCHAR(64),
    hora_partida           VARCHAR(16),
    hora_chegada           VARCHAR(16),
    id_veiculo             VARCHAR(64),
    velocidade_kmh         DOUBLE PRECISION,
    atraso_segundos        INTEGER,
    latitude               DOUBLE PRECISION NOT NULL,
    longitude              DOUBLE PRECISION NOT NULL,
    timestamp_evento       TIMESTAMPTZ  NOT NULL,
    timestamp_normalizacao TIMESTAMPTZ  NOT NULL,
    timestamp_validacao      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    estado_validacao         VARCHAR(24)  NOT NULL DEFAULT 'VALIDO',
    payload_canonico         JSONB        NOT NULL,
    payload_original         TEXT,
    formato_origem           VARCHAR(32),
    conversor_usado          VARCHAR(64),
    duracao_normalizacao_ms  DOUBLE PRECISION,
    duracao_pipeline_ms      DOUBLE PRECISION
);

CREATE INDEX IF NOT EXISTS idx_validos_autoridade_data
    ON registos_validos (autoridade_id, timestamp_validacao DESC);

CREATE INDEX IF NOT EXISTS idx_validos_estado_data
    ON registos_validos (estado_validacao, timestamp_validacao DESC);

CREATE INDEX IF NOT EXISTS idx_validos_lote
    ON registos_validos (id_lote);

CREATE INDEX IF NOT EXISTS idx_validos_fluxo_evento
    ON registos_validos (tipo_fluxo, timestamp_evento DESC);

-- -----------------------------------------------------------------------------
-- 4. P2 - Repositorio de Rejeicoes ({O.2.1.2.d})
--    Dono unico de escrita: {O.2.1.1.c} Gestor de Rejeicoes (n2-validacao)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS registos_rejeitados (
    id_rejeicao            VARCHAR(128) PRIMARY KEY,
    id_registo             VARCHAR(128),
    id_lote                VARCHAR(128) NOT NULL,
    id_fonte               VARCHAR(64)  NOT NULL,
    autoridade_id          VARCHAR(64)  NOT NULL,
    fase_falha             VARCHAR(32)  NOT NULL CHECK (fase_falha IN ('INGESTAO', 'NORMALIZACAO', 'VALIDACAO_SINTATICA', 'VALIDACAO_SEMANTICA')),
    codigo_regra           VARCHAR(32)  NOT NULL,
    campo_afetado          VARCHAR(64),
    motivo_tecnico         TEXT         NOT NULL,
    motivo_nao_tecnico     TEXT         NOT NULL,
    origem_desconhecida    BOOLEAN      NOT NULL DEFAULT FALSE,
    payload_original       TEXT,
    formato_origem         VARCHAR(32),
    conversor_usado        VARCHAR(64),
    data_hora_rejeicao     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_rejeitados_autoridade_data
    ON registos_rejeitados (autoridade_id, data_hora_rejeicao DESC);

CREATE INDEX IF NOT EXISTS idx_rejeitados_regra
    ON registos_rejeitados (codigo_regra);

CREATE INDEX IF NOT EXISTS idx_rejeitados_autoridade_regra_campo
    ON registos_rejeitados (autoridade_id, codigo_regra, campo_afetado);

CREATE INDEX IF NOT EXISTS idx_rejeitados_lote
    ON registos_rejeitados (id_lote);

-- -----------------------------------------------------------------------------
-- 5. P3 - Fila Persistente e Historico de Exportacao NAP ({O.3.0.4.d})
--    Dono unico de escrita: {O.3.0.1.c} Exportador NAP (n3-distribuicao)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS conjuntos_exportacao (
    conjunto_id            VARCHAR(128) PRIMARY KEY,
    autoridade_id          VARCHAR(64),
    formato                VARCHAR(16)  NOT NULL CHECK (formato IN ('NETEX', 'SIRI')),
    tipo_fluxo             VARCHAR(16)  NOT NULL CHECK (tipo_fluxo IN ('ESTATICO', 'TEMPO_REAL')),
    versao_schema          VARCHAR(32)  NOT NULL DEFAULT '1.0-min',
    total_registos         INTEGER      NOT NULL CHECK (total_registos > 0),
    ids_registos           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    payload_formatado      TEXT         NOT NULL,
    tentativas             INTEGER      NOT NULL DEFAULT 0,
    estado_envio           VARCHAR(24)  NOT NULL CHECK (estado_envio IN ('PENDENTE', 'ENVIADO', 'CONFIRMADO', 'FALHA_RETRY')),
    ultimo_erro            TEXT,
    data_hora_criacao      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    data_hora_confirmacao  TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_exportacao_estado
    ON conjuntos_exportacao (estado_envio, data_hora_criacao DESC);

-- -----------------------------------------------------------------------------
-- 6. P3 - Autorizacao de Sistemas Consumidores Externos (INT-04 / REQ-SE02)
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS consumidores_externos (
    consumidor_id          VARCHAR(64)  PRIMARY KEY,
    nome                   VARCHAR(160) NOT NULL,
    api_key                VARCHAR(128) NOT NULL UNIQUE,
    ativo                  BOOLEAN      NOT NULL DEFAULT TRUE,
    criado_em              TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- -----------------------------------------------------------------------------
-- 7. P4 - Repositorio de Perfis e Permissoes ({O.4.0.1.d})
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS utilizadores (
    id_utilizador          VARCHAR(32)  PRIMARY KEY,
    nome                   VARCHAR(160) NOT NULL,
    email                  VARCHAR(160) NOT NULL UNIQUE,
    password_hash          VARCHAR(255) NOT NULL,
    perfil                 VARCHAR(32)  NOT NULL CHECK (perfil IN ('TECNICO_AT', 'TECNICO_PENTAGONO', 'ADMIN')),
    autoridade_id          VARCHAR(64)  NOT NULL,
    ativo                  BOOLEAN      NOT NULL DEFAULT TRUE
);

-- -----------------------------------------------------------------------------
-- 8. P5 - Configuracao do Simulador ({O.5.1.2.d}) e Auditoria ({O.5.0.3.d})
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS config_simulador (
    id_parametrizacao      VARCHAR(64)  PRIMARY KEY,
    num_veiculos           INTEGER      NOT NULL DEFAULT 20 CHECK (num_veiculos BETWEEN 1 AND 500),
    num_rotas              INTEGER      NOT NULL DEFAULT 5  CHECK (num_rotas BETWEEN 1 AND 50),
    frequencia_eventos_seg INTEGER      NOT NULL DEFAULT 10 CHECK (frequencia_eventos_seg BETWEEN 1 AND 200),
    cenario_ativo          VARCHAR(32)  NOT NULL DEFAULT 'normal' CHECK (cenario_ativo IN ('normal', 'atraso', 'dados-em-falta')),
    em_execucao            BOOLEAN      NOT NULL DEFAULT FALSE,
    atualizado_em          TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS auditoria_config (
    id_auditoria           BIGSERIAL    PRIMARY KEY,
    entidade_tipo          VARCHAR(32)  NOT NULL CHECK (entidade_tipo IN ('FONTE', 'REGRA', 'SIMULADOR')),
    entidade_id            VARCHAR(64)  NOT NULL,
    operacao               VARCHAR(32)  NOT NULL,
    administrador          VARCHAR(160) NOT NULL,
    valor_anterior         JSONB,
    valor_novo             JSONB        NOT NULL,
    data_hora              TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS audit_log (
    id                     BIGSERIAL    PRIMARY KEY,
    timestamp_utc          TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    utilizador             VARCHAR(160) NOT NULL,
    acao                   VARCHAR(48)  NOT NULL,
    entidade               VARCHAR(128) NOT NULL,
    detalhe                TEXT         NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_audit_log_timestamp
    ON audit_log (timestamp_utc DESC);

CREATE INDEX IF NOT EXISTS idx_audit_log_entidade_ts
    ON audit_log (entidade, timestamp_utc DESC);

-- =============================================================================
-- SEED INICIAL (Codigos oficiais: AT-BRAGA, AT-B, SIMULADOR)
-- =============================================================================

INSERT INTO autoridades_transporte (autoridade_id, nome, territorio_concessao, ativa) VALUES
    ('AT-BRAGA',      'Autoridade de Transporte de Braga (TUB)',       'Municipio de Braga',                  TRUE),
    ('AT-B',          'Autoridade de Transporte B',                    'CIM Cavado / Ave',                    TRUE),
    ('AT-BARCELOS',   'Municipio de Barcelos (TUBA)',                  'Municipio de Barcelos',               TRUE),
    ('AT-GUIMARAES',  'Municipio de Guimaraes (Guimabus)',             'Municipio de Guimaraes',              TRUE),
    ('AT-FAMALICAO',  'Municipio de Vila Nova de Famalicao (MobiAve)', 'Municipio de Vila Nova de Famalicao', TRUE),
    ('AT-CIM-AVE',    'CIM do Ave (Ave Mobilidade)',                   'CIM do Ave',                          TRUE),
    ('AT-CIM-CAVADO', 'CIM do Cavado (Mov Cavado)',                    'CIM do Cavado',                       TRUE),
    ('SIMULADOR',     'Simulador de Mobilidade MAP',                   'Pentagono Urbano',                    TRUE)
ON CONFLICT (autoridade_id) DO NOTHING;

INSERT INTO fontes_dados (id_fonte, autoridade_id, nome_fonte, tipo_fluxo, is_sintetica, formato_origem, conversor_codigo, endpoint_origem, ativa) VALUES
    ('AT-BRAGA',      'AT-BRAGA',      'Feed Estatico CSV - Braga (TUB)',                 'ESTATICO',   FALSE, 'CSV',       'CSV',       'INT-01', TRUE),
    ('AT-B',          'AT-B',          'Feed Estatico JSON - Autoridade B',               'ESTATICO',   FALSE, 'JSON',      'JSON',      'INT-01', TRUE),
    ('AT-BARCELOS',   'AT-BARCELOS',   'Feed Estatico CSV - Barcelos (TUBA)',             'ESTATICO',   FALSE, 'CSV',       'CSV',       'INT-01', TRUE),
    ('AT-GUIMARAES',  'AT-GUIMARAES',  'Feed Estatico JSON - Guimaraes (Guimabus)',       'ESTATICO',   FALSE, 'JSON',      'JSON',      'INT-01', TRUE),
    ('AT-FAMALICAO',  'AT-FAMALICAO',  'Feed Estatico CSV - Famalicao (MobiAve)',         'ESTATICO',   FALSE, 'CSV',       'CSV',       'INT-01', TRUE),
    ('AT-CIM-AVE',    'AT-CIM-AVE',    'Feed Estatico JSON - CIM do Ave (Ave Mobilidade)','ESTATICO',   FALSE, 'JSON',      'JSON',      'INT-01', TRUE),
    ('AT-CIM-CAVADO', 'AT-CIM-CAVADO', 'Feed Estatico JSON - CIM do Cavado (Mov Cavado)', 'ESTATICO',   FALSE, 'JSON',      'JSON',      'INT-01', TRUE),
    ('SIMULADOR',     'SIMULADOR',     'Simulador Sintetico Tempo Real MAP',              'TEMPO_REAL', TRUE,  'SIMULADOR', 'SIMULADOR', 'INT-02', TRUE)
ON CONFLICT (id_fonte) DO NOTHING;

INSERT INTO regras_validacao (codigo_regra, tipo_regra, tipo_fluxo_alvo, campo_alvo, expressao_condicao, parametros_json, mensagem_nao_tecnica, ativa) VALUES
    ('VAL-SIN-001', 'SINTATICA', 'AMBOS',      'linhaId',         'NOT_BLANK',            '{}'::jsonb, 'Falta identificar a linha ou rota de transporte neste registo.', TRUE),
    ('VAL-SIN-002', 'SINTATICA', 'ESTATICO',   'viagemId',        'NOT_BLANK_AND_STOP',   '{}'::jsonb, 'Faltam dados obrigatórios da viagem ou da paragem.', TRUE),
    ('VAL-SIN-003', 'SINTATICA', 'ESTATICO',   'horaPartida',     'REGEX_HH_MM_SS',       '{"regex":"^([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]$"}'::jsonb, 'O formato da hora é inválido; utilize HH:MM:SS (ex.: 08:30:00).', TRUE),
    ('VAL-SIN-004', 'SINTATICA', 'AMBOS',      'latitude',        'COORDS_NOT_NULL',      '{}'::jsonb, 'Faltam coordenadas geográficas válidas neste registo.', TRUE),
    ('VAL-SIN-005', 'SINTATICA', 'TEMPO_REAL', 'idVeiculo',       'VEHICLE_AND_SPEED',    '{}'::jsonb, 'Faltam dados obrigatórios do veículo ou da velocidade no evento em tempo real.', TRUE),
    ('VAL-SEM-001', 'SEMANTICA', 'ESTATICO',   'horaChegada',     'CHEGADA_GT_PARTIDA',   '{}'::jsonb, 'A hora de chegada indicada é anterior ou igual à hora de partida.', TRUE),
    ('VAL-SEM-002', 'SEMANTICA', 'AMBOS',      'latitude',        'GEO_BOUNDING_BOX',     '{"minLat":36.9,"maxLat":42.2,"minLon":-9.6,"maxLon":-6.1}'::jsonb, 'As coordenadas geográficas estão fora da área geográfica válida de Portugal/Minho.', TRUE),
    ('VAL-SEM-003', 'SEMANTICA', 'TEMPO_REAL', 'velocidadeKmh',   'SPEED_RANGE',          '{"min":0,"max":140}'::jsonb, 'A velocidade registada excede o limite operacional plausível para transporte público.', TRUE),
    ('VAL-SEM-004', 'SEMANTICA', 'TEMPO_REAL', 'timestampEvento', 'EVENT_TIME_COHERENT',  '{"maxFutureSeconds":60}'::jsonb, 'A data/hora do evento é incoerente face ao relógio de referência.', TRUE)
ON CONFLICT (codigo_regra) DO NOTHING;

INSERT INTO consumidores_externos (consumidor_id, nome, api_key, ativo) VALUES
    ('CONS-ECRA-PARAGEM',   'Sistema de Ecras de Paragem', 'key-ecra-paragem-01',   TRUE),
    ('CONS-APP-MOBILIDADE', 'Aplicacao Movel de Passageiros', 'key-app-mobilidade-01', TRUE)
ON CONFLICT (consumidor_id) DO NOTHING;

INSERT INTO utilizadores (id_utilizador, nome, email, password_hash, perfil, autoridade_id, ativo) VALUES
    ('U-01', 'Técnico Autoridade A (Braga)', 'braga@map.pt',       'braga123',     'TECNICO_AT',        'AT-BRAGA', TRUE),
    ('U-02', 'Técnico Autoridade B',         'autoridadeb@map.pt', 'atb123',       'TECNICO_AT',        'AT-B',     TRUE),
    ('U-03', 'Técnico Pentágono Urbano',     'pentagono@map.pt',   'pentagono123', 'TECNICO_PENTAGONO', 'GLOBAL',   TRUE),
    ('U-04', 'Administrador MAP',            'admin@map.pt',       'admin123',     'ADMIN',             'GLOBAL',   TRUE)
ON CONFLICT (id_utilizador) DO NOTHING;

INSERT INTO config_simulador (id_parametrizacao, num_veiculos, num_rotas, frequencia_eventos_seg, cenario_ativo, em_execucao) VALUES
    ('DEFAULT', 20, 5, 10, 'normal', FALSE)
ON CONFLICT (id_parametrizacao) DO NOTHING;
