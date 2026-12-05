import { state } from './state.js?v=5.6';
import { apiFetch } from './api.js?v=5.6';
import { escapeHtml, formatarValorInput, formatCurrency, parseValorMonetario, showToast } from './ui.js?v=5.6';

let ultimoResumoInvestimentos = null;

export function inicializarInvestimentos() {
    document.getElementById('btnAtualizarInvestimentos')?.addEventListener('click', () => {
        const val = parseValorMonetario(document.getElementById('inputAporteMensal')?.value);
        carregarInvestimentos(Number.isFinite(val) && val > 0 ? val : null);
    });

    document.getElementById('btnSimularAporte')?.addEventListener('click', () => {
        const val = parseValorMonetario(document.getElementById('inputAporteMensal')?.value);
        if (!Number.isFinite(val) || val <= 0) {
            showToast('Informe um valor positivo para simular o aporte do mês.', 'error');
            return;
        }
        carregarInvestimentos(val);
    });

    document.getElementById('btnUsarSobraLivre')?.addEventListener('click', () => {
        const sobra = Number(state.resumo?.saldoDisponivel || 0);
        if (sobra <= 0) {
            showToast('Sua sobra prevista no mês atual não está positiva. Digite um valor manual.', 'error');
            return;
        }
        const input = document.getElementById('inputAporteMensal');
        if (input) input.value = formatarValorInput(sobra);
        carregarInvestimentos(sobra);
    });

    document.getElementById('formEstrategiaCarteira')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const payload = {
            perfilRisco: ultimoResumoInvestimentos?.perfilRisco || 'MODERADO',
            mesesReserva: Number(document.getElementById('estMesesReserva').value),
            pctLiquidez: Number(document.getElementById('estPctLiquidez').value),
            pctTesouro: Number(document.getElementById('estPctTesouro').value),
            pctFiis: Number(document.getElementById('estPctFiis').value),
            pctAcoes: Number(document.getElementById('estPctAcoes').value),
            tickersMonitorados: document.getElementById('estTickersMonitorados').value.trim()
        };
        const soma = payload.pctLiquidez + payload.pctTesouro + payload.pctFiis + payload.pctAcoes;
        if (soma !== 100) {
            showToast(`A soma dos pesos precisa dar 100% (atualmente está em ${soma}%).`, 'error');
            return;
        }
        const btn = document.getElementById('btnSalvarEstrategia');
        btn.disabled = true;
        try {
            const dados = await apiFetch('/investimentos/estrategia', {
                method: 'PUT',
                body: JSON.stringify(payload)
            });
            renderizarCarteiraInvestimentos(dados);
            showToast('Estratégia de carteira salva e recalculada!');
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
        }
    });

    document.getElementById('invPerfisContainer')?.addEventListener('click', async (e) => {
        const card = e.target.closest('button[data-perfil-risco]');
        if (!card) return;
        const perfil = card.dataset.perfilRisco;
        if (!perfil) return;
        card.disabled = true;
        try {
            const dados = await apiFetch(`/investimentos/estrategia/perfil/${encodeURIComponent(perfil)}`, {
                method: 'POST'
            });
            renderizarCarteiraInvestimentos(dados);
            showToast(`Perfil ${perfil} aplicado na carteira-alvo!`);
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            card.disabled = false;
        }
    });

    document.getElementById('btnAlertarComprasTelegram')?.addEventListener('click', async () => {
        const btn = document.getElementById('btnAlertarComprasTelegram');
        if (btn) {
            btn.disabled = true;
            btn.textContent = 'Enviando alertas...';
        }
        try {
            const resp = await apiFetch('/investimentos/alertar-telegram', { method: 'POST' });
            if (resp?.enviado) {
                showToast('Resumo de oportunidades enviado para o seu Telegram!');
            } else {
                showToast('Nenhum alerta enviado. Verifique se o seu Telegram está vinculado na aba Conta.', 'error');
            }
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.textContent = 'Enviar alertas ao Telegram';
            }
        }
    });

    document.getElementById('formConsultorIa')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnAnalisarCarteiraIa');
        const box = document.getElementById('boxRespostaIa');
        const pergunta = document.getElementById('inputPerguntaIa')?.value.trim() || '';
        const lente = document.getElementById('selectLenteIa')?.value || 'COMPLETA';
        if (btn) {
            btn.disabled = true;
            btn.textContent = 'Analisando carteira...';
        }
        try {
            const resp = await apiFetch('/investimentos/consultor-ia', {
                method: 'POST',
                body: JSON.stringify({ pergunta: pergunta || null, lente })
            });
            if (box && resp) {
                box.innerHTML = `${escapeHtml(resp.analise || '')}<small class="inv-ia-meta">${escapeHtml(resp.avisoPrivacidade || '')} • Gerado em ${escapeHtml(resp.geradoEm || '')} (${escapeHtml(resp.modelo || '')})</small>`;
            }
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.textContent = 'Analisar com IA';
            }
        }
    });
}

export async function carregarInvestimentos(aporteOpcional = null) {
    if (!state.token || state.user?.plano !== 'PRO') return;
    const btn = document.getElementById('btnAtualizarInvestimentos');
    if (btn) {
        btn.disabled = true;
        btn.textContent = 'Consultando mercado...';
    }
    try {
        const query = aporteOpcional ? `?aporte=${encodeURIComponent(aporteOpcional)}` : '';
        const dados = await apiFetch(`/investimentos/resumo${query}`);
        if (dados) {
            renderizarCarteiraInvestimentos(dados);
        }
    } catch (err) {
        showToast(err.message, 'error');
    } finally {
        if (btn) {
            btn.disabled = false;
            btn.textContent = 'Atualizar Mercado & Carteira';
        }
    }
}

function renderizarCarteiraInvestimentos(d) {
    ultimoResumoInvestimentos = d;

    const ind = d.indicadores || {};
    document.getElementById('invSelicValor').textContent = ind.selicMetaAnual != null ? `${Number(ind.selicMetaAnual).toFixed(2)}% a.a.` : 'Indisp.';
    document.getElementById('invCdiValor').textContent = ind.cdiAnual != null ? `${Number(ind.cdiAnual).toFixed(2)}% a.a.` : 'Indisp.';
    document.getElementById('invIpcaValor').textContent = ind.ipcaMensal != null ? `${Number(ind.ipcaMensal).toFixed(2)}% mês` : 'Indisp.';
    document.getElementById('invSaldoTotalValor').textContent = formatCurrency(d.saldoTotalCarteira || 0);

    const rendaEl = document.getElementById('invRendaPassivaValor');
    if (rendaEl) {
        rendaEl.textContent = `${formatCurrency(d.rendaPassivaMensalEstimada || 0)}/mês`;
    }
    const cobEl = document.getElementById('invCoberturaFixosTexto');
    if (cobEl) {
        cobEl.textContent = `${Number(d.coberturaDespesasFixasPct || 0).toFixed(1)}% dos gastos fixos`;
    }

    const libValorEl = document.getElementById('invLiberdadeValor');
    if (libValorEl) {
        libValorEl.textContent = formatCurrency(d.patrimonioLiberdadeFinanceira || 0);
    }
    const libHintEl = document.getElementById('invLiberdadeHint');
    if (libHintEl) {
        const m = d.mesesParaLiberdadeFinanceira;
        if (m === 0) {
            libHintEl.textContent = 'Meta atingida pela renda passiva!';
        } else if (m != null && m > 0) {
            const anos = Math.floor(m / 12);
            const rem = m % 12;
            const tempo = anos > 0 ? `~${anos}a ${rem}m` : `~${rem} meses`;
            libHintEl.textContent = `Previsão ${tempo} com aporte atual`;
        } else {
            libHintEl.textContent = 'Meta 100% dos fixos (regra 6% a.a.)';
        }
    }

    const metodoEl = document.getElementById('invMetodoAtivoTexto');
    if (metodoEl && d.metodoEstrategia) {
        metodoEl.textContent = d.metodoEstrategia;
    }

    const perfisEl = document.getElementById('invPerfisContainer');
    if (perfisEl && Array.isArray(d.perfisDisponiveis)) {
        perfisEl.innerHTML = d.perfisDisponiveis.map(p => {
            const ativo = p.codigo === d.perfilRisco;
            return `
                <button type="button" class="inv-profile-card ${ativo ? 'is-active' : ''}" data-perfil-risco="${escapeHtml(p.codigo)}" aria-pressed="${ativo}">
                    <div class="inv-profile-head">
                        <strong>${escapeHtml(p.titulo)}</strong>
                        ${ativo ? '<span class="badge-pro">Ativo</span>' : ''}
                    </div>
                    <p>${escapeHtml(p.descricao)}</p>
                    <span class="inv-profile-mix">${p.pctLiquidez}% CDB • ${p.pctTesouro}% Tesouro • ${p.pctFiis}% FIIs • ${p.pctAcoes}% Ações (${p.mesesReserva}m res.)</span>
                </button>
            `;
        }).join('');
    }

    const pctRes = Math.min(100, Math.round(Number(d.pctReservaCdb || 0)));
    document.getElementById('invReservaTexto').textContent = `${formatCurrency(d.reservaAtualCdb || 0)} de ${formatCurrency(d.reservaIdealCdb || 0)} (${pctRes}%)`;
    document.getElementById('invReservaMetaHint').textContent = Number(d.gastoFixoMensal || 0) > 0
        ? `${d.mesesReserva} meses × ${formatCurrency(d.gastoFixoMensal)} de despesas fixas`
        : 'Cadastre despesas fixas no Painel para calcular a reserva ideal';
    const barReserva = document.getElementById('invReservaProgressBar');
    if (barReserva) barReserva.style.width = `${pctRes}%`;

    const inputAporte = document.getElementById('inputAporteMensal');
    if (inputAporte && !inputAporte.value && d.aporteConsiderado) {
        inputAporte.value = formatarValorInput(d.aporteConsiderado);
    }

    document.getElementById('estMesesReserva').value = d.mesesReserva ?? 6;
    document.getElementById('estPctLiquidez').value = d.pctLiquidez ?? 40;
    document.getElementById('estPctTesouro').value = d.pctTesouro ?? 25;
    document.getElementById('estPctFiis').value = d.pctFiis ?? 20;
    document.getElementById('estPctAcoes').value = d.pctAcoes ?? 15;
    document.getElementById('estTickersMonitorados').value = d.tickersMonitorados || '';

    const oppEl = document.getElementById('listaOportunidadesMercado');
    if (oppEl) {
        const opps = d.oportunidades || [];
        oppEl.innerHTML = opps.length === 0
            ? '<div class="empty-state-sm">Nenhuma oportunidade calculada no momento.</div>'
            : opps.map(o => {
                const badgeCls = o.nivel === 'PRIORIDADE' || o.nivel === 'OK'
                    ? 'badge-paga'
                    : (o.nivel === 'OPORTUNIDADE' ? 'badge-fixa' : 'badge-parcela');
                return `
                    <article class="inv-opp-card rb-spotlight">
                        <div><span class="badge ${badgeCls}">${escapeHtml(o.tag || '')}</span></div>
                        <strong>${escapeHtml(o.titulo || '')}</strong>
                        <span class="inv-opp-tecnica">${escapeHtml(o.tecnica || '')}</span>
                        <p>${escapeHtml(o.explicacao || '')}</p>
                    </article>
                `;
            }).join('');
    }

    const tbodyClasses = document.getElementById('tbodyAlocacaoClasses');
    if (tbodyClasses) {
        tbodyClasses.innerHTML = (d.classes || []).map(c => {
            const desvio = Number(c.desvioPct || 0);
            const cls = desvio < -4 ? 'text-danger' : (desvio > 4 ? 'text-healthy' : '');
            const sinal = desvio > 0 ? `+${desvio.toFixed(1)}` : desvio.toFixed(1);
            return `
                <tr>
                    <td data-label="Classe"><strong>${escapeHtml(c.nome)}</strong></td>
                    <td data-label="Saldo Atual" class="text-right tabular">${formatCurrency(c.saldoAtual)}</td>
                    <td data-label="Atual (%)" class="text-right tabular">${Number(c.pctAtual || 0).toFixed(1)}%</td>
                    <td data-label="Alvo (%)" class="text-right tabular">${c.pctAlvo}%</td>
                    <td data-label="Desvio" class="text-right tabular ${cls}"><strong>${sinal} p.p.</strong></td>
                </tr>
            `;
        }).join('');
    }

    const planoEl = document.getElementById('listaPlanoAporte');
    if (planoEl) {
        const plano = d.planoAporteMensal || [];
        planoEl.innerHTML = plano.length === 0
            ? '<div class="empty-state-sm">Defina um aporte acima para gerar o plano mensal de compra.</div>'
            : plano.map(item => `
                <article class="income-item rb-spotlight">
                    <div class="income-top">
                        <div class="income-info">
                            <h4>${escapeHtml(item.titulo)}</h4>
                            <span class="income-meta">${escapeHtml(item.classe)}${item.cotasEstimadas != null ? ` • ~${item.cotasEstimadas} cota(s)` : ''}</span>
                        </div>
                        <span class="income-val">${formatCurrency(item.valorSugerido)}</span>
                    </div>
                    <p class="panel-subtitle">${escapeHtml(item.motivo)}</p>
                </article>
            `).join('');
    }

    const tbodyRadar = document.getElementById('tbodyRadarMercado');
    if (tbodyRadar) {
        const radar = d.radarMercado || [];
        tbodyRadar.innerHTML = radar.length === 0
            ? '<tr><td colspan="7" class="empty-state">Nenhuma cotação obtida no momento. Tente atualizar novamente em instantes.</td></tr>'
            : radar.map(r => {
                const var52 = r.variacao52SemPct != null ? `${Number(r.variacao52SemPct).toFixed(1)}%` : '—';
                const dyOuTaxa = r.classe === 'Tesouro Direto'
                    ? `${Number(r.dividendYield12m || 0).toFixed(2)}% a.a.`
                    : (Number(r.dividendYield12m || 0) > 0 ? `${Number(r.dividendYield12m).toFixed(2)}%` : '—');
                const tetoBarsiHtml = r.precoTetoBarsi != null
                    ? `${formatCurrency(r.precoTetoBarsi)}${r.margemBarsiPct != null ? `<br><small class="stat-sub ${Number(r.margemBarsiPct) >= 0 ? 'text-healthy' : ''}">${Number(r.margemBarsiPct) >= 0 ? '+' : ''}${Number(r.margemBarsiPct).toFixed(1)}% margem</small>` : ''}`
                    : '—';
                const rec = r.recomendacaoCompra || '';
                const sinalCls = rec === 'COMPRA FORTE' || rec === 'BOM PARA COMPRAR' || r.sinal?.includes('Desconto') || r.sinal?.includes('atrativa') || r.sinal?.includes('Abaixo do Preço Teto')
                    ? 'badge-paga'
                    : (rec === 'AGUARDAR' || r.sinal?.includes('máxima') || r.sinal?.includes('Acima') ? 'badge-parcela' : 'badge-neutral');
                const labelPrincipal = rec || r.sinal || 'Em linha';
                const detalheSinal = rec && r.sinal && rec !== r.sinal
                    ? `<br><small class="stat-sub">${escapeHtml(r.sinal)}</small>`
                    : '';
                return `
                    <tr>
                        <td data-label="Ativo"><strong>${escapeHtml(r.ticker)}</strong>${r.setorBarsi ? `<br><small class="stat-sub">${escapeHtml(r.setorBarsi)}</small>` : ''}</td>
                        <td data-label="Classe">${escapeHtml(r.classe)}</td>
                        <td data-label="Preço Unit." class="text-right tabular">${formatCurrency(r.precoAtual || 0)}</td>
                        <td data-label="Preço Teto (Barsi)" class="text-right tabular">${tetoBarsiHtml}</td>
                        <td data-label="vs Máx. 52s" class="text-right tabular">${var52}</td>
                        <td data-label="DY / Taxa" class="text-right tabular">${dyOuTaxa}</td>
                        <td data-label="Sinal"><span class="badge ${sinalCls}">${escapeHtml(labelPrincipal)}</span>${detalheSinal}</td>
                    </tr>
                `;
            }).join('');
    }
}
