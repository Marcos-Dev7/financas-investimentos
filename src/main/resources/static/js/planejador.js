import { MESES_LABEL, state } from './state.js?v=5.4';
import { apiFetch } from './api.js?v=5.4';
import {
    ICON_SVG,
    confirmarAcaoDestrutiva,
    escapeHtml,
    formatarValorInput,
    formatCurrency,
    isoToBrDate,
    parseValorMonetario,
    showToast
} from './ui.js?v=5.4';

let onDadosImportadosCallback = null;
let previewItensAtual = [];
let previewOrigemAtual = 'CSV';
let subAbaAtual = 'orcamento';
let horizonteProjecao = 6;
let pluggyInicializado = false;
let pluggyInvestimentosCache = [];
let metasCache = [];

function sairModoEdicaoMeta() {
    const form = document.getElementById('formNovaMeta');
    form?.reset();
    const editIdEl = document.getElementById('metaEditandoId');
    if (editIdEl) editIdEl.value = '';
    const valorAtualEl = document.getElementById('metaValorAtualInput');
    if (valorAtualEl) valorAtualEl.value = '0,00';
    const chkCdb = document.getElementById('metaVincularCdbCheck');
    if (chkCdb) chkCdb.checked = false;
    const btnSubmit = document.getElementById('btnSubmitMeta');
    if (btnSubmit) btnSubmit.textContent = 'Criar Meta';
    document.getElementById('btnCancelarEdicaoMeta')?.classList.add('hidden');
}

export function inicializarPlanejador(onDadosImportados) {
    onDadosImportadosCallback = onDadosImportados;

    const tabsList = document.getElementById('plannerTabsList');
    tabsList?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-planner-tab]');
        if (!btn) return;
        selecionarSubAbaPlanejador(btn.dataset.plannerTab);
    });

    document.getElementById('formOrcamentoCategoria')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const categoria = document.getElementById('orcamentoCategoriaInput').value.trim();
        const limiteValor = parseValorMonetario(document.getElementById('orcamentoLimiteInput').value);
        if (!Number.isFinite(limiteValor) || limiteValor <= 0) {
            showToast('Informe um limite mensal válido maior que zero (ex.: 1.200,00).', 'error');
            document.getElementById('orcamentoLimiteInput')?.focus();
            return;
        }
        try {
            await apiFetch('/planejador/orcamentos', {
                method: 'POST',
                body: JSON.stringify({
                    categoria,
                    mes: state.mesAtual,
                    ano: state.anoAtual,
                    limiteValor
                })
            });
            document.getElementById('formOrcamentoCategoria').reset();
            showToast('Teto de orçamento salvo.');
            await carregarResumoOrcamento();
        } catch (err) {
            showToast(err.message, 'error');
        }
    });

    document.getElementById('listaOrcamentos')?.addEventListener('click', async (e) => {
        const btn = e.target.closest('button[data-action="remover-orcamento"]');
        if (!btn) return;
        const id = Number(btn.dataset.id);
        if (!Number.isFinite(id)) return;
        try {
            await apiFetch(`/planejador/orcamentos/${id}`, { method: 'DELETE' });
            showToast('Orçamento removido.');
            await carregarResumoOrcamento();
        } catch (err) {
            showToast(err.message, 'error');
        }
    });

    document.getElementById('btnCancelarEdicaoMeta')?.addEventListener('click', () => {
        sairModoEdicaoMeta();
    });

    document.getElementById('formNovaMeta')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const editId = document.getElementById('metaEditandoId')?.value;
        const titulo = document.getElementById('metaTituloInput').value.trim();
        const valorAlvo = parseValorMonetario(document.getElementById('metaValorAlvoInput').value);
        const valorAtual = parseValorMonetario(document.getElementById('metaValorAtualInput').value || '0');
        const aporteMensalDesejado = parseValorMonetario(document.getElementById('metaAporteMensalInput').value || '0');

        if (!Number.isFinite(valorAlvo) || valorAlvo <= 0) {
            showToast('Informe um valor alvo válido maior que zero (ex.: 34.000,00).', 'error');
            document.getElementById('metaValorAlvoInput')?.focus();
            return;
        }
        if (!Number.isFinite(valorAtual) || valorAtual < 0 || !Number.isFinite(aporteMensalDesejado) || aporteMensalDesejado < 0) {
            showToast('Verifique os valores informados para a meta.', 'error');
            return;
        }

        try {
            const vincularReservaCdb = Boolean(document.getElementById('metaVincularCdbCheck')?.checked);
            const payload = JSON.stringify({
                titulo,
                valorAlvo,
                valorAtual,
                aporteMensalDesejado,
                vincularReservaCdb
            });
            if (editId) {
                await apiFetch(`/planejador/metas/${editId}`, {
                    method: 'PUT',
                    body: payload
                });
                showToast('Meta financeira atualizada!');
            } else {
                await apiFetch('/planejador/metas', {
                    method: 'POST',
                    body: payload
                });
                showToast('Meta financeira criada.');
            }
            sairModoEdicaoMeta();
            await carregarMetas();
        } catch (err) {
            showToast(err.message, 'error');
        }
    });

    document.getElementById('listaMetasFinanceiras')?.addEventListener('click', async (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        const id = Number(btn.dataset.id);
        if (!Number.isFinite(id)) return;

        if (btn.dataset.action === 'aportar-meta') {
            const input = btn.closest('.goal-card')?.querySelector('input[data-aporte-input]');
            const valor = parseValorMonetario(input?.value);
            if (!Number.isFinite(valor) || valor <= 0) {
                showToast('Informe um valor positivo para o aporte.', 'error');
                input?.focus();
                return;
            }
            try {
                await apiFetch(`/planejador/metas/${id}/aportar`, {
                    method: 'POST',
                    body: JSON.stringify({ valor })
                });
                showToast('Aporte registrado na meta!');
                await carregarMetas();
            } catch (err) {
                showToast(err.message, 'error');
            }
        } else if (btn.dataset.action === 'editar-meta') {
            const meta = metasCache.find(item => item.id === id);
            if (!meta) return;
            document.getElementById('metaEditandoId').value = String(meta.id);
            document.getElementById('metaTituloInput').value = meta.titulo || '';
            document.getElementById('metaValorAlvoInput').value = formatarValorInput(meta.valorAlvo);
            document.getElementById('metaValorAtualInput').value = formatarValorInput(meta.valorAtual || 0);
            document.getElementById('metaAporteMensalInput').value = Number(meta.aporteMensalDesejado || 0) > 0
                ? formatarValorInput(meta.aporteMensalDesejado)
                : '';
            const chkCdb = document.getElementById('metaVincularCdbCheck');
            if (chkCdb) chkCdb.checked = Boolean(meta.vincularReservaCdb);
            const btnSubmit = document.getElementById('btnSubmitMeta');
            if (btnSubmit) btnSubmit.textContent = 'Salvar Meta';
            document.getElementById('btnCancelarEdicaoMeta')?.classList.remove('hidden');
            const alvoInput = document.getElementById('metaValorAlvoInput');
            alvoInput?.scrollIntoView({ behavior: 'smooth', block: 'center' });
            alvoInput?.focus();
            alvoInput?.select();
        } else if (btn.dataset.action === 'excluir-meta') {
            const ok = await confirmarAcaoDestrutiva(
                'Excluir Meta',
                `Deseja excluir a meta "${btn.dataset.titulo || 'selecionada'}"?`,
                'Excluir Meta'
            );
            if (!ok) return;
            try {
                await apiFetch(`/planejador/metas/${id}`, { method: 'DELETE' });
                if (document.getElementById('metaEditandoId')?.value === String(id)) {
                    sairModoEdicaoMeta();
                }
                showToast('Meta excluída.');
                await carregarMetas();
            } catch (err) {
                showToast(err.message, 'error');
            }
        }
    });

    document.querySelectorAll('[data-projecao-meses]').forEach(btn => {
        btn.addEventListener('click', async () => {
            horizonteProjecao = Number(btn.dataset.projecaoMeses || 6);
            document.querySelectorAll('[data-projecao-meses]').forEach(b => {
                b.classList.toggle('active', Number(b.dataset.projecaoMeses) === horizonteProjecao);
            });
            await carregarProjecao();
        });
    });

    const fileInputExtrato = document.getElementById('arquivoExtratoInput');
    const btnLimparExtrato = document.getElementById('btnLimparArquivoExtrato');
    const sincronizarVisibilidadeLimparExtrato = () => {
        const temArquivo = Boolean(fileInputExtrato?.files?.length);
        const temPreview = previewItensAtual.length > 0;
        btnLimparExtrato?.classList.toggle('hidden', !temArquivo && !temPreview);
    };

    fileInputExtrato?.addEventListener('change', () => {
        sincronizarVisibilidadeLimparExtrato();
    });

    btnLimparExtrato?.addEventListener('click', () => {
        if (fileInputExtrato) fileInputExtrato.value = '';
        previewItensAtual = [];
        renderizarPreviewImportacao();
        sincronizarVisibilidadeLimparExtrato();
    });

    document.getElementById('formImportarExtrato')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const arquivo = fileInputExtrato?.files?.[0];
        if (!arquivo) {
            showToast('Selecione um arquivo CSV, OFX ou PDF.', 'error');
            return;
        }
        const formData = new FormData();
        formData.append('file', arquivo);
        const btn = document.getElementById('btnAnalisarExtrato');
        btn.disabled = true;
        btn.textContent = 'Analisando...';
        try {
            const itens = await apiFetch('/planejador/importar/preview', {
                method: 'POST',
                body: formData
            });
            previewItensAtual = Array.isArray(itens) ? itens : [];
            previewOrigemAtual = previewItensAtual[0]?.origem || 'CSV';
            renderizarPreviewImportacao();
            sincronizarVisibilidadeLimparExtrato();
            showToast(`${previewItensAtual.length} transação(ões) encontradas no extrato.`);
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Analisar Extrato';
        }
    });

    document.getElementById('btnConfirmarImportacao')?.addEventListener('click', async () => {
        const selecionados = [];
        document.querySelectorAll('#tbodyPreviewImportacao tr[data-idx]').forEach(tr => {
            const chk = tr.querySelector('input[data-field="selecionar"]');
            if (!chk?.checked) return;
            const idx = Number(tr.dataset.idx);
            const base = previewItensAtual[idx];
            if (!base) return;
            const catInput = tr.querySelector('input[data-field="categoria"]');
            const tipoSel = tr.querySelector('select[data-field="tipo"]');
            const chkConciliar = tr.querySelector('input[data-field="conciliar"]');
            const conciliarId = chkConciliar?.checked && base.despesaConciliavelId ? base.despesaConciliavelId : null;
            selecionados.push({
                externalTxId: base.externalTxId,
                descricao: base.descricao,
                valor: base.valor,
                tipo: tipoSel?.value || base.tipo,
                data: base.data,
                categoria: catInput?.value.trim() || base.categoriaSugerida || 'Outros',
                isFixa: false,
                isPaga: true,
                conciliarDespesaId: conciliarId
            });
        });

        if (selecionados.length === 0) {
            showToast('Marque pelo menos um lançamento novo para importar.', 'error');
            return;
        }

        const btn = document.getElementById('btnConfirmarImportacao');
        btn.disabled = true;
        try {
            const resp = await apiFetch('/planejador/importar/confirmar', {
                method: 'POST',
                body: JSON.stringify({
                    origem: previewOrigemAtual,
                    itens: selecionados
                })
            });
            showToast(resp?.mensagem || 'Importação concluída!');
            if (fileInputExtrato) fileInputExtrato.value = '';
            previewItensAtual = [];
            renderizarPreviewImportacao();
            sincronizarVisibilidadeLimparExtrato();
            if (typeof onDadosImportadosCallback === 'function') {
                await onDadosImportadosCallback();
            }
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
        }
    });

    function aplicarVisaoPluggy(visao) {
        const conexoes = visao?.conexoes || [];
        const contas = visao?.contas || [];
        const investimentos = visao?.investimentos || [];

        renderizarConexoesPluggy(conexoes);
        document.getElementById('pluggyTotalContas').textContent = formatCurrency(visao?.totalSaldoContas || 0);
        document.getElementById('pluggyTotalFaturas').textContent = formatCurrency(visao?.totalFaturaCartoes || 0);
        document.getElementById('pluggyLimiteDisp').textContent = formatCurrency(visao?.totalLimiteDisponivel || 0);
        document.getElementById('pluggyTotalInvestido').textContent = formatCurrency(visao?.totalInvestido || 0);
        document.getElementById('pluggyKpisWrap')?.classList.toggle('hidden', conexoes.length === 0 && contas.length === 0);

        renderizarInvestimentosPluggy(investimentos);
        renderizarWebhooksPluggy(visao?.ultimosWebhooks || []);

        const select = document.getElementById('selectContaPluggy');
        select.innerHTML = '';
        contas.forEach(c => {
            const opt = document.createElement('option');
            opt.value = c.id;
            const prefixoBanco = c.instituicao ? `${c.instituicao} • ` : '';
            const tipoRotulo = c.tipo === 'CREDIT' ? 'Cartão' : 'Conta';
            opt.textContent = `${prefixoBanco}${c.nome} (${tipoRotulo}) — ${formatCurrency(c.saldo)}`;
            select.appendChild(opt);
        });

        if (contas.length === 0) {
            document.getElementById('pluggySyncControls')?.classList.add('hidden');
            showToast('Conexões consultadas, mas nenhuma conta ativa retornou saldos ainda.', 'error');
        } else {
            document.getElementById('pluggySyncControls')?.classList.remove('hidden');
            showToast(`${conexoes.length} conexão(ões) consultada(s) e ${contas.length} conta(s) carregada(s).`);
        }
    }

    document.getElementById('btnCarregarContasPluggy')?.addEventListener('click', async () => {
        const btn = document.getElementById('btnCarregarContasPluggy');
        btn.disabled = true;
        btn.textContent = 'Conectando...';
        try {
            const visao = await apiFetch('/openfinance/visao?atualizar=true');
            aplicarVisaoPluggy(visao);
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Atualizar Dados';
        }
    });

    document.getElementById('btnSincronizarBancosPluggy')?.addEventListener('click', async () => {
        const btn = document.getElementById('btnSincronizarBancosPluggy');
        btn.disabled = true;
        btn.textContent = 'Sincronizando bancos...';
        try {
            const visao = await apiFetch('/openfinance/sincronizar', { method: 'POST' });
            aplicarVisaoPluggy(visao);
            showToast('Solicitação de atualização enviada aos bancos!');
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Sincronizar Bancos';
        }
    });

    document.getElementById('btnBuscarTxPluggy')?.addEventListener('click', async () => {
        const accountId = document.getElementById('selectContaPluggy')?.value;
        const de = document.getElementById('pluggyDataDe')?.value || '';
        const ate = document.getElementById('pluggyDataAte')?.value || '';
        if (!accountId) {
            showToast('Selecione uma conta primeiro.', 'error');
            return;
        }
        const params = new URLSearchParams({ accountId });
        if (de) params.set('de', de);
        if (ate) params.set('ate', ate);

        const btn = document.getElementById('btnBuscarTxPluggy');
        btn.disabled = true;
        btn.textContent = 'Sincronizando...';
        try {
            const itens = await apiFetch(`/openfinance/transacoes?${params.toString()}`);
            previewItensAtual = Array.isArray(itens) ? itens : [];
            previewOrigemAtual = 'PLUGGY';
            renderizarPreviewImportacao();
            document.getElementById('btnLimparArquivoExtrato')?.classList.toggle('hidden', previewItensAtual.length === 0);
            showToast(`${previewItensAtual.length} transação(ões) carregada(s) do Meu Pluggy.`);
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Buscar Transações';
        }
    });
    document.getElementById('chkPluggyMostrarZerados')?.addEventListener('change', () => {
        renderizarInvestimentosPluggy(pluggyInvestimentosCache);
    });
}

export async function carregarPlanejador() {
    if (!state.token) return;
    await Promise.all([
        carregarResumoOrcamento(),
        carregarMetas(),
        carregarProjecao(),
        verificarStatusOpenFinance()
    ]);
}

function selecionarSubAbaPlanejador(tabKey) {
    subAbaAtual = tabKey || 'orcamento';
    document.querySelectorAll('#plannerTabsList [data-planner-tab]').forEach(btn => {
        const active = btn.dataset.plannerTab === subAbaAtual;
        btn.classList.toggle('active', active);
        btn.setAttribute('aria-selected', active ? 'true' : 'false');
    });
    document.querySelectorAll('[data-planner-panel]').forEach(panel => {
        panel.classList.toggle('hidden', panel.dataset.plannerPanel !== subAbaAtual);
    });
}

async function carregarResumoOrcamento() {
    try {
        const dados = await apiFetch(`/planejador/resumo?mes=${state.mesAtual}&ano=${state.anoAtual}`);
        if (!dados) return;

        document.getElementById('plannerPeriodoBadge').textContent = `${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}`;
        document.getElementById('regra50Valor').textContent = formatCurrency(dados.regra50Essenciais);
        document.getElementById('regra30Valor').textContent = formatCurrency(dados.regra30Desejos);
        document.getElementById('regra20Valor').textContent = formatCurrency(dados.regra20Reserva);

        const container = document.getElementById('listaOrcamentos');
        const itens = dados.orcamentos || [];
        if (itens.length === 0) {
            container.innerHTML = `<div class="empty-state-sm">Nenhum teto definido para <strong>${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}</strong>. Defina limites acima para acompanhar seus gastos por categoria.</div>`;
            return;
        }

        container.innerHTML = itens.map(o => {
            const pct = Math.min(100, Math.round(Number(o.percentualUso || 0)));
            const statusMap = {
                SAUDAVEL: { cls: 'badge-paga', barCls: '', icon: ICON_SVG.check, label: 'Saudável' },
                ATENCAO: { cls: 'badge-parcela', barCls: 'progress-bar--warning', icon: ICON_SVG.clock, label: 'Atenção' },
                ESTOURADO: { cls: 'badge-pendente', barCls: 'progress-bar--danger', icon: ICON_SVG.alert, label: 'Estourado' }
            };
            const st = statusMap[o.nivelAlerta] || statusMap.SAUDAVEL;
            return `
                <article class="budget-item">
                    <div class="budget-item-top">
                        <div>
                            <strong>${escapeHtml(o.categoria)}</strong>
                            <span class="income-meta tabular">${formatCurrency(o.gastoAtual)} de ${formatCurrency(o.limiteValor)} (${Number(o.percentualUso || 0).toFixed(0)}%)</span>
                        </div>
                        <div class="action-group">
                            <span class="badge ${st.cls}">${st.icon}<span>${st.label}</span></span>
                            <button type="button" class="btn btn-danger-ghost btn-sm" data-action="remover-orcamento" data-id="${o.id}" aria-label="Remover orçamento ${escapeHtml(o.categoria)}">Excluir</button>
                        </div>
                    </div>
                    <div class="progress-wrap progress-lg" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${pct}">
                        <div class="progress-bar ${st.barCls}" style="width: ${pct}%;"></div>
                    </div>
                </article>
            `;
        }).join('');
    } catch (err) {
        console.error('Erro ao carregar orçamentos:', err);
    }
}

async function carregarMetas() {
    try {
        const metas = await apiFetch('/planejador/metas');
        metasCache = Array.isArray(metas) ? metas : [];
        const container = document.getElementById('listaMetasFinanceiras');
        if (metasCache.length === 0) {
            container.innerHTML = '<div class="empty-state-sm">Nenhuma meta financeira cadastrada ainda. Crie sua Reserva de Emergência ou próximo objetivo.</div>';
            return;
        }

        container.innerHTML = metasCache.map(m => {
            const pct = Math.min(100, Math.round(Number(m.percentualConcluido || 0)));
            let prazoTxt = 'Defina um aporte mensal para estimar prazo';
            if (m.concluida) {
                prazoTxt = 'Meta atingida!';
            } else if (m.mesesEstimadosRestantes !== null) {
                const base = `~${m.mesesEstimadosRestantes} ${m.mesesEstimadosRestantes === 1 ? 'mês' : 'meses'}`;
                const jurosTxt = (m.mesesComJurosCompostos !== null && m.mesesComJurosCompostos !== undefined && m.mesesComJurosCompostos < m.mesesEstimadosRestantes)
                    ? ` (${m.mesesComJurosCompostos} com CDI)`
                    : '';
                prazoTxt = `Estimativa: ${base}${jurosTxt}`;
            }
            return `
                <article class="goal-card rb-spotlight">
                    <div class="goal-card-top">
                        <div>
                            <h4>${escapeHtml(m.titulo)}</h4>
                            <span class="income-meta tabular">${formatCurrency(m.valorAtual)} de ${formatCurrency(m.valorAlvo)} (${Number(m.percentualConcluido || 0).toFixed(0)}%)</span>
                        </div>
                        <div class="action-group">
                            ${m.vincularReservaCdb ? '<span class="badge badge-previa">Sincronizada CDB</span>' : ''}
                            <span class="badge ${m.concluida ? 'badge-paga' : 'badge-fixa'}">${m.concluida ? 'Concluída' : prazoTxt}</span>
                        </div>
                    </div>
                    <div class="progress-wrap progress-lg" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${pct}">
                        <div class="progress-bar" style="width: ${pct}%;"></div>
                    </div>
                    <div class="goal-card-actions">
                        ${!m.concluida ? `
                            <div class="goal-aporte-group">
                                <input type="text" inputmode="decimal" placeholder="Aporte (R$)" data-aporte-input aria-label="Valor do aporte em ${escapeHtml(m.titulo)}">
                                <button type="button" class="btn btn-pay btn-sm" data-action="aportar-meta" data-id="${m.id}">+ Aportar</button>
                            </div>
                        ` : '<span></span>'}
                        <div class="action-group">
                            <button type="button" class="btn btn-outline btn-sm" data-action="editar-meta" data-id="${m.id}">Editar</button>
                            <button type="button" class="btn btn-danger-ghost btn-sm" data-action="excluir-meta" data-id="${m.id}" data-titulo="${escapeHtml(m.titulo)}">Excluir</button>
                        </div>
                    </div>
                </article>
            `;
        }).join('');
    } catch (err) {
        console.error('Erro ao carregar metas:', err);
    }
}

async function carregarProjecao() {
    try {
        const lista = await apiFetch(`/planejador/projecao?meses=${horizonteProjecao}`);
        const tbody = document.getElementById('tbodyProjecao');
        if (!Array.isArray(lista) || lista.length === 0) {
            tbody.innerHTML = '<tr><td colspan="6" class="empty-state">Sem dados suficientes para projeção.</td></tr>';
            return;
        }
        tbody.innerHTML = lista.map(p => {
            const mesKey = (p.mes || '').toLowerCase();
            const mesLabel = MESES_LABEL[mesKey] || p.mes;
            const statusCls = p.status === 'POSITIVO' ? 'badge-paga' : (p.status === 'DEFICIT' ? 'badge-pendente' : 'badge-parcela');
            return `
                <tr>
                    <td data-label="Competência"><strong>${escapeHtml(mesLabel)} / ${p.ano}</strong></td>
                    <td data-label="Receita Prevista" class="text-right tabular">${formatCurrency(p.receitasPrevistas)}</td>
                    <td data-label="Lançadas" class="text-right tabular">${formatCurrency(p.despesasLancadas)}</td>
                    <td data-label="Prévias Fixas" class="text-right tabular">${formatCurrency(p.previasFixas)}</td>
                    <td data-label="Saldo Projetado" class="text-right tabular ${Number(p.saldoProjetado) < 0 ? 'text-danger' : 'text-healthy'}"><strong>${formatCurrency(p.saldoProjetado)}</strong></td>
                    <td data-label="Situação"><span class="badge ${statusCls}">${escapeHtml(p.status)}</span></td>
                </tr>
            `;
        }).join('');
    } catch (err) {
        console.error('Erro ao carregar projeção:', err);
    }
}

async function verificarStatusOpenFinance() {
    try {
        const st = await apiFetch('/openfinance/status');
        const card = document.getElementById('cardOpenFinancePrivado');
        if (!card) return;
        if (st?.habilitado) {
            card.classList.remove('hidden');
            document.getElementById('openFinanceStatusTexto').textContent =
                `Meu Pluggy autorizado (${st.totalItensConfigurados} conexão(ões) configurada(s) no servidor).`;
            if (!pluggyInicializado) {
                pluggyInicializado = true;
                const hoje = new Date();
                const trintaDias = new Date();
                trintaDias.setDate(hoje.getDate() - 30);
                const deEl = document.getElementById('pluggyDataDe');
                const ateEl = document.getElementById('pluggyDataAte');
                if (deEl && !deEl.value) deEl.value = trintaDias.toISOString().slice(0, 10);
                if (ateEl && !ateEl.value) ateEl.value = hoje.toISOString().slice(0, 10);
            }
        } else {
            card.classList.add('hidden');
        }
    } catch (_) {
        document.getElementById('cardOpenFinancePrivado')?.classList.add('hidden');
    }
}

function renderizarPreviewImportacao() {
    const wrap = document.getElementById('previewImportacaoWrap');
    const tbody = document.getElementById('tbodyPreviewImportacao');
    if (!wrap || !tbody) return;

    if (previewItensAtual.length === 0) {
        wrap.classList.add('hidden');
        tbody.innerHTML = '';
        return;
    }

    wrap.classList.remove('hidden');
    tbody.innerHTML = previewItensAtual.map((item, idx) => {
        const desabilitar = Boolean(item.jaImportado);
        const marcado = !desabilitar && !item.transferenciaInterna;
        const conciliavelHtml = !desabilitar && item.despesaConciliavelId
            ? `<label class="checkbox-inline" style="margin-top:4px;"><input type="checkbox" data-field="conciliar" checked><span>Dar baixa na pendente: <strong>${escapeHtml(item.despesaConciliavelDesc || '')}</strong></span></label>`
            : '';
        return `
        <tr data-idx="${idx}" class="${desabilitar || item.transferenciaInterna ? 'row-previa' : ''}">
            <td data-label="Importar">
                <input type="checkbox" data-field="selecionar" ${desabilitar ? 'disabled' : (marcado ? 'checked' : '')} aria-label="Selecionar ${escapeHtml(item.descricao)}">
            </td>
            <td data-label="Data">${escapeHtml(isoToBrDate(item.data))}</td>
            <td data-label="Descrição & Conciliação">
                <div class="desc-cell">
                    <strong>${escapeHtml(item.descricao)}</strong>
                    ${item.jaImportado ? '<small class="text-muted">Já importado anteriormente (será ignorado)</small>' : ''}
                    ${item.transferenciaInterna && !item.jaImportado ? '<span class="badge badge-parcela">Transferência própria (desmarcada para não duplicar)</span>' : ''}
                    ${conciliavelHtml}
                </div>
            </td>
            <td data-label="Tipo">
                <select class="planner-cell-control" data-field="tipo" ${desabilitar ? 'disabled' : ''}>
                    <option value="DESPESA" ${item.tipo === 'DESPESA' ? 'selected' : ''}>Despesa</option>
                    <option value="RECEITA" ${item.tipo === 'RECEITA' ? 'selected' : ''}>Receita</option>
                </select>
            </td>
            <td data-label="Categoria">
                <input class="planner-cell-control" type="text" data-field="categoria" list="listaCategorias" value="${escapeHtml(item.categoriaSugerida || 'Outros')}" ${desabilitar ? 'disabled' : ''}>
            </td>
            <td data-label="Valor" class="text-right tabular"><strong>${formatCurrency(item.valor)}</strong></td>
        </tr>
    `;
    }).join('');
}

function renderizarConexoesPluggy(conexoes) {
    const wrap = document.getElementById('pluggyConexoesWrap');
    if (!wrap) return;
    if (!Array.isArray(conexoes) || conexoes.length === 0) {
        wrap.classList.add('hidden');
        wrap.innerHTML = '';
        return;
    }

    wrap.classList.remove('hidden');
    wrap.innerHTML = conexoes.map(c => {
        const st = (c.status || 'DESCONHECIDO').toUpperCase();
        const badgeCls = st === 'UPDATED'
            ? 'badge-paga'
            : (st === 'UPDATING' ? 'badge-parcela' : 'badge-pendente');
        const detalhe = c.detalheErro
            ? `<small class="text-danger">${escapeHtml(c.detalheErro)}</small>`
            : `<small class="text-muted">${c.totalContas} conta(s) • ${c.totalInvestimentos} invest.${c.ultimoSync ? ` • Sync ${escapeHtml(c.ultimoSync)}` : ''}</small>`;
        return `
            <div class="pluggy-conn-card">
                <div class="pluggy-conn-head">
                    <strong>${escapeHtml(c.instituicao)}</strong>
                    <span class="badge ${badgeCls}">${escapeHtml(st)}</span>
                </div>
                ${detalhe}
            </div>
        `;
    }).join('');
}

function renderizarInvestimentosPluggy(investimentos) {
    pluggyInvestimentosCache = Array.isArray(investimentos) ? investimentos : [];
    const wrap = document.getElementById('pluggyInvestimentosWrap');
    const tbody = document.getElementById('tbodyPluggyInvestimentos');
    if (!wrap || !tbody) return;
    if (pluggyInvestimentosCache.length === 0) {
        wrap.classList.add('hidden');
        tbody.innerHTML = '';
        return;
    }

    const mostrarZerados = Boolean(document.getElementById('chkPluggyMostrarZerados')?.checked);
    const visiveis = mostrarZerados
        ? pluggyInvestimentosCache
        : pluggyInvestimentosCache.filter(inv => Math.abs(Number(inv.saldo || 0)) >= 0.01);

    wrap.classList.remove('hidden');
    if (visiveis.length === 0) {
        tbody.innerHTML = '<tr><td colspan="5" class="empty-state-sm">Todos os ativos exibidos estão com saldo R$ 0,00. Marque "Mostrar zerados" para visualizar.</td></tr>';
        return;
    }

    tbody.innerHTML = visiveis.map(inv => {
        const rentParts = [];
        if (inv.taxaAnual !== null && inv.taxaAnual !== undefined) rentParts.push(`${Number(inv.taxaAnual).toFixed(2)}% a.a.`);
        if (inv.rendimento !== null && inv.rendimento !== undefined) rentParts.push(formatCurrency(inv.rendimento));
        const rentTexto = rentParts.length > 0 ? rentParts.join(' • ') : '—';
        return `
            <tr>
                <td data-label="Ativo"><strong>${escapeHtml(inv.nome)}</strong></td>
                <td data-label="Instituição">${escapeHtml(inv.instituicao || '—')}</td>
                <td data-label="Tipo">${escapeHtml(inv.subtipo || inv.tipo || '—')}</td>
                <td data-label="Rentabilidade / Taxa" class="text-right tabular">${escapeHtml(rentTexto)}</td>
                <td data-label="Saldo Atual" class="text-right tabular text-healthy"><strong>${formatCurrency(inv.saldo)}</strong></td>
            </tr>
        `;
    }).join('');
}

function renderizarWebhooksPluggy(eventos) {
    const wrap = document.getElementById('pluggyWebhooksWrap');
    if (!wrap) return;
    if (!Array.isArray(eventos) || eventos.length === 0) {
        wrap.classList.add('hidden');
        wrap.innerHTML = '';
        return;
    }
    wrap.classList.remove('hidden');
    const chips = eventos.slice(0, 5).map(ev =>
        `<span class="badge badge-fixa">${escapeHtml(ev.evento)} • ${escapeHtml(ev.instituicao || 'Open Finance')} (${escapeHtml(ev.recebidoEm || '')})</span>`
    ).join('');
    wrap.innerHTML = `<strong>Alertas em tempo real:</strong> ${chips}`;
}
