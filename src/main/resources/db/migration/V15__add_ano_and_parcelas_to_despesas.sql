ALTER TABLE despesas ADD COLUMN ano INTEGER;

UPDATE despesas
SET ano = COALESCE(
    CAST(EXTRACT(YEAR FROM data_vencimento) AS INTEGER),
    CAST(EXTRACT(YEAR FROM CURRENT_DATE) AS INTEGER)
)
WHERE ano IS NULL;

ALTER TABLE despesas ALTER COLUMN ano SET NOT NULL;

ALTER TABLE despesas ADD COLUMN parcela_atual INTEGER;
ALTER TABLE despesas ADD COLUMN total_parcelas INTEGER;
ALTER TABLE despesas ADD COLUMN grupo_parcelamento VARCHAR(36);

CREATE INDEX IF NOT EXISTS idx_despesas_usuario_ano_mes ON despesas(usuario_id, ano, mes);
CREATE INDEX IF NOT EXISTS idx_saldos_usuario_ano_mes ON saldos(usuario_id, ano, mes);
CREATE INDEX IF NOT EXISTS idx_despesas_grupo_parcelamento ON despesas(grupo_parcelamento);
