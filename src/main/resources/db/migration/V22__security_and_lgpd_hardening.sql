ALTER TABLE usuario
    ADD COLUMN IF NOT EXISTS token_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS email_pendente VARCHAR(100),
    ADD COLUMN IF NOT EXISTS tentativas_recuperacao INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN IF NOT EXISTS termos_aceitos_em TIMESTAMP,
    ADD COLUMN IF NOT EXISTS versao_termos_aceita VARCHAR(20);

CREATE INDEX IF NOT EXISTS idx_usuario_email_pendente ON usuario (email_pendente);

ALTER TABLE mensageria_vinculo
    ADD COLUMN IF NOT EXISTS codigo_expiracao TIMESTAMP;

CREATE UNIQUE INDEX IF NOT EXISTS uq_mensageria_canal_chat_ativo
    ON mensageria_vinculo (canal, chat_id)
    WHERE ativo = TRUE AND chat_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS auditoria_seguranca (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT REFERENCES usuario(id) ON DELETE SET NULL,
    email_mascarado VARCHAR(120),
    evento VARCHAR(60) NOT NULL,
    detalhes VARCHAR(255),
    criado_em TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_auditoria_usuario ON auditoria_seguranca (usuario_id, criado_em DESC);
