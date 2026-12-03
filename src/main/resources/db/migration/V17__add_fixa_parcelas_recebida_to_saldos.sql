ALTER TABLE saldos ADD COLUMN is_fixa BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE saldos ADD COLUMN is_recebida BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE saldos ADD COLUMN parcela_atual INTEGER;
ALTER TABLE saldos ADD COLUMN total_parcelas INTEGER;
ALTER TABLE saldos ADD COLUMN grupo_parcelamento VARCHAR(36);

CREATE INDEX IF NOT EXISTS idx_saldos_grupo_parcelamento ON saldos(grupo_parcelamento);
CREATE INDEX IF NOT EXISTS idx_saldos_fixa_mes_ano ON saldos(is_fixa, mes, ano);
