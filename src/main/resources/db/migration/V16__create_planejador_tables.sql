CREATE TABLE orcamento_categoria (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuario(id) ON DELETE CASCADE,
    categoria VARCHAR(50) NOT NULL,
    categoria_normalizada VARCHAR(60) NOT NULL,
    mes VARCHAR(20) NOT NULL,
    ano INTEGER NOT NULL,
    limite_valor NUMERIC(14, 2) NOT NULL,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_orcamento_usuario_cat_mes_ano UNIQUE (usuario_id, categoria_normalizada, mes, ano)
);

CREATE INDEX idx_orcamento_usuario_ano_mes ON orcamento_categoria(usuario_id, ano, mes);

CREATE TABLE meta_financeira (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuario(id) ON DELETE CASCADE,
    titulo VARCHAR(80) NOT NULL,
    valor_alvo NUMERIC(14, 2) NOT NULL,
    valor_atual NUMERIC(14, 2) NOT NULL DEFAULT 0,
    aporte_mensal_desejado NUMERIC(14, 2) NOT NULL DEFAULT 0,
    concluida BOOLEAN NOT NULL DEFAULT FALSE,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_meta_financeira_usuario ON meta_financeira(usuario_id);

CREATE TABLE transacao_importada (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuario(id) ON DELETE CASCADE,
    origem VARCHAR(20) NOT NULL,
    external_tx_id VARCHAR(120) NOT NULL,
    descricao VARCHAR(120) NOT NULL,
    valor NUMERIC(14, 2) NOT NULL,
    tipo VARCHAR(15) NOT NULL,
    data_lancamento DATE NOT NULL,
    categoria_sugerida VARCHAR(50),
    despesa_id BIGINT REFERENCES despesas(id) ON DELETE SET NULL,
    saldo_id BIGINT REFERENCES saldos(id) ON DELETE SET NULL,
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_transacao_importada_dedup UNIQUE (usuario_id, origem, external_tx_id)
);

CREATE INDEX idx_transacao_importada_usuario ON transacao_importada(usuario_id, origem);
