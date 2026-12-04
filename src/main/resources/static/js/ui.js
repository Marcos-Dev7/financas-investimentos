export const ICON_SVG = {
    check: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>',
    clock: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>',
    alert: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>',
    eyeOff: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2.5 12C4.8 7.8 8.2 5.8 12 5.8c3.8 0 7.2 2 9.5 6.2-2.3 4.2-5.7 6.2-9.5 6.2-3.8 0-7.2-2-9.5-6.2Z"/><circle cx="12" cy="12" r="4.1"/><circle cx="12" cy="12" r="1.8" fill="currentColor" stroke="none"/><line x1="4" y1="4" x2="20" y2="20" stroke-width="2.2"/></svg>',
    eyeOpen: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2.5 12C4.8 7.8 8.2 5.8 12 5.8c3.8 0 7.2 2 9.5 6.2-2.3 4.2-5.7 6.2-9.5 6.2-3.8 0-7.2-2-9.5-6.2Z"/><circle cx="12" cy="12" r="4.1"/><circle cx="12" cy="12" r="1.8" fill="currentColor" stroke="none"/></svg>'
};

const CAT_COLORS = [
    'var(--cat-1)', 'var(--cat-2)', 'var(--cat-3)', 'var(--cat-4)',
    'var(--cat-5)', 'var(--cat-6)', 'var(--cat-7)', 'var(--cat-8)'
];

let ultimoElementoFocado = null;
let modalAtivoEl = null;
let resolverConfirmacao = null;

export function formatCurrency(valor) {
    const num = Number(valor || 0);
    return num.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
}

export function formatarValorInput(valor) {
    const num = Number(valor || 0);
    if (!Number.isFinite(num)) return '';
    return num.toLocaleString('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function parseValorMonetario(valorBruto) {
    if (typeof valorBruto === 'number') {
        return Number.isFinite(valorBruto) ? valorBruto : NaN;
    }
    let str = String(valorBruto ?? '').replace(/[R$\s\u00A0]/gi, '').trim();
    if (!str) return 0;

    const temPonto = str.includes('.');
    const temVirgula = str.includes(',');

    if (temPonto && temVirgula) {
        if (str.lastIndexOf(',') > str.lastIndexOf('.')) {
            str = str.replace(/\./g, '').replace(',', '.');
        } else {
            str = str.replace(/,/g, '');
        }
    } else if (temVirgula) {
        const qtdVirgulas = (str.match(/,/g) || []).length;
        str = qtdVirgulas > 1 ? str.replace(/,/g, '') : str.replace(',', '.');
    } else if (temPonto) {
        const qtdPontos = (str.match(/\./g) || []).length;
        if (qtdPontos > 1 || /^-?\d{1,3}\.\d{3}$/.test(str)) {
            str = str.replace(/\./g, '');
        }
    }

    if (!/^-?\d+(\.\d+)?$/.test(str)) {
        return NaN;
    }
    return Number(str);
}

export function brToIsoDate(brDate) {
    if (!brDate || !brDate.includes('/')) return brDate || '';
    const [d, m, y] = brDate.split('/');
    return `${y}-${m.padStart(2, '0')}-${d.padStart(2, '0')}`;
}

export function isoToBrDate(isoDate) {
    if (!isoDate || !isoDate.includes('-')) return isoDate || '';
    const [y, m, d] = isoDate.split('-');
    return `${d.padStart(2, '0')}/${m.padStart(2, '0')}/${y}`;
}

export function getInitials(nome) {
    if (!nome) return 'FF';
    const parts = nome.trim().split(/\s+/);
    if (parts.length === 1) return parts[0].substring(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export function escapeHtml(str) {
    return String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

export function showToast(message, type = 'success') {
    const container = document.getElementById('toastContainer');
    if (!container) return;
    const toast = document.createElement('div');
    const isError = type === 'error';
    toast.className = `toast ${type}`;
    toast.setAttribute('role', isError ? 'alert' : 'status');
    toast.setAttribute('aria-live', isError ? 'assertive' : 'polite');
    toast.setAttribute('aria-atomic', 'true');
    toast.textContent = message;
    container.appendChild(toast);
    setTimeout(() => toast.remove(), isError ? 7000 : 4500);
}

export function definirErroCampo(inputEl, mensagem = '') {
    if (!inputEl || !inputEl.id) return;
    const erroId = `${inputEl.id}Error`;
    let erroEl = document.getElementById(erroId);
    if (!erroEl) {
        erroEl = document.createElement('small');
        erroEl.id = erroId;
        erroEl.className = 'field-error-msg hidden';
        erroEl.setAttribute('role', 'alert');
        const anchorEl = inputEl.closest('.password-input-wrap') || inputEl;
        anchorEl.insertAdjacentElement('afterend', erroEl);
        inputEl.addEventListener('input', () => {
            if (inputEl.hasAttribute('aria-invalid')) {
                definirErroCampo(inputEl, '');
            }
        });
    }

    const descAtual = (inputEl.getAttribute('aria-describedby') || '')
        .split(/\s+/)
        .filter(id => id && id !== erroId);

    if (mensagem) {
        inputEl.setAttribute('aria-invalid', 'true');
        inputEl.setAttribute('aria-describedby', [...descAtual, erroId].join(' '));
        erroEl.textContent = `⚠ ${mensagem}`;
        erroEl.classList.remove('hidden');
        inputEl.focus();
    } else {
        inputEl.removeAttribute('aria-invalid');
        if (descAtual.length > 0) inputEl.setAttribute('aria-describedby', descAtual.join(' '));
        else inputEl.removeAttribute('aria-describedby');
        erroEl.textContent = '';
        erroEl.classList.add('hidden');
    }
}

export function renderizarStatusPill(el, status) {
    if (!el) return;
    const mapa = {
        POSITIVO: { cls: 'status-POSITIVO', icon: ICON_SVG.check, texto: 'POSITIVO' },
        LIMITE: { cls: 'status-LIMITE', icon: ICON_SVG.clock, texto: 'LIMITE' },
        DEFICIT: { cls: 'status-DEFICIT', icon: ICON_SVG.alert, texto: 'DÉFICIT' }
    };
    const cfg = mapa[status] || mapa.LIMITE;
    el.className = `status-pill ${cfg.cls}`;
    el.innerHTML = `${cfg.icon}<span>${cfg.texto}</span>`;
}

export function renderizarBadgePagamento(isPaga) {
    return isPaga
        ? `<span class="badge badge-paga">${ICON_SVG.check}<span>Paga</span></span>`
        : `<span class="badge badge-pendente">${ICON_SVG.clock}<span>Pendente</span></span>`;
}

export function renderizarBadgePrevia() {
    return `<span class="badge badge-previa">${ICON_SVG.clock}<span>Prévia Fixa</span></span>`;
}

const SAFE_DATA_IMAGE_RE = /^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$/;

export function renderizarAvatarElemento(initialsElId, imgElId, nome, fotoBase64) {
    const initialsEl = document.getElementById(initialsElId);
    const imgEl = document.getElementById(imgElId);
    if (!initialsEl || !imgEl) return;

    if (typeof fotoBase64 === 'string' && SAFE_DATA_IMAGE_RE.test(fotoBase64.trim())) {
        imgEl.src = fotoBase64.trim();
        imgEl.classList.remove('hidden');
        initialsEl.classList.add('hidden');
    } else {
        imgEl.src = '';
        imgEl.classList.add('hidden');
        initialsEl.textContent = getInitials(nome);
        initialsEl.classList.remove('hidden');
    }
}

export function renderizarBarrasCategorias(containerEl, itens, mensagemVazia) {
    if (!containerEl) return;
    if (!Array.isArray(itens) || itens.length === 0) {
        containerEl.innerHTML = `<div class="empty-state-sm">${mensagemVazia}</div>`;
        return;
    }

    const totaisPorCat = {};
    let somaTotal = 0;

    itens.forEach(d => {
        const cat = d.categoria || 'Outros';
        const val = Number(d.valor || 0);
        totaisPorCat[cat] = (totaisPorCat[cat] || 0) + val;
        somaTotal += val;
    });

    const ordenadas = Object.entries(totaisPorCat).sort((a, b) => b[1] - a[1]);

    containerEl.innerHTML = ordenadas.map(([cat, valor], idx) => {
        const pct = somaTotal > 0 ? Math.round((valor / somaTotal) * 100) : 0;
        const cor = CAT_COLORS[idx % CAT_COLORS.length];
        return `
            <div class="cat-bar-item">
                <div class="cat-bar-top">
                    <span class="cat-label-dot">
                        <span class="cat-dot" style="background-color: ${cor};" aria-hidden="true"></span>
                        <span>${escapeHtml(cat)}</span>
                    </span>
                    <span>${formatCurrency(valor)} (${pct}%)</span>
                </div>
                <div class="progress-wrap">
                    <div class="progress-bar" style="width: ${pct}%; background-color: ${cor};"></div>
                </div>
            </div>
        `;
    }).join('');
}

export function avaliarRegrasSenha(senha) {
    return {
        len: senha.length >= 8,
        upper: /[A-Z]/.test(senha),
        lower: /[a-z]/.test(senha),
        num: /[0-9]/.test(senha),
        spec: /[^A-Za-z0-9\s]/.test(senha)
    };
}

export function atualizarChecklistSenha(senha, containerId) {
    const regras = avaliarRegrasSenha(senha);
    const container = document.getElementById(containerId);
    if (!container) return false;
    Object.entries(regras).forEach(([key, ok]) => {
        const item = container.querySelector(`[data-rule="${key}"]`);
        if (item) item.classList.toggle('valid', ok);
    });
    return Object.values(regras).every(Boolean);
}

export function atualizarDicaConfirmacao(senha, confirmacao, hintId) {
    const hint = document.getElementById(hintId);
    if (!hint) return;
    if (!confirmacao) {
        hint.textContent = '';
        hint.className = 'match-hint';
        return;
    }
    if (senha === confirmacao) {
        hint.textContent = '✓ As senhas coincidem perfeitamente';
        hint.className = 'match-hint ok';
    } else {
        hint.textContent = '✗ As senhas não coincidem';
        hint.className = 'match-hint err';
    }
}

/* ==========================================
   MODAIS ACESSÍVEIS (FOCUS TRAP + ESC)
   ========================================== */
function obterFocaveis(container) {
    return Array.from(container.querySelectorAll(
        'button:not([disabled]), [href], input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'
    )).filter(el => el.offsetParent !== null);
}

export function abrirModalAcessivel(backdropEl, focoInicialEl = null) {
    if (!backdropEl) return;
    ultimoElementoFocado = document.activeElement;
    modalAtivoEl = backdropEl;
    backdropEl.classList.remove('hidden');

    requestAnimationFrame(() => {
        const alvo = focoInicialEl || obterFocaveis(backdropEl)[0];
        if (alvo) alvo.focus();
    });
}

export function fecharModalAcessivel(backdropEl) {
    if (!backdropEl || backdropEl.classList.contains('hidden')) return;
    backdropEl.classList.add('hidden');
    if (modalAtivoEl === backdropEl) modalAtivoEl = null;

    if (backdropEl.id === 'modalConfirmacao' && resolverConfirmacao) {
        const resolver = resolverConfirmacao;
        resolverConfirmacao = null;
        resolver(false);
    }

    if (ultimoElementoFocado && typeof ultimoElementoFocado.focus === 'function') {
        ultimoElementoFocado.focus();
        ultimoElementoFocado = null;
    }
}

export function confirmarAcaoDestrutiva(titulo, texto, rotuloBotao = 'Confirmar') {
    const backdrop = document.getElementById('modalConfirmacao');
    document.getElementById('modalConfirmacaoTitulo').textContent = titulo;
    document.getElementById('modalConfirmacaoTexto').textContent = texto;
    const btnConfirmar = document.getElementById('btnConfirmarAcaoDestrutiva');
    btnConfirmar.textContent = rotuloBotao;

    return new Promise((resolve) => {
        resolverConfirmacao = resolve;
        abrirModalAcessivel(backdrop, document.getElementById('btnCancelarConfirmacao'));
    });
}

export function prenderFocoNoContenedor(e, containerEl) {
    if (!containerEl || e.key !== 'Tab') return;
    const focaveis = obterFocaveis(containerEl);
    if (focaveis.length === 0) return;
    const primeiro = focaveis[0];
    const ultimo = focaveis[focaveis.length - 1];
    if (e.shiftKey && document.activeElement === primeiro) {
        e.preventDefault();
        ultimo.focus();
    } else if (!e.shiftKey && document.activeElement === ultimo) {
        e.preventDefault();
        primeiro.focus();
    }
}

let ultimoFocoSidebar = null;

export function inicializarModaisEConfirmacao() {
    const backdropConf = document.getElementById('modalConfirmacao');
    const cancelar = () => fecharModalAcessivel(backdropConf);

    document.getElementById('btnFecharConfirmacao')?.addEventListener('click', cancelar);
    document.getElementById('btnCancelarConfirmacao')?.addEventListener('click', cancelar);
    document.getElementById('btnConfirmarAcaoDestrutiva')?.addEventListener('click', () => {
        if (resolverConfirmacao) {
            const resolver = resolverConfirmacao;
            resolverConfirmacao = null;
            backdropConf.classList.add('hidden');
            modalAtivoEl = null;
            if (ultimoElementoFocado && typeof ultimoElementoFocado.focus === 'function') {
                ultimoElementoFocado.focus();
                ultimoElementoFocado = null;
            }
            resolver(true);
        }
    });

    document.addEventListener('keydown', (e) => {
        const sidebar = document.getElementById('appSidebar');
        const sidebarAberta = Boolean(sidebar?.classList.contains('is-open'));

        if (e.key === 'Escape') {
            if (modalAtivoEl) {
                e.preventDefault();
                fecharModalAcessivel(modalAtivoEl);
            } else if (sidebarAberta) {
                e.preventDefault();
                fecharSidebarMobile(true);
            }
            return;
        }
        if (e.key === 'Tab') {
            if (modalAtivoEl) {
                prenderFocoNoContenedor(e, modalAtivoEl);
            } else if (sidebarAberta) {
                prenderFocoNoContenedor(e, sidebar);
            }
        }
    });
}

/* ==========================================
   SIDEBAR MOBILE DRAWER
   ========================================== */
export function abrirSidebarMobile() {
    const sidebar = document.getElementById('appSidebar');
    const backdrop = document.getElementById('sidebarBackdrop');
    const btn = document.getElementById('btnOpenSidebar');
    if (!sidebar) return;
    ultimoFocoSidebar = document.activeElement;
    sidebar.classList.add('is-open');
    sidebar.setAttribute('role', 'dialog');
    sidebar.setAttribute('aria-modal', 'true');
    backdrop?.classList.remove('hidden');
    btn?.setAttribute('aria-expanded', 'true');
    requestAnimationFrame(() => {
        document.getElementById('btnCloseSidebar')?.focus();
    });
}

export function fecharSidebarMobile(restaurarFoco = false) {
    const sidebar = document.getElementById('appSidebar');
    const backdrop = document.getElementById('sidebarBackdrop');
    const btn = document.getElementById('btnOpenSidebar');
    const estavaAberta = Boolean(sidebar?.classList.contains('is-open'));
    if (sidebar) {
        sidebar.classList.remove('is-open');
        sidebar.removeAttribute('role');
        sidebar.removeAttribute('aria-modal');
    }
    backdrop?.classList.add('hidden');
    btn?.setAttribute('aria-expanded', 'false');
    if (restaurarFoco && estavaAberta && ultimoFocoSidebar && typeof ultimoFocoSidebar.focus === 'function') {
        ultimoFocoSidebar.focus();
    }
    ultimoFocoSidebar = null;
}

export function inicializarBotoesMostrarSenha() {
    document.querySelectorAll('input[type="password"]').forEach(input => {
        if (input.closest('.password-input-wrap')) return;
        const parent = input.parentNode;
        if (!parent) return;

        const wrap = document.createElement('div');
        wrap.className = 'password-input-wrap';
        parent.insertBefore(wrap, input);
        wrap.appendChild(input);

        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'btn-toggle-password';
        btn.setAttribute('aria-label', 'Mostrar senha');
        btn.setAttribute('aria-pressed', 'false');
        btn.title = 'Mostrar senha';
        btn.innerHTML = ICON_SVG.eyeOff;
        wrap.appendChild(btn);

        const sincronizarEstado = (visivel) => {
            input.type = visivel ? 'text' : 'password';
            btn.setAttribute('aria-pressed', String(visivel));
            btn.setAttribute('aria-label', visivel ? 'Ocultar senha' : 'Mostrar senha');
            btn.title = visivel ? 'Ocultar senha' : 'Mostrar senha';
            btn.classList.toggle('is-visible', visivel);
            btn.innerHTML = visivel ? ICON_SVG.eyeOpen : ICON_SVG.eyeOff;
        };

        btn.addEventListener('click', () => {
            const mostrar = input.type === 'password';
            sincronizarEstado(mostrar);
            input.focus({ preventScroll: true });
        });

        input.form?.addEventListener('reset', () => {
            sincronizarEstado(false);
        });
    });
}
