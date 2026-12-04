import {
    COOKIE_CONSENT_NAME,
    MESES,
    MESES_LABEL,
    STORAGE_KEEP_LOGGED_KEY,
    STORAGE_TOKEN_KEY,
    STORAGE_USER_KEY,
    alternarTema,
    inicializarTema,
    obterConsentimentoCookies,
    resetarEstadoSessao,
    salvarSessao,
    setCookie,
    sincronizarUsuarioEmStorage,
    state
} from './state.js?v=5.5';
import { apiFetch, registrarHandlerSessaoExpirada } from './api.js?v=5.5';
import {
    ICON_SVG,
    abrirModalAcessivel,
    abrirSidebarMobile,
    atualizarChecklistSenha,
    atualizarDicaConfirmacao,
    brToIsoDate,
    confirmarAcaoDestrutiva,
    definirErroCampo,
    escapeHtml,
    fecharModalAcessivel,
    fecharSidebarMobile,
    formatarValorInput,
    formatCurrency,
    inicializarBotoesMostrarSenha,
    inicializarModaisEConfirmacao,
    isoToBrDate,
    parseValorMonetario,
    prenderFocoNoContenedor,
    renderizarAvatarElemento,
    renderizarBadgePagamento,
    renderizarBadgePrevia,
    renderizarBarrasCategorias,
    renderizarStatusPill,
    showToast
} from './ui.js?v=5.5';
import {
    animarValorMoeda,
    dispararClickSpark,
    inicializarDotGrid,
    inicializarEntradaHero,
    inicializarSpotlightCards
} from './reactbits.js?v=5.5';
import { carregarPlanejador, inicializarPlanejador } from './planejador.js?v=5.5';
import { carregarInvestimentos, inicializarInvestimentos } from './investimentos.js?v=5.5';

/* ==========================================
   NAVEGAÇÃO, SESSÃO E AUTH VIEWS
   ========================================== */
function sincronizarBarraInferiorMobile() {
    const invBtn = document.getElementById('mobileNavInvestimentosBtn');
    const famBtn = document.getElementById('mobileNavFamiliaBtn');
    const accBtn = document.getElementById('mobileNavAccountBtn');
    const ambasVisiveis = invBtn && famBtn
        && !invBtn.classList.contains('hidden')
        && !famBtn.classList.contains('hidden');
    accBtn?.classList.toggle('hidden', Boolean(ambasVisiveis));
}

function atualizarDadosUsuarioNaTela() {
    if (!state.user) return;
    document.getElementById('userNameDisplay').textContent = state.user.nome;
    document.getElementById('userEmailDisplay').textContent = state.user.email;

    renderizarAvatarElemento('userAvatarInitials', 'userAvatarImg', state.user.nome, state.user.fotoPerfil);
    renderizarAvatarElemento('perfilAvatarLg', 'perfilAvatarImgLg', state.user.nome, state.user.fotoPerfil);

    document.getElementById('btnRemoverFoto')?.classList.toggle('hidden', !state.user.fotoPerfil);

    document.getElementById('perfilNomeHeader').textContent = state.user.nome;
    document.getElementById('perfilEmailHeader').textContent = state.user.email;
    document.getElementById('perfilInputEmail').value = state.user.email;
    document.getElementById('perfilInputNome').value = state.user.nome;

    const telInput = document.getElementById('perfilInputTelefone');
    if (telInput) telInput.value = state.user.telefone || '';
    const emailRecInput = document.getElementById('perfilInputEmailRecuperacao');
    if (emailRecInput) emailRecInput.value = state.user.emailRecuperacao || '';

    const badge2Fa = document.getElementById('badgeStatus2Fa');
    const overviewBadge2Fa = document.getElementById('overviewBadge2Fa');
    const btnDesativar2Fa = document.getElementById('btnDesativar2Fa');
    const ativo2Fa = Boolean(state.user.doisFatoresAtivo);
    const tipo2Fa = state.user.tipoDoisFatores === 'APP' ? 'App Autenticador' : 'E-mail';
    if (badge2Fa) {
        badge2Fa.textContent = ativo2Fa ? `Ativo (${tipo2Fa})` : 'Desativado';
        badge2Fa.className = `badge ${ativo2Fa ? 'badge-paga' : 'badge-pendente'}`;
    }
    if (overviewBadge2Fa) {
        overviewBadge2Fa.textContent = ativo2Fa ? `2FA Ativo (${tipo2Fa})` : '2FA Desativado';
        overviewBadge2Fa.className = `badge ${ativo2Fa ? 'badge-paga' : 'badge-pendente'}`;
    }
    if (btnDesativar2Fa) {
        btnDesativar2Fa.classList.toggle('hidden', !ativo2Fa);
    }

    const isPro = String(state.user.plano || 'FREE').toUpperCase() === 'PRO';
    document.getElementById('sidebarBadgePro')?.classList.toggle('hidden', !isPro);
    document.getElementById('perfilBadgePro')?.classList.toggle('hidden', !isPro);
    document.getElementById('navInvestimentosBtn')?.classList.toggle('hidden', !isPro);
    document.getElementById('mobileNavInvestimentosBtn')?.classList.toggle('hidden', !isPro);
    sincronizarBarraInferiorMobile();
}

function alternarSubmenuConta(expandir) {
    const submenu = document.getElementById('navAccountSubmenu');
    const navAccountBtn = document.getElementById('navAccountBtn');
    const abrir = expandir !== undefined ? Boolean(expandir) : Boolean(submenu?.classList.contains('hidden'));
    submenu?.classList.toggle('hidden', !abrir);
    navAccountBtn?.setAttribute('aria-expanded', String(abrir));
}

function selecionarSubAbaConta(subAba = 'conta', focarBotao = false) {
    const abasValidas = ['conta', 'dados', 'seguranca', 'familia'];
    const alvo = abasValidas.includes(subAba) ? subAba : 'conta';
    state.subAbaConta = alvo;

    const botoesMobile = document.querySelectorAll('#accountTabsList [role="tab"]');
    botoesMobile.forEach(btn => {
        const ativa = btn.dataset.accountTab === alvo;
        btn.classList.toggle('active', ativa);
        btn.setAttribute('aria-selected', String(ativa));
        btn.setAttribute('tabindex', ativa ? '0' : '-1');
        if (ativa && focarBotao) btn.focus();
    });

    const botoesSidebar = document.querySelectorAll('#navAccountSubmenu [data-account-tab]');
    botoesSidebar.forEach(btn => {
        const ativa = btn.dataset.accountTab === alvo;
        btn.classList.toggle('active', ativa);
        if (ativa) btn.setAttribute('aria-current', 'page');
        else btn.removeAttribute('aria-current');
    });

    const mapaPaineis = {
        conta: 'accPanelConta',
        dados: 'accPanelDados',
        seguranca: 'accPanelSeguranca',
        familia: 'accPanelFamilia'
    };

    const titulosSubAba = {
        conta: 'Minha Conta e Configurações',
        dados: 'Dados Cadastrais',
        seguranca: 'Segurança da Conta',
        familia: 'Configurações da Família'
    };

    Object.entries(mapaPaineis).forEach(([chave, idPainel]) => {
        const painelEl = document.getElementById(idPainel);
        if (!painelEl) return;
        if (chave === alvo) {
            painelEl.classList.remove('hidden', 'view-active-settle');
            void painelEl.offsetWidth;
            painelEl.classList.add('view-active-settle');
        } else {
            painelEl.classList.add('hidden');
        }
    });

    if (state.abaAtiva === 'account') {
        const topbarTitle = document.getElementById('topbarPageTitle');
        const titulo = titulosSubAba[alvo] || 'Minha Conta e Configurações';
        if (topbarTitle) topbarTitle.textContent = titulo;
        document.title = `${titulo} | FinancialFamily`;
    }
}

function navegarPara(aba, subAbaConta = null) {
    state.abaAtiva = aba;
    fecharSidebarMobile();

    const dashboardView = document.getElementById('dashboardView');
    const plannerView = document.getElementById('plannerView');
    const investmentsView = document.getElementById('investmentsView');
    const familiaView = document.getElementById('familiaView');
    const accountView = document.getElementById('accountView');
    const navDashboardBtn = document.getElementById('navDashboardBtn');
    const navPlannerBtn = document.getElementById('navPlannerBtn');
    const navInvestimentosBtn = document.getElementById('navInvestimentosBtn');
    const navFamiliaBtn = document.getElementById('navFamiliaBtn');
    const navAccountBtn = document.getElementById('navAccountBtn');
    const mobileNavDashboardBtn = document.getElementById('mobileNavDashboardBtn');
    const mobileNavPlannerBtn = document.getElementById('mobileNavPlannerBtn');
    const mobileNavInvestimentosBtn = document.getElementById('mobileNavInvestimentosBtn');
    const mobileNavFamiliaBtn = document.getElementById('mobileNavFamiliaBtn');
    const mobileNavAccountBtn = document.getElementById('mobileNavAccountBtn');
    const mobileTopAccountBtn = document.getElementById('mobileTopAccountBtn');
    const monthSelectorBar = document.getElementById('monthSelectorBar');
    const topbarTitle = document.getElementById('topbarPageTitle');

    dashboardView.classList.add('hidden');
    plannerView?.classList.add('hidden');
    investmentsView?.classList.add('hidden');
    familiaView?.classList.add('hidden');
    accountView.classList.add('hidden');

    [navDashboardBtn, navPlannerBtn, navInvestimentosBtn, navFamiliaBtn, navAccountBtn, mobileNavDashboardBtn, mobileNavPlannerBtn, mobileNavInvestimentosBtn, mobileNavFamiliaBtn, mobileNavAccountBtn, mobileTopAccountBtn].forEach(btn => {
        if (!btn) return;
        btn.classList.remove('active');
        btn.removeAttribute('aria-current');
    });

    const ativarView = (viewEl) => {
        if (!viewEl) return;
        viewEl.classList.remove('hidden', 'view-active-settle');
        void viewEl.offsetWidth;
        viewEl.classList.add('view-active-settle');
    };

    if (aba === 'account') {
        ativarView(accountView);
        alternarSubmenuConta(true);
        selecionarSubAbaConta(subAbaConta || state.subAbaConta || 'conta');
        navAccountBtn.classList.add('active');
        navAccountBtn.setAttribute('aria-current', 'page');
        mobileNavAccountBtn?.classList.add('active');
        mobileNavAccountBtn?.setAttribute('aria-current', 'page');
        mobileTopAccountBtn?.classList.add('active');
        mobileTopAccountBtn?.setAttribute('aria-current', 'page');
        monthSelectorBar.classList.add('hidden');
        atualizarDadosUsuarioNaTela();
        document.getElementById('statTotalDespesas').textContent = String(state.totalDespesasCount || state.despesas.length);
        document.getElementById('statTotalSaldos').textContent = String(state.saldos.length);
        carregarModuloFamilia();
    } else if (aba === 'investments' && investmentsView && state.user?.plano === 'PRO') {
        alternarSubmenuConta(false);
        ativarView(investmentsView);
        navInvestimentosBtn?.classList.add('active');
        navInvestimentosBtn?.setAttribute('aria-current', 'page');
        mobileNavInvestimentosBtn?.classList.add('active');
        mobileNavInvestimentosBtn?.setAttribute('aria-current', 'page');
        monthSelectorBar.classList.add('hidden');
        if (topbarTitle) topbarTitle.textContent = 'Investimentos & Mercado (PRO)';
        document.title = 'Investimentos | FinancialFamily';
        carregarInvestimentos();
    } else if (aba === 'planner' && plannerView) {
        alternarSubmenuConta(false);
        ativarView(plannerView);
        navPlannerBtn?.classList.add('active');
        navPlannerBtn?.setAttribute('aria-current', 'page');
        mobileNavPlannerBtn?.classList.add('active');
        mobileNavPlannerBtn?.setAttribute('aria-current', 'page');
        monthSelectorBar.classList.remove('hidden');
        if (topbarTitle) topbarTitle.textContent = 'Planejador Financeiro';
        document.title = 'Planejador Financeiro | FinancialFamily';
        carregarPlanejador();
    } else if (aba === 'familia' && navFamiliaBtn && !navFamiliaBtn.classList.contains('hidden')) {
        alternarSubmenuConta(false);
        ativarView(familiaView);
        navFamiliaBtn.classList.add('active');
        navFamiliaBtn.setAttribute('aria-current', 'page');
        mobileNavFamiliaBtn?.classList.add('active');
        mobileNavFamiliaBtn?.setAttribute('aria-current', 'page');
        monthSelectorBar.classList.remove('hidden');
        if (topbarTitle) topbarTitle.textContent = 'Visão Consolidada da Família';
        document.title = 'Visão Consolidada da Família | FinancialFamily';
        carregarModuloFamilia();
    } else {
        state.abaAtiva = 'dashboard';
        alternarSubmenuConta(false);
        ativarView(dashboardView);
        navDashboardBtn.classList.add('active');
        navDashboardBtn.setAttribute('aria-current', 'page');
        mobileNavDashboardBtn?.classList.add('active');
        mobileNavDashboardBtn?.setAttribute('aria-current', 'page');
        monthSelectorBar.classList.remove('hidden');
        if (topbarTitle) topbarTitle.textContent = 'Painel Financeiro';
        document.title = 'Painel Financeiro | FinancialFamily';
    }
}

let ultimoFocoSheetAuth = null;

function abrirSheetAuthMobile(modo = 'login') {
    ultimoFocoSheetAuth = document.activeElement;
    mostrarTelaAuth(modo);
    const authScreen = document.getElementById('authScreen');
    const authHero = document.getElementById('authHero');
    const authCardDialog = document.getElementById('authCardDialog');
    authScreen?.classList.add('is-mobile-auth-open');
    if (window.innerWidth <= 1024) {
        if (authHero) authHero.inert = true;
        if (authCardDialog) {
            authCardDialog.setAttribute('role', 'dialog');
            authCardDialog.setAttribute('aria-modal', 'true');
            authCardDialog.setAttribute('aria-label', 'Acesso à conta');
        }
        document.body.style.overflow = 'hidden';
        requestAnimationFrame(() => {
            const targetInput = modo === 'register'
                ? document.getElementById('regNome')
                : document.getElementById('loginEmail');
            targetInput?.focus();
        });
    }
}

function fecharSheetAuthMobile(restaurarFoco = false) {
    const authScreen = document.getElementById('authScreen');
    const authHero = document.getElementById('authHero');
    const authCardDialog = document.getElementById('authCardDialog');
    const estavaAberto = Boolean(authScreen?.classList.contains('is-mobile-auth-open'));
    authScreen?.classList.remove('is-mobile-auth-open');
    if (authHero) authHero.inert = false;
    if (authCardDialog) {
        authCardDialog.removeAttribute('role');
        authCardDialog.removeAttribute('aria-modal');
        authCardDialog.removeAttribute('aria-label');
    }
    document.body.style.overflow = '';
    if (restaurarFoco && estavaAberto && ultimoFocoSheetAuth && typeof ultimoFocoSheetAuth.focus === 'function') {
        ultimoFocoSheetAuth.focus();
    }
    ultimoFocoSheetAuth = null;
}

function mostrarTelaAuth(modo = 'login', emailVerificacao = '') {
    const authScreen = document.getElementById('authScreen');
    authScreen.classList.remove('hidden');
    document.getElementById('appScreen').classList.add('hidden');

    const titulosAuth = {
        login: 'Entrar | FinancialFamily',
        register: 'Criar Conta | FinancialFamily',
        verify: 'Confirmar E-mail | FinancialFamily',
        '2fa': 'Verificação em 2 Fatores | FinancialFamily',
        forgot: 'Recuperar Senha | FinancialFamily',
        reset: 'Redefinir Senha | FinancialFamily'
    };
    document.title = titulosAuth[modo] || 'FinancialFamily | Gestão Financeira Familiar';

    if (['verify', '2fa', 'forgot', 'reset'].includes(modo)) {
        authScreen.classList.add('is-mobile-auth-open');
        if (window.innerWidth <= 1024) {
            const authHero = document.getElementById('authHero');
            const authCardDialog = document.getElementById('authCardDialog');
            if (authHero) authHero.inert = true;
            if (authCardDialog) {
                authCardDialog.setAttribute('role', 'dialog');
                authCardDialog.setAttribute('aria-modal', 'true');
                authCardDialog.setAttribute('aria-label', 'Acesso à conta');
            }
        }
    }

    const tabsWrap = document.getElementById('authTabsWrap');
    const tabLoginBtn = document.getElementById('tabLoginBtn');
    const tabRegisterBtn = document.getElementById('tabRegisterBtn');
    const forms = [
        'formLogin', 'formRegister', 'formVerifyEmail',
        'formVerificar2Fa', 'formEsqueciSenha', 'formRedefinirSenha'
    ];
    forms.forEach(id => document.getElementById(id)?.classList.add('hidden'));

    if (modo === 'verify') {
        tabsWrap.classList.add('hidden');
        document.getElementById('formVerifyEmail').classList.remove('hidden');
        state.pendingVerifyEmail = emailVerificacao;
        document.getElementById('verifyEmailTarget').textContent = emailVerificacao;
        document.getElementById('inputCodigoVerificacao').value = '';
    } else if (modo === '2fa') {
        tabsWrap.classList.add('hidden');
        document.getElementById('formVerificar2Fa')?.classList.remove('hidden');
        const input2Fa = document.getElementById('inputCodigo2Fa');
        if (input2Fa) {
            input2Fa.value = '';
            input2Fa.focus();
        }
    } else if (modo === 'forgot') {
        tabsWrap.classList.add('hidden');
        document.getElementById('formEsqueciSenha')?.classList.remove('hidden');
    } else if (modo === 'reset') {
        tabsWrap.classList.add('hidden');
        document.getElementById('formRedefinirSenha')?.classList.remove('hidden');
    } else if (modo === 'register') {
        tabsWrap.classList.remove('hidden');
        tabsWrap.dataset.activeTab = 'register';
        tabRegisterBtn.classList.add('active');
        tabRegisterBtn.setAttribute('aria-selected', 'true');
        tabRegisterBtn.setAttribute('tabindex', '0');
        tabLoginBtn.classList.remove('active');
        tabLoginBtn.setAttribute('aria-selected', 'false');
        tabLoginBtn.setAttribute('tabindex', '-1');
        document.getElementById('formRegister').classList.remove('hidden');
    } else {
        tabsWrap.classList.remove('hidden');
        tabsWrap.dataset.activeTab = 'login';
        tabLoginBtn.classList.add('active');
        tabLoginBtn.setAttribute('aria-selected', 'true');
        tabLoginBtn.setAttribute('tabindex', '0');
        tabRegisterBtn.classList.remove('active');
        tabRegisterBtn.setAttribute('aria-selected', 'false');
        tabRegisterBtn.setAttribute('tabindex', '-1');
        document.getElementById('formLogin').classList.remove('hidden');
    }
}

function obterChaveOnboarding() {
    const idOuEmail = state.user?.id || state.user?.email || 'padrao';
    return `ff_onboarding_dismissed_${idOuEmail}`;
}

function abrirGuiaBoasVindas(forcar = false) {
    const modal = document.getElementById('modalGuiaBoasVindas');
    if (!modal) return;
    const chk = document.getElementById('chkNaoMostrarGuiaNovamente');
    if (chk) {
        chk.checked = !forcar && localStorage.getItem(obterChaveOnboarding()) === '1';
    }
    abrirModalAcessivel(modal, document.getElementById('btnConcluirGuiaBoasVindas'));
}

function fecharGuiaBoasVindas() {
    const chk = document.getElementById('chkNaoMostrarGuiaNovamente');
    if (chk?.checked) {
        localStorage.setItem(obterChaveOnboarding(), '1');
    } else if (chk) {
        localStorage.removeItem(obterChaveOnboarding());
    }
    fecharModalAcessivel(document.getElementById('modalGuiaBoasVindas'));
}

function mostrarTelaApp() {
    fecharSheetAuthMobile();
    document.getElementById('authScreen').classList.add('hidden');
    document.getElementById('appScreen').classList.remove('hidden');
    navegarPara('dashboard');
    atualizarDadosUsuarioNaTela();
    carregarStatusMensageria();
    verificarBannerInstalacaoIphone();
    if (localStorage.getItem(obterChaveOnboarding()) !== '1') {
        abrirGuiaBoasVindas(false);
    }
}

function verificarBannerInstalacaoIphone() {
    const banner = document.getElementById('iosInstallBanner');
    if (!banner) return;
    const isIos = /iphone|ipad|ipod/i.test(navigator.userAgent || '');
    const isStandalone = window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
    const jaDispensou = localStorage.getItem('ff_ios_install_dismissed') === '1';
    if (isIos && !isStandalone && !jaDispensou) {
        banner.classList.remove('hidden');
    }
}

async function carregarStatusMensageria() {
    const badge = document.getElementById('badgeStatusMensageria');
    if (!badge || !state.token) return;
    try {
        const st = await apiFetch('/mensageria/status');
        if (!st) return;
        const btnTestar = document.getElementById('btnTestarTelegram');
        const btnDesv = document.getElementById('btnDesvincularTelegram');
        const boxCod = document.getElementById('boxCodigoTelegram');
        const handleEl = document.getElementById('telegramBotHandle');
        const codEl = document.getElementById('codigoVinculoTelegram');

        if (!st.telegramHabilitadoServidor) {
            badge.textContent = 'Pendente no Servidor';
            badge.className = 'badge badge-parcela';
        } else if (st.vinculado) {
            badge.textContent = 'Conectado (Telegram)';
            badge.className = 'badge badge-paga';
        } else {
            badge.textContent = 'Não vinculado';
            badge.className = 'badge badge-pendente';
        }

        btnTestar?.classList.toggle('hidden', !st.vinculado);
        btnDesv?.classList.toggle('hidden', !st.vinculado);

        if (st.codigoVinculacao && !st.vinculado) {
            if (handleEl) handleEl.textContent = st.botUsername ? `@${st.botUsername.replace(/^@/, '')}` : 'seu bot';
            if (codEl) codEl.textContent = `/vincular ${st.codigoVinculacao}`;
            boxCod?.classList.remove('hidden');
        } else {
            boxCod?.classList.add('hidden');
        }
    } catch (_) {}
}

function limparSessao() {
    resetarEstadoSessao();
    document.getElementById('navFamiliaBtn')?.classList.add('hidden');
    document.getElementById('mobileNavFamiliaBtn')?.classList.add('hidden');
    document.getElementById('navInvestimentosBtn')?.classList.add('hidden');
    document.getElementById('mobileNavInvestimentosBtn')?.classList.add('hidden');
    document.getElementById('sidebarBadgePro')?.classList.add('hidden');
    document.getElementById('perfilBadgePro')?.classList.add('hidden');
    sincronizarBarraInferiorMobile();
    fecharSidebarMobile();
    fecharSheetAuthMobile();
    mostrarTelaAuth('login');
}

registrarHandlerSessaoExpirada(limparSessao);

/* ==========================================
   PAINEL FINANCEIRO (RESUMO, DESPESAS, SALDOS)
   ========================================== */
function renderizarResumo(resumo) {
    if (!resumo) return;
    state.resumo = resumo;

    const receita = Number(resumo.receitaTotal || 0);
    const pagas = Number(resumo.despesasPagas || 0);
    const brutas = Number(resumo.despesasBrutas || 0);
    const faltaPagar = Math.max(0, brutas - pagas);
    const saldoPrevisto = Number(resumo.saldoDisponivel || 0);
    const caixaAtual = resumo.saldoCaixaAtual !== undefined ? Number(resumo.saldoCaixaAtual) : (receita - pagas);

    animarValorMoeda(document.getElementById('kpiReceitaTotal'), receita, formatCurrency);
    animarValorMoeda(document.getElementById('kpiDespesasPagas'), pagas, formatCurrency);
    document.getElementById('kpiFaltaPagar').textContent = `Pendente no mês: ${formatCurrency(faltaPagar)}`;
    animarValorMoeda(document.getElementById('kpiDespesasBrutas'), brutas, formatCurrency);

    const elSaldo = document.getElementById('kpiSaldoDisponivel');
    animarValorMoeda(elSaldo, saldoPrevisto, formatCurrency);
    elSaldo.classList.remove('text-danger', 'text-healthy');
    if (saldoPrevisto < 0) elSaldo.classList.add('text-danger');
    else if (saldoPrevisto > 0) elSaldo.classList.add('text-healthy');

    document.getElementById('kpiSaldoSubtexto').textContent = `Em caixa hoje (sem baixas): ${formatCurrency(caixaAtual)}`;
    renderizarStatusPill(document.getElementById('badgeStatusFinanceiro'), resumo.status);

    const pctQuitado = brutas > 0 ? Math.min(100, Math.round((pagas / brutas) * 100)) : 0;
    const previasFixas = Number(resumo.despesasPreviasFixas || 0);
    const elProgressPagas = document.getElementById('progressPagas');
    elProgressPagas.style.width = `${pctQuitado}%`;
    elProgressPagas.parentElement?.setAttribute('aria-valuenow', String(pctQuitado));
    document.getElementById('kpiProgressoTexto').textContent = previasFixas > 0
        ? `${pctQuitado}% quitadas • inclui ${formatCurrency(previasFixas)} de prévia fixa (virada dia 1)`
        : `${pctQuitado}% das despesas do mês quitadas`;

    const pctComprometido = receita > 0 ? Math.min(100, Math.round((brutas / receita) * 100)) : (brutas > 0 ? 100 : 0);
    const lblComp = document.getElementById('lblComprometimento');
    const lblGauge = document.getElementById('lblGaugePct');
    const gaugeCircle = document.getElementById('gaugeComprometimento');
    const barComp = document.getElementById('barComprometimento');
    const txtRec = document.getElementById('txtSaudeRecomendacao');

    lblComp.textContent = `${pctComprometido}%`;
    if (lblGauge) lblGauge.textContent = `${pctComprometido}%`;
    if (gaugeCircle) {
        const circ = 263.89;
        gaugeCircle.style.strokeDashoffset = String(circ - (circ * pctComprometido) / 100);
        gaugeCircle.classList.remove('is-warning', 'is-danger');
    }
    barComp.style.width = `${pctComprometido}%`;
    barComp.parentElement?.setAttribute('aria-valuenow', String(pctComprometido));
    barComp.classList.remove('progress-bar--warning', 'progress-bar--danger');
    lblComp.classList.remove('text-healthy', 'text-warning', 'text-danger');
    txtRec.classList.remove('text-healthy', 'text-warning', 'text-danger');

    if (receita === 0 && brutas === 0) {
        txtRec.textContent = 'Cadastre receitas e despesas do mês para acompanhar a saúde do orçamento.';
    } else if (pctComprometido <= 70) {
        lblComp.classList.add('text-healthy');
        txtRec.textContent = 'Mais de 30% da renda está livre para reserva ou investimentos.';
    } else if (pctComprometido <= 90) {
        barComp.classList.add('progress-bar--warning');
        gaugeCircle?.classList.add('is-warning');
        lblComp.classList.add('text-warning');
        txtRec.classList.add('text-warning');
        txtRec.textContent = 'Atenção: as despesas previstas consomem boa parte da renda mensal.';
    } else {
        barComp.classList.add('progress-bar--danger');
        gaugeCircle?.classList.add('is-danger');
        lblComp.classList.add('text-danger');
        txtRec.classList.add('text-danger');
        txtRec.textContent = 'Alerta crítico: as despesas previstas atingiram ou superaram a receita do mês.';
    }
}

async function carregarResumoMes() {
    try {
        const resumo = await apiFetch(`/calculos/sobra/${state.mesAtual}?ano=${state.anoAtual}`);
        renderizarResumo(resumo);
    } catch (err) {
        console.error('Erro ao carregar resumo:', err);
    }
}

async function carregarDespesas() {
    try {
        const [pageData, previasData] = await Promise.all([
            apiFetch(`/despesas?mes=${state.mesAtual}&ano=${state.anoAtual}&page=${state.page}&size=${state.size}&sort=dataVencimento,asc`),
            apiFetch(`/despesas/previas?mes=${state.mesAtual}&ano=${state.anoAtual}`).catch(() => [])
        ]);
        state.despesas = pageData?.content || [];
        state.despesasPrevias = Array.isArray(previasData) ? previasData : [];
        state.totalPages = Math.max(1, pageData?.totalPages || 1);
        state.totalDespesasCount = pageData?.totalElements ?? state.despesas.length;
        renderizarDespesas();
        const despesasMes = [
            ...state.despesas.filter(d => (d.mes || '').toLowerCase() === state.mesAtual && (!d.ano || Number(d.ano) === Number(state.anoAtual))),
            ...state.despesasPrevias
        ];
        renderizarBarrasCategorias(
            document.getElementById('categoryBreakdown'),
            despesasMes,
            `Nenhuma despesa em <strong>${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}</strong> para exibir por categoria.`
        );
    } catch (err) {
        state.despesasPrevias = [];
        document.getElementById('tbodyDespesas').innerHTML = `
            <tr><td colspan="7" class="empty-state">Não foi possível carregar as despesas (${escapeHtml(err.message)}).</td></tr>
        `;
    }
}

function renderizarDespesas() {
    const tbody = document.getElementById('tbodyDespesas');
    const termo = state.buscaDespesa.trim().toLowerCase();

    const bannerPrevia = document.getElementById('bannerPreviaFixas');
    const txtBannerPrevia = document.getElementById('txtBannerPreviaFixas');
    const btnBannerOrigem = document.getElementById('btnIrMesAtualPrevia');
    if (bannerPrevia && txtBannerPrevia) {
        if (state.despesasPrevias.length > 0) {
            const totalPrevia = state.despesasPrevias.reduce((acc, d) => acc + Number(d.valor || 0), 0);
            const primeiraOrigem = (state.despesasPrevias[0]?.mesOrigem || MESES[new Date().getMonth()]).toLowerCase();
            if (btnBannerOrigem) {
                btnBannerOrigem.dataset.mes = primeiraOrigem;
                btnBannerOrigem.textContent = `Gerenciar em ${MESES_LABEL[primeiraOrigem] || 'origem'}`;
            }
            txtBannerPrevia.innerHTML = `<strong>${state.despesasPrevias.length} ${state.despesasPrevias.length === 1 ? 'despesa fixa prevista' : 'despesas fixas previstas'} (${formatCurrency(totalPrevia)})</strong> aguardando a confirmação automática da virada do mês (dia 1º). Já incluídas no cálculo previsto de ${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}.`;
            bannerPrevia.classList.remove('hidden');
        } else {
            bannerPrevia.classList.add('hidden');
        }
    }

    const baseCombinada = state.filtroDespesa === 'pagas'
        ? state.despesas
        : [...state.despesas, ...state.despesasPrevias];

    const filtradas = baseCombinada.filter(d => {
        const isPrevia = Boolean(d.isPrevia);
        const mesItem = (d.mes || '').toLowerCase();
        const anoOk = !d.ano || Number(d.ano) === Number(state.anoAtual);
        if (state.filtroDespesa === 'mes' && (mesItem !== state.mesAtual || !anoOk)) return false;
        if (state.filtroDespesa === 'pendentes' && (mesItem !== state.mesAtual || !anoOk || d.isPaga)) return false;
        if (state.filtroDespesa === 'pagas' && (isPrevia || mesItem !== state.mesAtual || !anoOk || !d.isPaga)) return false;

        if (termo) {
            const desc = (d.descricao || '').toLowerCase();
            const cat = (d.categoria || '').toLowerCase();
            if (!desc.includes(termo) && !cat.includes(termo)) return false;
        }
        return true;
    });

    if (filtradas.length === 0) {
        tbody.innerHTML = `
            <tr>
                <td colspan="7" class="empty-state">
                    Nenhuma despesa encontrada em <strong>${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}</strong> com os filtros atuais.
                </td>
            </tr>
        `;
    } else {
        tbody.innerHTML = filtradas.map(d => {
            const isPrevia = Boolean(d.isPrevia);
            const origemKey = (d.mesOrigem || MESES[new Date().getMonth()]).toLowerCase();
            const origemLabel = MESES_LABEL[origemKey] || origemKey;
            const anoItem = d.ano || state.anoAtual;
            const tipoBadge = d.isFixa
                ? '<span class="badge badge-fixa">Fixa</span>'
                : (d.totalParcelas > 1
                    ? `<span class="badge badge-parcela">Parcela ${d.parcelaAtual}/${d.totalParcelas}</span>`
                    : '<span class="income-meta">Variável</span>');
            return `
            <tr class="${isPrevia ? 'row-previa' : ''}">
                <td data-label="Status">${isPrevia ? renderizarBadgePrevia() : renderizarBadgePagamento(d.isPaga)}</td>
                <td data-label="Descrição">
                    <div class="desc-cell">
                        <strong>${escapeHtml(d.descricao)}</strong>
                        <small>${MESES_LABEL[(d.mes || '').toLowerCase()] || d.mes} / ${anoItem}${isPrevia ? ` &bull; Prévia de ${escapeHtml(origemLabel)} (aguardando dia 1º)` : ''}</small>
                    </div>
                </td>
                <td data-label="Categoria"><span class="badge badge-cat">${escapeHtml(d.categoria || 'Outros')}</span></td>
                <td data-label="Vencimento">${escapeHtml(d.dataVencimento || '-')}</td>
                <td data-label="Tipo">${tipoBadge}</td>
                <td data-label="Valor" class="text-right"><strong>${formatCurrency(d.valor)}</strong></td>
                <td data-label="Ações" class="text-right">
                    ${isPrevia
                        ? `<div class="action-group"><button type="button" class="btn btn-outline btn-sm" data-action="ir-mes-origem" data-mes="${escapeHtml(origemKey)}">Gerenciar em ${escapeHtml(origemLabel)}</button></div>`
                        : `<div class="action-group">
                            ${d.isPaga
                                ? `<button type="button" class="btn btn-outline btn-sm" data-action="estornar-despesa" data-id="${d.id}">Estornar</button>`
                                : `<button type="button" class="btn btn-pay btn-sm" data-action="pagar-despesa" data-id="${d.id}">Pagar</button>`
                            }
                            <button type="button" class="btn btn-outline btn-sm" data-action="editar-despesa" data-id="${d.id}">Editar</button>
                            <button type="button" class="btn btn-danger-ghost btn-sm" data-action="excluir-despesa" data-id="${d.id}">Excluir</button>
                        </div>`
                    }
                </td>
            </tr>
        `;
        }).join('');
    }

    document.getElementById('infoPaginacao').textContent = `Página ${state.page + 1} de ${state.totalPages}`;
    document.getElementById('btnPrevPage').disabled = state.page <= 0;
    document.getElementById('btnNextPage').disabled = state.page + 1 >= state.totalPages;
}

async function carregarSaldos() {
    try {
        const [saldos, previas] = await Promise.all([
            apiFetch('/saldos'),
            apiFetch(`/saldos/previas?mes=${state.mesAtual}&ano=${state.anoAtual}`).catch(() => [])
        ]);
        state.saldos = Array.isArray(saldos) ? saldos : [];
        state.saldosPrevias = Array.isArray(previas) ? previas : [];
        renderizarSaldos();
    } catch (err) {
        document.getElementById('listaSaldos').innerHTML = `<div class="empty-state">Erro ao carregar receitas (${escapeHtml(err.message)}).</div>`;
    }
}

function renderizarSaldos() {
    const container = document.getElementById('listaSaldos');
    const filtrados = state.saldos.filter(s =>
        !state.apenasSaldosMes ||
        ((s.mes || '').toLowerCase() === state.mesAtual && Number(s.ano) === Number(state.anoAtual))
    );
    const itens = state.apenasSaldosMes
        ? [...filtrados, ...(state.saldosPrevias || [])]
        : filtrados;

    if (itens.length === 0) {
        container.innerHTML = `
            <div class="empty-state">
                Nenhuma receita cadastrada para <strong>${MESES_LABEL[state.mesAtual]} / ${state.anoAtual}</strong>.<br>
                Clique em <strong>+ Nova Receita</strong> para registrar sua renda.
            </div>
        `;
        return;
    }

    container.innerHTML = itens.map(s => {
        const isPrevia = !s.id;
        const isRecebida = s.isRecebida !== false;
        const tipoTexto = isPrevia
            ? 'Prévia Fixa'
            : (s.totalParcelas > 1
                ? `Parcela ${s.parcelaAtual}/${s.totalParcelas}`
                : (s.isFixa ? 'Fixa' : 'Única'));
        const mesLabel = MESES_LABEL[(s.mes || '').toLowerCase()] || s.mes;
        const statusBadge = isPrevia
            ? '<span class="badge-pill badge-previa">Prévia</span>'
            : (isRecebida
                ? '<span class="badge-pill badge-paga">Recebida</span>'
                : '<span class="badge-pill badge-pendente">A receber</span>');

        const footerHtml = isPrevia
            ? `
                <div class="income-item-footer">
                    <div class="income-item-primary-actions">
                        <span></span>
                        <button type="button" class="btn btn-outline btn-sm" data-action="ajustar-previa-saldo" data-descricao="${escapeHtml(s.descricao)}" data-valor="${Number(s.valor || 0)}" data-mes="${escapeHtml((s.mes || state.mesAtual).toLowerCase())}" data-ano="${Number(s.ano || state.anoAtual)}">Ajustar no mês</button>
                    </div>
                </div>
            `
            : `
                <div class="income-item-footer">
                    <div class="income-item-primary-actions">
                        ${isRecebida
                            ? `<button type="button" class="btn btn-outline btn-sm" data-action="estornar-saldo" data-id="${s.id}">Estornar</button>`
                            : `<button type="button" class="btn btn-success btn-sm" data-action="receber-saldo" data-id="${s.id}">Receber</button>`}
                        <button type="button" class="btn btn-outline btn-sm btn-card-chevron" data-action="toggle-opcoes-saldo" data-id="${s.id}" aria-expanded="false" aria-controls="saldoDrawer-${s.id}">
                            <span>Opções</span>
                            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><polyline points="6 9 12 15 18 9"/></svg>
                        </button>
                    </div>
                    <div id="saldoDrawer-${s.id}" class="income-item-drawer hidden">
                        <button type="button" class="btn btn-outline btn-sm" data-action="editar-saldo" data-id="${s.id}">Editar</button>
                        <button type="button" class="btn btn-danger-ghost btn-sm" data-action="excluir-saldo" data-id="${s.id}">Excluir</button>
                        ${s.grupoParcelamento && s.totalParcelas > 1
                            ? `<button type="button" class="btn btn-danger-ghost btn-sm" data-action="excluir-grupo-saldo" data-id="${s.id}" title="Excluir todas as ${s.totalParcelas} parcelas desta série">Excluir série</button>`
                            : ''}
                    </div>
                </div>
            `;

        return `
            <article class="income-item rb-spotlight ${isPrevia ? 'row-previa' : ''}">
                <div class="income-item-head">
                    <div class="income-item-title-row">
                        <h4 title="${escapeHtml(s.descricao)}">${escapeHtml(s.descricao)}</h4>
                        <span class="income-val">${formatCurrency(s.valor)}</span>
                    </div>
                    <div class="income-item-subrow">
                        <span class="income-meta" title="${escapeHtml(mesLabel)} / ${s.ano} • ${escapeHtml(tipoTexto)}">${escapeHtml(mesLabel)} / ${s.ano} • ${escapeHtml(tipoTexto)}</span>
                        ${statusBadge}
                    </div>
                </div>
                ${footerHtml}
            </article>
        `;
    }).join('');
}

/* ==========================================
   MÓDULO FAMÍLIA & GESTOR (/familia)
   ========================================== */
async function carregarModuloFamilia() {
    if (!state.token) return;
    try {
        const painel = await apiFetch('/familia');
        if (!painel) return;

        const navFamiliaBtn = document.getElementById('navFamiliaBtn');
        if (navFamiliaBtn) {
            navFamiliaBtn.classList.toggle('hidden', !painel.possuiFamiliaAtiva);
        }
        document.getElementById('mobileNavFamiliaBtn')?.classList.toggle('hidden', !painel.possuiFamiliaAtiva);
        sincronizarBarraInferiorMobile();
        if (!painel.possuiFamiliaAtiva && state.abaAtiva === 'familia') {
            navegarPara('dashboard');
        }

        state.souTitularFamilia = Boolean(painel.souTitular);
        state.possuiFamiliaAtiva = Boolean(painel.possuiFamiliaAtiva);
        document.getElementById('thFamAcoes')?.classList.toggle('hidden', !state.souTitularFamilia);

        const badgeModoFamilia = document.getElementById('badgeModoFamilia');
        const subtituloDespesasFamilia = document.getElementById('subtituloDespesasFamilia');
        if (badgeModoFamilia && subtituloDespesasFamilia) {
            if (state.souTitularFamilia) {
                badgeModoFamilia.textContent = 'Gestor da Família';
                badgeModoFamilia.className = 'badge badge-paga';
                subtituloDespesasFamilia.innerHTML = 'Modo <strong>Gestor</strong> — você pode realizar baixas e estornos de pagamento nas despesas compartilhadas da família';
            } else {
                badgeModoFamilia.textContent = 'Somente Leitura';
                badgeModoFamilia.className = 'badge badge-cat';
                subtituloDespesasFamilia.innerHTML = 'Visão consolidada em modo <strong>Somente Leitura</strong> — membros nunca alteram ou apagam dados de outros';
            }
        }

        const boxConvites = document.getElementById('boxConvitesRecebidos');
        const listaConvites = document.getElementById('listaConvitesRecebidos');
        const badgeTabConvites = document.getElementById('badgeTabFamiliaConvites');
        const sidebarBadgeConvites = document.getElementById('sidebarBadgeFamiliaConvites');
        const sidebarSubBadgeConvites = document.getElementById('sidebarSubBadgeConvites');
        const overviewStatusFamilia = document.getElementById('overviewStatusFamilia');
        const pendentes = painel.convitesRecebidosPendentes || [];

        [badgeTabConvites, sidebarBadgeConvites, sidebarSubBadgeConvites].forEach(el => {
            if (!el) return;
            el.textContent = String(pendentes.length);
            el.classList.toggle('hidden', pendentes.length === 0);
        });
        if (overviewStatusFamilia) {
            if (pendentes.length > 0 && !painel.possuiFamiliaAtiva) {
                overviewStatusFamilia.textContent = `${pendentes.length} convite(s)`;
                overviewStatusFamilia.className = 'badge badge-pendente';
            } else if (painel.possuiFamiliaAtiva) {
                overviewStatusFamilia.textContent = painel.souTitular ? 'Gestor' : 'Membro';
                overviewStatusFamilia.className = 'badge badge-paga';
            } else {
                overviewStatusFamilia.textContent = 'Individual';
                overviewStatusFamilia.className = 'badge badge-cat';
            }
        }

        if (pendentes.length > 0) {
            boxConvites.classList.remove('hidden');
            listaConvites.innerHTML = pendentes.map(c => `
                <div class="income-item">
                    <div class="income-top">
                        <div class="income-info">
                            <h4>Família de ${escapeHtml(c.nome)}</h4>
                            <span class="income-meta">${escapeHtml(c.email)} &bull; Válido até ${escapeHtml(c.dataExpiracao || '')}</span>
                        </div>
                        <button type="button" class="btn btn-primary btn-sm" data-action="aceitar-convite" data-token="${escapeHtml(c.tokenConvite)}">
                            Aceitar Convite
                        </button>
                    </div>
                </div>
            `).join('');
        } else {
            boxConvites.classList.add('hidden');
        }

        const membros = painel.membros || [];
        const semVinculos = !painel.possuiFamiliaAtiva && membros.length === 0;

        const chkRenda = document.getElementById('chkCompartilharMinhaRenda');
        chkRenda.checked = Boolean(painel.minhaRendaCompartilhada);
        chkRenda.disabled = semVinculos;

        const chkDespesas = document.getElementById('chkCompartilharMinhasDespesas');
        if (chkDespesas) {
            chkDespesas.checked = painel.minhasDespesasCompartilhadas !== undefined ? Boolean(painel.minhasDespesasCompartilhadas) : true;
            chkDespesas.disabled = semVinculos;
        }

        document.getElementById('blocoConvidarMembro')?.classList.toggle('hidden', !painel.souTitular);
        document.getElementById('blocoAceitarCodigoConvite')?.classList.toggle('hidden', painel.possuiFamiliaAtiva || membros.length > 0);

        const containerMembros = document.getElementById('listaMembrosFamilia');
        if (membros.length === 0) {
            containerMembros.innerHTML = `<div class="empty-state-sm">Nenhum membro vinculado ainda. Utilize o campo ao lado para convidar um familiar.</div>`;
        } else {
            containerMembros.innerHTML = membros.map(m => {
                const isAceito = m.status === 'ACEITO';
                const linkConvite = m.tokenConvite ? `${window.location.origin}/#convite=${m.tokenConvite}` : null;
                return `
                    <div class="income-item">
                        <div class="income-top">
                            <div class="income-info">
                                <h4>${escapeHtml(m.nome)}</h4>
                                <span class="income-meta">${escapeHtml(m.email)}</span>
                                ${m.tokenConvite ? `<div class="token-pill">Código: ${escapeHtml(m.tokenConvite)}</div>` : ''}
                            </div>
                            <span class="badge ${isAceito ? 'badge-paga' : 'badge-pendente'}">
                                ${isAceito ? `${ICON_SVG.check}<span>${m.isTitular ? 'Gestor' : 'Membro Ativo'}</span>` : `${ICON_SVG.clock}<span>Pendente</span>`}
                            </span>
                        </div>
                        <div class="income-bottom" style="justify-content: space-between;">
                            <span class="income-meta">
                                ${isAceito
                                    ? `${m.compartilhaRenda ? '✓ Renda visível' : 'Renda oculta'} &bull; ${m.compartilhaDespesas !== false ? '✓ Despesas visíveis' : 'Despesas ocultas'}`
                                    : `Expira em: ${escapeHtml(m.dataExpiracao || '48h')}`
                                }
                            </span>
                            <div class="action-group">
                                ${linkConvite ? `<button type="button" class="btn btn-outline btn-sm" data-action="copiar-link" data-link="${escapeHtml(linkConvite)}" data-token="${escapeHtml(m.tokenConvite)}">Copiar Link</button>` : ''}
                                ${(painel.souTitular && !m.isTitular)
                                    ? `<button type="button" class="btn btn-danger-ghost btn-sm" data-action="remover-membro" data-vinculo-id="${m.vinculoId}" data-nome="${escapeHtml(m.nome)}" data-titular="true">${isAceito ? 'Remover Membro' : 'Cancelar Convite'}</button>`
                                    : (!painel.souTitular && !m.isTitular && m.email.toLowerCase() === (state.user?.email || '').toLowerCase())
                                        ? `<button type="button" class="btn btn-danger-ghost btn-sm" data-action="remover-membro" data-vinculo-id="${m.vinculoId}" data-nome="${escapeHtml(painel.nomeTitular)}" data-titular="false">Sair da Família</button>`
                                        : ''
                                }
                            </div>
                        </div>
                    </div>
                `;
            }).join('');
        }

        const painelConsolidado = document.getElementById('painelConsolidadoFamilia');
        const estadoSemFamilia = document.getElementById('estadoSemFamiliaAtiva');
        if (painel.possuiFamiliaAtiva) {
            painelConsolidado.classList.remove('hidden');
            estadoSemFamilia?.classList.add('hidden');
            await Promise.all([
                carregarResumoFamiliaMes(),
                carregarDespesasFamiliaMes()
            ]);
        } else {
            painelConsolidado.classList.add('hidden');
            estadoSemFamilia?.classList.remove('hidden');
        }
    } catch (err) {
        console.error('Erro ao carregar módulo família:', err);
    }
}

async function carregarResumoFamiliaMes() {
    try {
        const resumo = await apiFetch(`/familia/resumo/${state.mesAtual}?ano=${state.anoAtual}`);
        if (!resumo) return;

        const receita = Number(resumo.receitaTotalFamiliar || 0);
        const pagas = Number(resumo.despesasPagasFamiliares || 0);
        const brutas = Number(resumo.despesasBrutasFamiliares || 0);
        const falta = Math.max(0, brutas - pagas);
        const saldoFamPrevisto = Number(resumo.saldoDisponivelFamiliar || 0);
        const caixaFamAtual = resumo.saldoCaixaAtualFamiliar !== undefined ? Number(resumo.saldoCaixaAtualFamiliar) : (receita - pagas);

        animarValorMoeda(document.getElementById('kpiFamReceitaTotal'), receita, formatCurrency);
        animarValorMoeda(document.getElementById('kpiFamDespesasPagas'), pagas, formatCurrency);
        document.getElementById('kpiFamFaltaPagar').textContent = `Pendente no mês: ${formatCurrency(falta)}`;
        animarValorMoeda(document.getElementById('kpiFamDespesasBrutas'), brutas, formatCurrency);

        const elFamSaldo = document.getElementById('kpiFamSaldoDisponivel');
        animarValorMoeda(elFamSaldo, saldoFamPrevisto, formatCurrency);
        elFamSaldo.classList.remove('text-danger', 'text-healthy');
        if (saldoFamPrevisto < 0) elFamSaldo.classList.add('text-danger');
        else if (saldoFamPrevisto > 0) elFamSaldo.classList.add('text-healthy');

        document.getElementById('kpiFamSaldoSubtexto').textContent = `Em caixa hoje (sem baixas): ${formatCurrency(caixaFamAtual)}`;
        renderizarStatusPill(document.getElementById('badgeFamStatus'), resumo.status);

        const pct = brutas > 0 ? Math.min(100, Math.round((pagas / brutas) * 100)) : 0;
        const previasFam = Number(resumo.despesasPreviasFixasFamiliares || 0);
        const elProgressFamPagas = document.getElementById('progressFamPagas');
        elProgressFamPagas.style.width = `${pct}%`;
        elProgressFamPagas.parentElement?.setAttribute('aria-valuenow', String(pct));
        document.getElementById('kpiFamProgressoTexto').textContent = previasFam > 0
            ? `${pct}% quitado • inclui ${formatCurrency(previasFam)} em prévia fixa`
            : `${pct}% quitado pela família`;
        document.getElementById('badgeTotalMembrosFamilia').textContent = `${resumo.totalMembrosAtivos} Membros Ativos`;
    } catch (err) {
        console.error('Erro ao carregar resumo familiar:', err);
    }
}

async function carregarDespesasFamiliaMes() {
    try {
        const [lista, previas] = await Promise.all([
            apiFetch(`/familia/despesas?mes=${state.mesAtual}&ano=${state.anoAtual}`),
            apiFetch(`/familia/despesas/previas?mes=${state.mesAtual}&ano=${state.anoAtual}`).catch(() => [])
        ]);
        const lancadas = Array.isArray(lista) ? lista : [];
        const previasFam = Array.isArray(previas) ? previas : [];
        state.despesasFamiliaPrevias = previasFam;
        state.despesasFamilia = [...lancadas, ...previasFam];
        if (state.filtroResponsavelFamilia !== 'todos') {
            const existe = state.despesasFamilia.some(d => d.responsavelNome === state.filtroResponsavelFamilia);
            if (!existe) state.filtroResponsavelFamilia = 'todos';
        }
        renderizarPainelDespesasFamilia();
    } catch (err) {
        state.despesasFamilia = [];
        state.despesasFamiliaPrevias = [];
        const totalColunas = state.souTitularFamilia ? 8 : 7;
        document.getElementById('tbodyDespesasFamilia').innerHTML = `<tr><td colspan="${totalColunas}" class="empty-state">${escapeHtml(err.message)}</td></tr>`;
        renderizarPainelDespesasFamilia();
    }
}

function renderizarPainelDespesasFamilia() {
    const lista = state.despesasFamilia || [];
    const totaisEl = document.getElementById('totaisPorMembroFamilia');
    const barraFiltro = document.getElementById('barraFiltroResponsavelFamilia');
    const tabsEl = document.getElementById('filtroResponsavelFamilia');
    const resumoFiltradoEl = document.getElementById('resumoTotalFiltradoFamilia');
    const tbody = document.getElementById('tbodyDespesasFamilia');
    const totalColunas = state.souTitularFamilia ? 8 : 7;

    const bannerFam = document.getElementById('bannerPreviaFamilia');
    const txtBannerFam = document.getElementById('txtBannerPreviaFamilia');
    if (bannerFam && txtBannerFam) {
        const previasFam = state.despesasFamiliaPrevias || [];
        if (previasFam.length > 0) {
            const totalPreviaFam = previasFam.reduce((acc, d) => acc + Number(d.valor || 0), 0);
            txtBannerFam.innerHTML = `<strong>${previasFam.length} ${previasFam.length === 1 ? 'despesa fixa familiar prevista' : 'despesas fixas familiares previstas'} (${formatCurrency(totalPreviaFam)})</strong> aguardando a confirmação automática da virada do mês (dia 1º). Já incluídas no resumo de ${MESES_LABEL[state.mesAtual]}.`;
            bannerFam.classList.remove('hidden');
        } else {
            bannerFam.classList.add('hidden');
        }
    }

    if (lista.length === 0) {
        totaisEl?.classList.add('hidden');
        barraFiltro?.classList.add('hidden');
        tbody.innerHTML = `<tr><td colspan="${totalColunas}" class="empty-state">Nenhuma despesa familiar compartilhada em <strong>${MESES_LABEL[state.mesAtual]}</strong>.</td></tr>`;
        renderizarBarrasCategorias(
            document.getElementById('famCategoryBreakdown'),
            [],
            `Nenhuma despesa familiar compartilhada em <strong>${MESES_LABEL[state.mesAtual]}</strong> para exibir por categoria.`
        );
        return;
    }

    const porMembro = {};
    let totalGeral = 0;
    lista.forEach(d => {
        const nome = d.responsavelNome || 'Família';
        const valor = Number(d.valor || 0);
        if (!porMembro[nome]) porMembro[nome] = { total: 0, pagas: 0, qtd: 0 };
        porMembro[nome].total += valor;
        if (d.isPaga) porMembro[nome].pagas += valor;
        porMembro[nome].qtd += 1;
        totalGeral += valor;
    });

    const ordenados = Object.entries(porMembro).sort((a, b) => b[1].total - a[1].total);

    totaisEl.classList.remove('hidden');
    totaisEl.innerHTML = ordenados.map(([nome, dados]) => {
        const pct = totalGeral > 0 ? Math.round((dados.total / totalGeral) * 100) : 0;
        const pendente = Math.max(0, dados.total - dados.pagas);
        return `
            <div class="family-member-total-card">
                <div class="family-member-total-top">
                    <span>${escapeHtml(nome)}</span>
                    <span>${pct}%</span>
                </div>
                <div class="family-member-total-val">${formatCurrency(dados.total)}</div>
                <div class="family-member-total-meta">${dados.qtd} ${dados.qtd === 1 ? 'despesa' : 'despesas'} &bull; Pendente: ${formatCurrency(pendente)}</div>
            </div>
        `;
    }).join('');

    barraFiltro.classList.remove('hidden');
    tabsEl.innerHTML = [
        `<button type="button" class="filter-btn ${state.filtroResponsavelFamilia === 'todos' ? 'active' : ''}" data-resp="todos" aria-pressed="${state.filtroResponsavelFamilia === 'todos' ? 'true' : 'false'}">Todos (${lista.length})</button>`,
        ...ordenados.map(([nome, dados]) =>
            `<button type="button" class="filter-btn ${state.filtroResponsavelFamilia === nome ? 'active' : ''}" data-resp="${escapeHtml(nome)}" aria-pressed="${state.filtroResponsavelFamilia === nome ? 'true' : 'false'}">${escapeHtml(nome)} (${dados.qtd})</button>`
        )
    ].join('');

    tabsEl.querySelectorAll('.filter-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            state.filtroResponsavelFamilia = btn.dataset.resp || 'todos';
            renderizarPainelDespesasFamilia();
        });
    });

    const filtradas = state.filtroResponsavelFamilia === 'todos'
        ? lista
        : lista.filter(d => (d.responsavelNome || 'Família') === state.filtroResponsavelFamilia);

    const somaFiltrada = filtradas.reduce((acc, d) => acc + Number(d.valor || 0), 0);
    if (resumoFiltradoEl) resumoFiltradoEl.textContent = `Total exibido: ${formatCurrency(somaFiltrada)}`;

    tbody.innerHTML = filtradas.map(d => {
        const isPrevia = Boolean(d.isPrevia);
        const origemFam = d.mesOrigem ? (MESES_LABEL[d.mesOrigem.toLowerCase()] || d.mesOrigem) : '';
        const tipoBadgeFam = d.isFixa
            ? '<span class="badge badge-fixa">Fixa</span>'
            : (d.totalParcelas > 1
                ? `<span class="badge badge-parcela">Parcela ${d.parcelaAtual}/${d.totalParcelas}</span>`
                : '<span class="income-meta">Variável</span>');
        return `
        <tr class="${isPrevia ? 'row-previa' : ''}">
            <td data-label="Status">${isPrevia ? renderizarBadgePrevia() : renderizarBadgePagamento(d.isPaga)}</td>
            <td data-label="Responsável"><span class="badge badge-fixa">${escapeHtml(d.responsavelNome)}</span></td>
            <td data-label="Descrição">
                <div class="desc-cell">
                    <strong>${escapeHtml(d.descricao)}</strong>
                    ${isPrevia ? `<small>Prévia${origemFam ? ` de ${escapeHtml(origemFam)}` : ''} &bull; Aguardando virada do mês</small>` : ''}
                </div>
            </td>
            <td data-label="Categoria"><span class="badge badge-cat">${escapeHtml(d.categoria || 'Outros')}</span></td>
            <td data-label="Vencimento">${escapeHtml(d.dataVencimento || '-')}</td>
            <td data-label="Tipo">${tipoBadgeFam}</td>
            <td data-label="Valor" class="text-right"><strong>${formatCurrency(d.valor)}</strong></td>
            ${state.souTitularFamilia ? `
            <td data-label="Ações" class="text-right">
                ${isPrevia
                    ? `<span class="income-meta">Aguardando dia 1</span>`
                    : `<div class="action-group">
                        ${d.isPaga
                            ? `<button type="button" class="btn btn-outline btn-sm" data-action="estornar-despesa-familia" data-id="${d.id}">Estornar</button>`
                            : `<button type="button" class="btn btn-pay btn-sm" data-action="pagar-despesa-familia" data-id="${d.id}">Pagar</button>`
                        }
                    </div>`
                }
            </td>
            ` : ''}
        </tr>
    `;
    }).join('');

    renderizarBarrasCategorias(
        document.getElementById('famCategoryBreakdown'),
        filtradas,
        `Nenhuma despesa familiar compartilhada em <strong>${MESES_LABEL[state.mesAtual]}</strong> para exibir por categoria.`
    );
}

async function atualizarTudo() {
    if (!state.token) return;
    await Promise.all([
        carregarResumoMes(),
        carregarDespesas(),
        carregarSaldos(),
        carregarModuloFamilia()
    ]);
    if (state.abaAtiva === 'account') {
        document.getElementById('statTotalDespesas').textContent = String(state.totalDespesasCount || state.despesas.length);
        document.getElementById('statTotalSaldos').textContent = String(state.saldos.length);
    } else if (state.abaAtiva === 'planner') {
        await carregarPlanejador();
    }
}

/* ==========================================
   AÇÕES DELEGADAS (SEM HANDLERS INLINE / CSP STRICT)
   ========================================== */
async function alternarPagamentoDespesa(id, marcarPaga) {
    const item = state.despesas.find(d => d.id === id);
    const statusAnterior = item ? Boolean(item.isPaga) : null;
    const resumoAnterior = state.resumo ? { ...state.resumo } : null;

    if (item && statusAnterior !== marcarPaga) {
        item.isPaga = marcarPaga;
        renderizarDespesas();

        if (state.resumo && (item.mes || '').toLowerCase() === state.mesAtual && (!item.ano || Number(item.ano) === Number(state.anoAtual))) {
            const delta = (marcarPaga ? 1 : -1) * Number(item.valor || 0);
            const novasPagas = Math.max(0, Number(state.resumo.despesasPagas || 0) + delta);
            const receita = Number(state.resumo.receitaTotal || 0);
            renderizarResumo({
                ...state.resumo,
                despesasPagas: novasPagas,
                saldoCaixaAtual: receita - novasPagas
            });
        }
    }

    try {
        const acao = marcarPaga ? 'pagar' : 'estornar';
        const atualizada = await apiFetch(`/despesas/${id}/${acao}`, { method: 'PATCH' });
        if (item && atualizada) {
            Object.assign(item, atualizada);
            renderizarDespesas();
        }
        showToast(marcarPaga ? 'Despesa marcada como paga.' : 'Pagamento estornado.');

        const atualizacoes = [carregarResumoMes()];
        if (state.possuiFamiliaAtiva) {
            atualizacoes.push(carregarResumoFamiliaMes(), carregarDespesasFamiliaMes());
        }
        Promise.all(atualizacoes).catch(() => {});
    } catch (err) {
        if (item && statusAnterior !== null) {
            item.isPaga = statusAnterior;
            renderizarDespesas();
        }
        if (resumoAnterior) {
            renderizarResumo(resumoAnterior);
        }
        showToast(err.message, 'error');
    }
}

async function pagarDespesa(id) {
    return alternarPagamentoDespesa(id, true);
}

async function estornarDespesa(id) {
    return alternarPagamentoDespesa(id, false);
}

let saldoRecebidaAlteradaManual = false;

function atualizarPreviaParcelamentoCampos({
    chkFixaId,
    inputParcelasId,
    hintId,
    valorId,
    mesId,
    anoId,
    textoFixa,
    textoUnico
}) {
    const chkFixa = document.getElementById(chkFixaId);
    const inputParcelas = document.getElementById(inputParcelasId);
    const hint = document.getElementById(hintId);
    if (!chkFixa || !inputParcelas || !hint) return 1;

    if (chkFixa.checked) {
        inputParcelas.value = '1';
        inputParcelas.disabled = true;
        hint.textContent = textoFixa;
        return 1;
    }

    inputParcelas.disabled = false;
    const total = Math.max(1, Math.min(120, Number(inputParcelas.value) || 1));
    if (total > 1) {
        chkFixa.checked = false;
        chkFixa.disabled = true;
        const valor = parseValorMonetario(document.getElementById(valorId)?.value);
        const mesInicio = document.getElementById(mesId)?.value || state.mesAtual;
        const anoInicio = Number(document.getElementById(anoId)?.value || state.anoAtual);
        const idxInicio = Math.max(0, MESES.indexOf(mesInicio));
        const totalMeses = idxInicio + total - 1;
        const mesFim = MESES[totalMeses % 12];
        const anoFim = anoInicio + Math.floor(totalMeses / 12);
        const valorTexto = valor > 0 ? ` de ${formatCurrency(valor)}` : '';
        hint.textContent = `${total}x${valorTexto} (${MESES_LABEL[mesInicio]}/${anoInicio} até ${MESES_LABEL[mesFim]}/${anoFim})`;
    } else {
        chkFixa.disabled = false;
        hint.textContent = textoUnico;
    }
    return total;
}

function atualizarPreviaParcelamento() {
    atualizarPreviaParcelamentoCampos({
        chkFixaId: 'despesaIsFixa',
        inputParcelasId: 'despesaTotalParcelas',
        hintId: 'despesaParcelasHint',
        valorId: 'despesaValor',
        mesId: 'despesaMes',
        anoId: 'despesaAno',
        textoFixa: 'Despesa fixa mensal (não usa parcelamento)',
        textoUnico: 'Lançamento único no mês selecionado'
    });
}

function atualizarPreviaParcelamentoSaldo() {
    const total = atualizarPreviaParcelamentoCampos({
        chkFixaId: 'saldoIsFixa',
        inputParcelasId: 'saldoTotalParcelas',
        hintId: 'saldoParcelasHint',
        valorId: 'saldoValor',
        mesId: 'saldoMes',
        anoId: 'saldoAno',
        textoFixa: 'Receita fixa mensal (não usa parcelamento)',
        textoUnico: 'Lançamento único no mês selecionado'
    });
    const chkRecebida = document.getElementById('saldoIsRecebida');
    const isCriacao = !document.getElementById('saldoId')?.value;
    if (chkRecebida && isCriacao && !saldoRecebidaAlteradaManual) {
        chkRecebida.checked = total <= 1;
    }
}

function abrirEditarDespesa(id) {
    const d = state.despesas.find(item => item.id === id);
    if (!d) return;
    document.getElementById('modalDespesaTitulo').textContent = 'Editar Despesa';
    document.getElementById('despesaId').value = d.id;
    document.getElementById('despesaDescricao').value = d.descricao;
    document.getElementById('despesaValor').value = formatarValorInput(d.valor);
    document.getElementById('despesaDataVencimento').value = brToIsoDate(d.dataVencimento);
    document.getElementById('despesaMes').value = (d.mes || state.mesAtual).toLowerCase();
    document.getElementById('despesaAno').value = d.ano || state.anoAtual;
    document.getElementById('despesaCategoria').value = d.categoria || '';
    const chkFixa = document.getElementById('despesaIsFixa');
    chkFixa.disabled = false;
    chkFixa.checked = Boolean(d.isFixa);
    document.getElementById('grupoParcelamentoWrap')?.classList.add('hidden');
    abrirModalAcessivel(document.getElementById('modalDespesa'), document.getElementById('despesaDescricao'));
}

async function excluirDespesa(id) {
    const d = state.despesas.find(item => item.id === id);
    const rotuloParcela = d?.totalParcelas > 1 ? ` (parcela ${d.parcelaAtual}/${d.totalParcelas})` : '';
    const confirmado = await confirmarAcaoDestrutiva(
        'Excluir Despesa',
        `Deseja realmente excluir "${d?.descricao || 'esta despesa'}"${rotuloParcela}? Esta ação não pode ser desfeita.`,
        'Excluir Despesa'
    );
    if (!confirmado) return;
    try {
        await apiFetch(`/despesas/${id}`, { method: 'DELETE' });
        showToast('Despesa excluída.');
        await atualizarTudo();
    } catch (err) { showToast(err.message, 'error'); }
}

async function alternarRecebimentoSaldo(id, marcarRecebida) {
    const item = state.saldos.find(s => s.id === id);
    const statusAnterior = item ? (item.isRecebida !== false) : null;

    if (item && statusAnterior !== marcarRecebida) {
        item.isRecebida = marcarRecebida;
        renderizarSaldos();
    }

    try {
        const acao = marcarRecebida ? 'receber' : 'estornar';
        const atualizado = await apiFetch(`/saldos/${id}/${acao}`, { method: 'PATCH' });
        if (item && atualizado) {
            Object.assign(item, atualizado);
            renderizarSaldos();
        }
        showToast(marcarRecebida ? 'Receita marcada como recebida.' : 'Recebimento estornado para A receber.');
        carregarResumoMes().catch(() => {});
    } catch (err) {
        if (item && statusAnterior !== null) {
            item.isRecebida = statusAnterior;
            renderizarSaldos();
        }
        showToast(err.message, 'error');
    }
}

function abrirEditarSaldo(id) {
    const s = state.saldos.find(item => item.id === id);
    if (!s) return;
    saldoRecebidaAlteradaManual = true;
    document.getElementById('modalSaldoTitulo').textContent = 'Editar Receita';
    document.getElementById('saldoId').value = s.id;
    document.getElementById('saldoDescricao').value = s.descricao;
    document.getElementById('saldoValor').value = formatarValorInput(s.valor);
    document.getElementById('saldoMes').value = (s.mes || state.mesAtual).toLowerCase();
    document.getElementById('saldoAno').value = s.ano;
    const chkFixa = document.getElementById('saldoIsFixa');
    chkFixa.disabled = false;
    chkFixa.checked = Boolean(s.isFixa);
    document.getElementById('saldoIsRecebida').checked = s.isRecebida !== false;

    const jaParcelada = (s.totalParcelas && s.totalParcelas > 1) || Boolean(s.grupoParcelamento);
    const wrapParcelas = document.getElementById('grupoSaldoParcelamentoWrap');
    const inputParcelas = document.getElementById('saldoTotalParcelas');
    if (jaParcelada) {
        wrapParcelas?.classList.add('hidden');
    } else {
        wrapParcelas?.classList.remove('hidden');
        if (inputParcelas) inputParcelas.value = '1';
        atualizarPreviaParcelamentoSaldo();
    }
    abrirModalAcessivel(document.getElementById('modalSaldo'), document.getElementById('saldoDescricao'));
}

function abrirAjustarPreviaSaldo(descricao, valor, mes, ano) {
    saldoRecebidaAlteradaManual = true;
    document.getElementById('formSaldo').reset();
    document.getElementById('modalSaldoTitulo').textContent = 'Ajustar Receita Fixa no Mês';
    document.getElementById('saldoId').value = '';
    document.getElementById('saldoDescricao').value = descricao;
    document.getElementById('saldoValor').value = formatarValorInput(valor);
    document.getElementById('saldoMes').value = (mes || state.mesAtual).toLowerCase();
    document.getElementById('saldoAno').value = ano || state.anoAtual;
    const chkFixa = document.getElementById('saldoIsFixa');
    chkFixa.disabled = false;
    chkFixa.checked = true;
    document.getElementById('saldoIsRecebida').checked = true;
    document.getElementById('saldoTotalParcelas').value = '1';
    document.getElementById('grupoSaldoParcelamentoWrap')?.classList.add('hidden');
    abrirModalAcessivel(document.getElementById('modalSaldo'), document.getElementById('saldoValor'));
}

async function excluirSaldo(id, apagarGrupo = false) {
    const s = state.saldos.find(item => item.id === id);
    const rotulo = apagarGrupo && s?.totalParcelas > 1
        ? ` e todas as ${s.totalParcelas} parcelas da série`
        : (s?.totalParcelas > 1 ? ` (parcela ${s.parcelaAtual}/${s.totalParcelas})` : '');
    const confirmado = await confirmarAcaoDestrutiva(
        apagarGrupo ? 'Excluir Série de Receitas' : 'Excluir Receita',
        `Deseja realmente excluir "${s?.descricao || 'selecionada'}"${rotulo}?`,
        apagarGrupo ? 'Excluir Série' : 'Excluir Receita'
    );
    if (!confirmado) return;
    try {
        const query = apagarGrupo ? '?apagarGrupo=true' : '';
        await apiFetch(`/saldos/${id}${query}`, { method: 'DELETE' });
        showToast(apagarGrupo ? 'Série de receitas excluída.' : 'Receita excluída.');
        await atualizarTudo();
    } catch (err) { showToast(err.message, 'error'); }
}

async function alternarPagamentoDespesaFamilia(id, marcarPaga) {
    const item = state.despesasFamilia.find(d => d.id === id);
    const statusAnterior = item ? Boolean(item.isPaga) : null;

    if (item && statusAnterior !== marcarPaga) {
        item.isPaga = marcarPaga;
        renderizarPainelDespesasFamilia();
    }

    try {
        const acao = marcarPaga ? 'pagar' : 'estornar';
        const atualizada = await apiFetch(`/familia/despesas/${id}/${acao}`, { method: 'PATCH' });
        if (item && atualizada) {
            Object.assign(item, atualizada);
            renderizarPainelDespesasFamilia();
        }
        showToast(marcarPaga ? 'Despesa familiar marcada como paga.' : 'Pagamento da despesa familiar estornado.');
        Promise.all([
            carregarResumoFamiliaMes(),
            carregarResumoMes(),
            carregarDespesas()
        ]).catch(() => {});
    } catch (err) {
        if (item && statusAnterior !== null) {
            item.isPaga = statusAnterior;
            renderizarPainelDespesasFamilia();
        }
        showToast(err.message, 'error');
    }
}

async function pagarDespesaFamilia(id) {
    return alternarPagamentoDespesaFamilia(id, true);
}

async function estornarDespesaFamilia(id) {
    return alternarPagamentoDespesaFamilia(id, false);
}

async function aceitarConviteDireto(token) {
    try {
        await apiFetch('/familia/convites/aceitar', { method: 'POST', body: JSON.stringify({ token }) });
        showToast('Convite aceito! Você agora faz parte da família.');
        await carregarModuloFamilia();
        navegarPara('familia');
    } catch (err) { showToast(err.message, 'error'); }
}

async function copiarLinkConvite(link, token) {
    try {
        await navigator.clipboard.writeText(link);
        showToast('Link de convite copiado!');
    } catch (_) {
        showToast(`Código do convite: ${token}`);
    }
}

async function removerMembroFamilia(vinculoId, nome, souTitular) {
    const titulo = souTitular ? 'Remover Membro / Convite' : 'Sair da Família';
    const texto = souTitular
        ? `Deseja remover "${nome}" da sua família? O acesso aos dados consolidados será cortado imediatamente.`
        : `Deseja sair da família de "${nome}"? Você deixará de visualizar o painel consolidado.`;
    const confirmado = await confirmarAcaoDestrutiva(titulo, texto, souTitular ? 'Remover' : 'Sair da Família');
    if (!confirmado) return;
    try {
        await apiFetch(`/familia/membros/${vinculoId}`, { method: 'DELETE' });
        showToast(souTitular ? 'Membro removido com sucesso.' : 'Você saiu da família.');
        await carregarModuloFamilia();
    } catch (err) { showToast(err.message, 'error'); }
}

function garantirOpcaoAno(selectAno, ano) {
    if (!selectAno) return;
    const val = String(ano);
    if (!Array.from(selectAno.options).some(opt => opt.value === val)) {
        const opt = document.createElement('option');
        opt.value = val;
        opt.textContent = val;
        selectAno.appendChild(opt);
    }
}

function irParaMesSelecionado(mesAlvo, anoAlvo = null) {
    const mesDestino = MESES.includes(mesAlvo) ? mesAlvo : MESES[new Date().getMonth()];
    state.mesAtual = mesDestino;
    if (anoAlvo !== null && Number.isFinite(Number(anoAlvo))) {
        state.anoAtual = Number(anoAlvo);
    }
    state.page = 0;
    const selectMesGlobal = document.getElementById('selectMesGlobal');
    const selectAnoGlobal = document.getElementById('selectAnoGlobal');
    if (selectMesGlobal) selectMesGlobal.value = mesDestino;
    if (selectAnoGlobal) {
        garantirOpcaoAno(selectAnoGlobal, state.anoAtual);
        selectAnoGlobal.value = String(state.anoAtual);
    }
    atualizarTudo();
}

function registrarAcoesDelegadas() {
    document.getElementById('btnIrMesAtualPrevia')?.addEventListener('click', (e) => {
        irParaMesSelecionado(e.currentTarget.dataset.mes);
    });

    document.getElementById('tbodyDespesas')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        if (btn.dataset.action === 'ir-mes-origem' || btn.dataset.action === 'ir-mes-atual') {
            irParaMesSelecionado(btn.dataset.mes);
            return;
        }
        const id = Number(btn.dataset.id);
        if (!Number.isFinite(id)) return;
        switch (btn.dataset.action) {
            case 'pagar-despesa':
                dispararClickSpark(e.clientX, e.clientY);
                pagarDespesa(id);
                break;
            case 'estornar-despesa': estornarDespesa(id); break;
            case 'editar-despesa': abrirEditarDespesa(id); break;
            case 'excluir-despesa': excluirDespesa(id); break;
        }
    });

    document.getElementById('listaSaldos')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        const acao = btn.dataset.action;
        if (acao === 'ajustar-previa-saldo') {
            abrirAjustarPreviaSaldo(
                btn.dataset.descricao || '',
                Number(btn.dataset.valor || 0),
                btn.dataset.mes || state.mesAtual,
                Number(btn.dataset.ano || state.anoAtual)
            );
            return;
        }
        const id = Number(btn.dataset.id);
        if (!Number.isFinite(id)) return;
        switch (acao) {
            case 'toggle-opcoes-saldo': {
                const drawer = document.getElementById(`saldoDrawer-${id}`);
                if (!drawer) break;
                const aberto = !drawer.classList.contains('hidden');
                drawer.classList.toggle('hidden', aberto);
                btn.setAttribute('aria-expanded', String(!aberto));
                break;
            }
            case 'receber-saldo':
                dispararClickSpark(e.clientX, e.clientY);
                alternarRecebimentoSaldo(id, true);
                break;
            case 'estornar-saldo':
                alternarRecebimentoSaldo(id, false);
                break;
            case 'editar-saldo':
                abrirEditarSaldo(id);
                break;
            case 'excluir-saldo':
                excluirSaldo(id, false);
                break;
            case 'excluir-grupo-saldo':
                excluirSaldo(id, true);
                break;
        }
    });

    document.getElementById('listaConvitesRecebidos')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action="aceitar-convite"]');
        if (!btn || !btn.dataset.token) return;
        aceitarConviteDireto(btn.dataset.token);
    });

    document.getElementById('listaMembrosFamilia')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        if (btn.dataset.action === 'copiar-link') {
            copiarLinkConvite(btn.dataset.link || '', btn.dataset.token || '');
        } else if (btn.dataset.action === 'remover-membro') {
            const vinculoId = Number(btn.dataset.vinculoId);
            if (!Number.isFinite(vinculoId)) return;
            removerMembroFamilia(vinculoId, btn.dataset.nome || 'membro', btn.dataset.titular === 'true');
        }
    });

    document.getElementById('tbodyDespesasFamilia')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-action]');
        if (!btn) return;
        const id = Number(btn.dataset.id);
        if (!Number.isFinite(id)) return;
        if (btn.dataset.action === 'pagar-despesa-familia') {
            dispararClickSpark(e.clientX, e.clientY);
            pagarDespesaFamilia(id);
        } else if (btn.dataset.action === 'estornar-despesa-familia') {
            estornarDespesaFamilia(id);
        }
    });
}

/* ==========================================
   INICIALIZAÇÃO E EVENT LISTENERS
   ========================================== */
document.addEventListener('DOMContentLoaded', async () => {
    inicializarTema();
    inicializarModaisEConfirmacao();
    inicializarBotoesMostrarSenha();
    registrarAcoesDelegadas();
    inicializarEntradaHero();
    inicializarSpotlightCards();
    inicializarDotGrid('authHeroCanvas', 'btnPauseDotGrid');

    document.querySelectorAll('[data-theme-toggle]').forEach(btn => {
        btn.addEventListener('click', alternarTema);
    });

    // Skip Link dinâmico (aponta sempre para o conteúdo principal visível)
    document.getElementById('skipLinkMain')?.addEventListener('click', (e) => {
        e.preventDefault();
        const authVisivel = !document.getElementById('authScreen')?.classList.contains('hidden');
        const alvo = authVisivel
            ? (window.innerWidth <= 1024 && !document.getElementById('authScreen').classList.contains('is-mobile-auth-open')
                ? document.getElementById('btnAbrirLoginMobile')
                : document.getElementById('authCardDialog'))
            : document.getElementById('mainWorkspace');
        if (alvo) {
            if (!alvo.hasAttribute('tabindex')) alvo.setAttribute('tabindex', '-1');
            alvo.focus();
        }
    });

    // Sidebar Mobile Drawer
    document.getElementById('btnOpenSidebar')?.addEventListener('click', abrirSidebarMobile);
    document.getElementById('btnCloseSidebar')?.addEventListener('click', () => fecharSidebarMobile(true));
    document.getElementById('sidebarBackdrop')?.addEventListener('click', () => fecharSidebarMobile(true));

    // Navegação Desktop & Mobile Bottom Bar
    document.getElementById('brandHomeLink')?.addEventListener('click', () => navegarPara('dashboard'));
    document.getElementById('navDashboardBtn')?.addEventListener('click', () => navegarPara('dashboard'));
    document.getElementById('navPlannerBtn')?.addEventListener('click', () => navegarPara('planner'));
    document.getElementById('navInvestimentosBtn')?.addEventListener('click', () => navegarPara('investments'));
    document.getElementById('navFamiliaBtn')?.addEventListener('click', () => navegarPara('familia'));
    document.getElementById('navAccountBtn')?.addEventListener('click', () => {
        if (state.abaAtiva === 'account') {
            alternarSubmenuConta();
        } else {
            navegarPara('account');
        }
    });
    document.getElementById('navAccountSubmenu')?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-account-tab]');
        if (!btn) return;
        navegarPara('account', btn.dataset.accountTab);
    });
    document.getElementById('mobileNavDashboardBtn')?.addEventListener('click', () => navegarPara('dashboard'));
    document.getElementById('mobileNavPlannerBtn')?.addEventListener('click', () => navegarPara('planner'));
    document.getElementById('mobileNavInvestimentosBtn')?.addEventListener('click', () => navegarPara('investments'));
    document.getElementById('mobileNavFamiliaBtn')?.addEventListener('click', () => navegarPara('familia'));
    document.getElementById('mobileNavAccountBtn')?.addEventListener('click', () => navegarPara('account'));
    document.getElementById('mobileTopAccountBtn')?.addEventListener('click', () => navegarPara('account'));
    inicializarPlanejador(() => atualizarTudo());
    inicializarInvestimentos();
    document.getElementById('mobileBtnNovaDespesa')?.addEventListener('click', () => {
        document.getElementById('btnNovaDespesa')?.click();
    });
    document.getElementById('btnPerfilRapido')?.addEventListener('click', () => navegarPara('account'));

    // Sheet de Login Mobile (Welcome Screen -> Abrir opções de login)
    document.getElementById('btnAbrirLoginMobile')?.addEventListener('click', () => abrirSheetAuthMobile('login'));
    document.getElementById('btnAbrirCadastroMobile')?.addEventListener('click', () => abrirSheetAuthMobile('register'));
    document.getElementById('btnFecharAuthMobile')?.addEventListener('click', () => fecharSheetAuthMobile(true));
    document.getElementById('authSheetBackdrop')?.addEventListener('click', (e) => {
        if (e.target === e.currentTarget) fecharSheetAuthMobile(true);
    });
    document.addEventListener('keydown', (e) => {
        const authSheetAberto = Boolean(document.getElementById('authScreen')?.classList.contains('is-mobile-auth-open'));
        if (!authSheetAberto || window.innerWidth > 1024) return;
        if (e.key === 'Escape') {
            e.preventDefault();
            fecharSheetAuthMobile(true);
        } else if (e.key === 'Tab') {
            prenderFocoNoContenedor(e, document.getElementById('authCardDialog'));
        }
    });
    document.getElementById('btnVoltarPainel')?.addEventListener('click', () => navegarPara('dashboard'));
    document.getElementById('btnIrConfigurarFamilia')?.addEventListener('click', () => navegarPara('account', 'familia'));
    document.getElementById('btnGerenciarFamilia')?.addEventListener('click', () => navegarPara('account', 'familia'));

    // Sub-abas de Minha Conta (cliques, atalhos da visão geral e teclado WAI-ARIA)
    const accountTabsList = document.getElementById('accountTabsList');
    accountTabsList?.addEventListener('click', (e) => {
        const btn = e.target.closest('button[data-account-tab]');
        if (!btn) return;
        selecionarSubAbaConta(btn.dataset.accountTab);
    });
    accountTabsList?.addEventListener('keydown', (e) => {
        const tabs = Array.from(accountTabsList.querySelectorAll('[role="tab"]'));
        const idx = tabs.indexOf(document.activeElement);
        if (idx === -1) return;
        let nextIdx = null;
        if (e.key === 'ArrowRight' || e.key === 'ArrowDown') nextIdx = (idx + 1) % tabs.length;
        else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') nextIdx = (idx - 1 + tabs.length) % tabs.length;
        else if (e.key === 'Home') nextIdx = 0;
        else if (e.key === 'End') nextIdx = tabs.length - 1;
        if (nextIdx !== null) {
            e.preventDefault();
            selecionarSubAbaConta(tabs[nextIdx].dataset.accountTab, true);
        }
    });
    document.querySelectorAll('[data-goto-account-tab]').forEach(btn => {
        btn.addEventListener('click', () => selecionarSubAbaConta(btn.dataset.gotoAccountTab));
    });

    const executarLogout = async () => {
        try {
            await apiFetch('/auth/logout', { method: 'POST' });
        } catch (_) {}
        limparSessao();
        showToast('Sessão encerrada.');
    };
    document.getElementById('btnLogout')?.addEventListener('click', executarLogout);
    document.getElementById('btnLogoutConta')?.addEventListener('click', executarLogout);

    // Seletor global de mês e ano
    const selectMesGlobal = document.getElementById('selectMesGlobal');
    const selectAnoGlobal = document.getElementById('selectAnoGlobal');
    if (selectAnoGlobal) {
        const anoBase = new Date().getFullYear();
        selectAnoGlobal.innerHTML = '';
        for (let a = anoBase - 2; a <= anoBase + 3; a++) {
            garantirOpcaoAno(selectAnoGlobal, a);
        }
        garantirOpcaoAno(selectAnoGlobal, state.anoAtual);
        selectAnoGlobal.value = String(state.anoAtual);
        selectAnoGlobal.addEventListener('change', async (e) => {
            state.anoAtual = Number(e.target.value);
            state.page = 0;
            await atualizarTudo();
        });
    }
    selectMesGlobal.value = state.mesAtual;
    selectMesGlobal.addEventListener('change', async (e) => {
        state.mesAtual = e.target.value;
        state.page = 0;
        await atualizarTudo();
    });
    document.getElementById('btnPrevMes')?.addEventListener('click', async () => {
        const idx = MESES.indexOf(state.mesAtual);
        if (idx === 0) {
            state.mesAtual = MESES[11];
            state.anoAtual -= 1;
        } else {
            state.mesAtual = MESES[idx - 1];
        }
        state.page = 0;
        selectMesGlobal.value = state.mesAtual;
        if (selectAnoGlobal) {
            garantirOpcaoAno(selectAnoGlobal, state.anoAtual);
            selectAnoGlobal.value = String(state.anoAtual);
        }
        await atualizarTudo();
    });
    document.getElementById('btnNextMes')?.addEventListener('click', async () => {
        const idx = MESES.indexOf(state.mesAtual);
        if (idx === 11) {
            state.mesAtual = MESES[0];
            state.anoAtual += 1;
        } else {
            state.mesAtual = MESES[idx + 1];
        }
        state.page = 0;
        selectMesGlobal.value = state.mesAtual;
        if (selectAnoGlobal) {
            garantirOpcaoAno(selectAnoGlobal, state.anoAtual);
            selectAnoGlobal.value = String(state.anoAtual);
        }
        await atualizarTudo();
    });

    // Filtros e paginação de despesas
    document.querySelectorAll('#dashboardView .filter-btn').forEach(btn => {
        btn.addEventListener('click', () => {
            document.querySelectorAll('#dashboardView .filter-btn').forEach(b => {
                b.classList.remove('active');
                b.setAttribute('aria-pressed', 'false');
            });
            btn.classList.add('active');
            btn.setAttribute('aria-pressed', 'true');
            state.filtroDespesa = btn.dataset.filter;
            renderizarDespesas();
        });
    });
    document.getElementById('inputBuscaDespesa')?.addEventListener('input', (e) => {
        state.buscaDespesa = e.target.value;
        renderizarDespesas();
    });
    document.getElementById('btnPrevPage')?.addEventListener('click', async () => {
        if (state.page > 0) { state.page--; await carregarDespesas(); }
    });
    document.getElementById('btnNextPage')?.addEventListener('click', async () => {
        if (state.page + 1 < state.totalPages) { state.page++; await carregarDespesas(); }
    });
    document.getElementById('chkApenasSaldosMes')?.addEventListener('change', (e) => {
        state.apenasSaldosMes = e.target.checked;
        renderizarSaldos();
    });

    // Tabs Login / Cadastro (clique + WAI-ARIA teclado)
    const tabLoginBtn = document.getElementById('tabLoginBtn');
    const tabRegisterBtn = document.getElementById('tabRegisterBtn');
    tabLoginBtn?.addEventListener('click', () => mostrarTelaAuth('login'));
    tabRegisterBtn?.addEventListener('click', () => mostrarTelaAuth('register'));
    document.getElementById('authTabsWrap')?.addEventListener('keydown', (e) => {
        if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) return;
        e.preventDefault();
        const irCadastro = e.key === 'End' || (e.key !== 'Home' && document.activeElement === tabLoginBtn);
        mostrarTelaAuth(irCadastro ? 'register' : 'login');
        (irCadastro ? tabRegisterBtn : tabLoginBtn)?.focus();
    });
    document.getElementById('btnBackToLogin')?.addEventListener('click', () => mostrarTelaAuth('login'));

    // Checklist em tempo real das senhas
    const vincularChecklist = (pwdId, confId, rulesId, hintId) => {
        const pwd = document.getElementById(pwdId);
        const conf = document.getElementById(confId);
        if (!pwd || !conf) return;
        pwd.addEventListener('input', () => {
            atualizarChecklistSenha(pwd.value, rulesId);
            atualizarDicaConfirmacao(pwd.value, conf.value, hintId);
        });
        conf.addEventListener('input', () => atualizarDicaConfirmacao(pwd.value, conf.value, hintId));
    };
    vincularChecklist('regSenha', 'regConfirmacaoSenha', 'regPwdRules', 'regMatchHint');
    vincularChecklist('novaSenhaInput', 'confirmacaoNovaSenhaInput', 'perfilPwdRules', 'perfilMatchHint');
    vincularChecklist('resetNovaSenha', 'resetConfirmacaoSenha', 'resetPwdRules', 'resetMatchHint');

    // Submit Login
    const formLogin = document.getElementById('formLogin');
    formLogin.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnSubmitLogin');
        btn.disabled = true;
        btn.textContent = 'Autenticando...';
        const emailDigitado = document.getElementById('loginEmail').value.trim();
        const manterConectado = Boolean(document.getElementById('loginManterConectado')?.checked);

        try {
            const data = await apiFetch('/auth/login', {
                method: 'POST',
                body: JSON.stringify({
                    email: emailDigitado,
                    senha: document.getElementById('loginSenha').value,
                    manterConectado
                })
            });

            if (data.requerDoisFatores && data.desafioToken) {
                state.pending2FaToken = data.desafioToken;
                state.pending2FaTipo = data.tipoDoisFatores || 'EMAIL';
                state.pending2FaManterConectado = manterConectado;
                document.getElementById('twoFaPromptText').textContent = state.pending2FaTipo === 'APP'
                    ? 'Abra seu aplicativo autenticador (Google Authenticator / Authy / Apple Senhas) e informe o código de 6 dígitos.'
                    : `Enviamos um código de segurança de 6 dígitos para ${data.email} (válido por 5 minutos).`;
                formLogin.reset();
                mostrarTelaAuth('2fa');
                showToast('Verificação em 2 fatores necessária para concluir o login.');
                return;
            }

            salvarSessao(data, manterConectado);
            formLogin.reset();
            const perfil = await apiFetch('/auth/me');
            if (perfil) sincronizarUsuarioEmStorage(perfil);
            mostrarTelaApp();
            showToast(`Bem-vindo(a), ${data.nome}!`);
            await atualizarTudo();
        } catch (err) {
            if (err.message?.startsWith('EMAIL_NAO_VERIFICADO:')) {
                const emailPendente = err.message.split(':')[1] || emailDigitado;
                showToast('Confirme seu e-mail com o código de 6 dígitos para entrar.', 'error');
                mostrarTelaAuth('verify', emailPendente);
            } else {
                showToast(err.message, 'error');
            }
        } finally {
            btn.disabled = false;
            btn.textContent = 'Entrar no Sistema';
        }
    });

    // Submit Cadastro
    const formRegister = document.getElementById('formRegister');
    formRegister.addEventListener('submit', async (e) => {
        e.preventDefault();
        const regSenhaEl = document.getElementById('regSenha');
        const regConfEl = document.getElementById('regConfirmacaoSenha');
        const senha = regSenhaEl.value;
        const confirmacao = regConfEl.value;
        definirErroCampo(regSenhaEl, '');
        definirErroCampo(regConfEl, '');
        if (!atualizarChecklistSenha(senha, 'regPwdRules')) {
            definirErroCampo(regSenhaEl, 'A senha precisa atender a todos os requisitos de segurança.');
            showToast('A senha precisa atender a todos os requisitos de segurança.', 'error');
            return;
        }
        if (senha !== confirmacao) {
            definirErroCampo(regConfEl, 'A confirmação de senha não coincide.');
            showToast('A confirmação de senha não coincide.', 'error');
            return;
        }
        const aceiteEl = document.getElementById('regAceiteTermos');
        if (!aceiteEl?.checked) {
            showToast('É necessário aceitar os Termos de Uso e a Política de Privacidade para criar uma conta.', 'error');
            aceiteEl?.focus();
            return;
        }
        const btn = document.getElementById('btnSubmitRegister');
        btn.disabled = true;
        btn.textContent = 'Criando conta...';
        try {
            const resp = await apiFetch('/auth/registrar', {
                method: 'POST',
                body: JSON.stringify({
                    nome: document.getElementById('regNome').value.trim(),
                    email: document.getElementById('regEmail').value.trim(),
                    senha,
                    confirmacaoSenha: confirmacao,
                    aceitarTermos: true,
                    versaoTermos: '2026-12'
                })
            });
            formRegister.reset();
            showToast(resp.mensagem, resp.emailEnviadoViaSmtp === false ? 'error' : 'success');
            mostrarTelaAuth('verify', resp.email);
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Criar Conta e Receber Código';
        }
    });

    // Verificação de E-mail
    document.getElementById('formVerifyEmail').addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnSubmitVerify');
        btn.disabled = true;
        btn.textContent = 'Validando...';
        try {
            const data = await apiFetch('/auth/verificar-email', {
                method: 'POST',
                body: JSON.stringify({
                    email: state.pendingVerifyEmail,
                    codigo: document.getElementById('inputCodigoVerificacao').value.trim()
                })
            });
            salvarSessao(data, false);
            document.getElementById('formVerifyEmail').reset();
            mostrarTelaApp();
            showToast(`E-mail confirmado! Bem-vindo(a), ${data.nome}!`);
            await atualizarTudo();
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Validar Código e Acessar';
        }
    });

    document.getElementById('btnResendCode')?.addEventListener('click', async () => {
        if (!state.pendingVerifyEmail) return;
        try {
            const resp = await apiFetch('/auth/reenviar-codigo', {
                method: 'POST',
                body: JSON.stringify({ email: state.pendingVerifyEmail })
            });
            showToast(resp.mensagem, resp.emailEnviadoViaSmtp === false ? 'error' : 'success');
        } catch (err) { showToast(err.message, 'error'); }
    });

    // 2FA Login e Minha Conta
    document.getElementById('btnVoltarLogin2Fa')?.addEventListener('click', () => {
        state.pending2FaToken = null;
        mostrarTelaAuth('login');
    });

    document.getElementById('formVerificar2Fa')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        if (!state.pending2FaToken) return mostrarTelaAuth('login');
        const btn = document.getElementById('btnSubmit2Fa');
        btn.disabled = true;
        btn.textContent = 'Verificando...';
        try {
            const manter = state.pending2FaManterConectado;
            const data = await apiFetch('/auth/verificar-2fa', {
                method: 'POST',
                body: JSON.stringify({
                    desafioToken: state.pending2FaToken,
                    codigo: document.getElementById('inputCodigo2Fa').value.trim(),
                    manterConectado: manter
                })
            });
            state.pending2FaToken = null;
            state.pending2FaTipo = null;
            state.pending2FaManterConectado = false;

            salvarSessao(data, manter);
            document.getElementById('formVerificar2Fa').reset();
            const perfil = await apiFetch('/auth/me');
            if (perfil) sincronizarUsuarioEmStorage(perfil);
            mostrarTelaApp();
            showToast(`Verificação 2FA concluída! Bem-vindo(a), ${data.nome}!`);
            await atualizarTudo();
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Confirmar e Entrar';
        }
    });

    document.getElementById('btnAtivar2FaEmail')?.addEventListener('click', async () => {
        const senhaInput = document.getElementById('twoFaSenhaAtualInput');
        definirErroCampo(senhaInput, '');
        if (!senhaInput?.value) {
            definirErroCampo(senhaInput, 'Digite sua senha atual acima para ativar o 2FA.');
            showToast('Digite sua senha atual acima para ativar o 2FA.', 'error');
            return;
        }
        try {
            const perfil = await apiFetch('/auth/2fa/ativar-email', {
                method: 'POST',
                body: JSON.stringify({ senhaAtual: senhaInput.value })
            });
            sincronizarUsuarioEmStorage(perfil);
            senhaInput.value = '';
            document.getElementById('boxSetupTotp')?.classList.add('hidden');
            atualizarDadosUsuarioNaTela();
            showToast('2FA via E-mail ativado com sucesso!');
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnIniciarTotp')?.addEventListener('click', async () => {
        try {
            const resp = await apiFetch('/auth/2fa/totp/iniciar', { method: 'POST' });
            document.getElementById('totpSecretCode').textContent = resp.segredo;
            document.getElementById('linkOtpAuth').href = resp.otpauthUri;
            document.getElementById('inputCodigoConfirmarTotp').value = '';
            document.getElementById('boxSetupTotp').classList.remove('hidden');
            showToast('Chave gerada! Cadastre no app autenticador e confirme com o código de 6 dígitos.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnCopiarSegredoTotp')?.addEventListener('click', async () => {
        const segredo = document.getElementById('totpSecretCode')?.textContent?.trim();
        if (!segredo || segredo === '---') return;
        try {
            await navigator.clipboard.writeText(segredo);
            showToast('Chave secreta copiada!');
        } catch (_) { showToast('Selecione e copie a chave manualmente.'); }
    });

    document.getElementById('btnConfirmarTotp')?.addEventListener('click', async () => {
        const senhaInput = document.getElementById('twoFaSenhaAtualInput');
        const codigoInput = document.getElementById('inputCodigoConfirmarTotp');
        const codigo = codigoInput?.value.trim() || '';
        definirErroCampo(senhaInput, '');
        definirErroCampo(codigoInput, '');
        if (!senhaInput?.value) {
            definirErroCampo(senhaInput, 'Digite sua senha atual acima para confirmar o 2FA.');
            showToast('Digite sua senha atual acima para confirmar o 2FA.', 'error');
            return;
        }
        if (!/^\d{6}$/.test(codigo)) {
            definirErroCampo(codigoInput, 'Informe o código de 6 dígitos do aplicativo autenticador.');
            showToast('Informe o código de 6 dígitos do aplicativo autenticador.', 'error');
            return;
        }
        try {
            const perfil = await apiFetch('/auth/2fa/totp/confirmar', {
                method: 'POST',
                body: JSON.stringify({ senhaAtual: senhaInput.value, codigo })
            });
            sincronizarUsuarioEmStorage(perfil);
            senhaInput.value = '';
            document.getElementById('inputCodigoConfirmarTotp').value = '';
            document.getElementById('boxSetupTotp')?.classList.add('hidden');
            atualizarDadosUsuarioNaTela();
            showToast('2FA via App Autenticador (TOTP) ativado!');
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnDesativar2Fa')?.addEventListener('click', async () => {
        const senhaInput = document.getElementById('twoFaSenhaAtualInput');
        definirErroCampo(senhaInput, '');
        if (!senhaInput?.value) {
            definirErroCampo(senhaInput, 'Digite sua senha atual acima para desativar o 2FA.');
            showToast('Digite sua senha atual acima para desativar o 2FA.', 'error');
            return;
        }
        const ok = await confirmarAcaoDestrutiva(
            'Desativar Verificação em 2 Fatores',
            'Sua conta deixará de exigir código de segurança no login. Deseja realmente desativar o 2FA?',
            'Desativar 2FA'
        );
        if (!ok) return;
        try {
            const perfil = await apiFetch('/auth/2fa/desativar', {
                method: 'POST',
                body: JSON.stringify({ senhaAtual: senhaInput.value })
            });
            sincronizarUsuarioEmStorage(perfil);
            senhaInput.value = '';
            document.getElementById('boxSetupTotp')?.classList.add('hidden');
            atualizarDadosUsuarioNaTela();
            showToast('Verificação em 2 fatores desativada.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    // Recuperação de Senha
    const recCanal = document.getElementById('recCanal');
    const recIdentificador = document.getElementById('recIdentificador');
    const recLabel = document.getElementById('recIdentificadorLabel');
    recCanal?.addEventListener('change', () => {
        const val = recCanal.value;
        if (val === 'TELEFONE') {
            recLabel.textContent = 'Telefone cadastrado';
            recIdentificador.type = 'tel';
            recIdentificador.placeholder = '(11) 99999-9999';
        } else if (val === 'EMAIL_RECUPERACAO') {
            recLabel.textContent = 'E-mail de recuperação';
            recIdentificador.type = 'email';
            recIdentificador.placeholder = 'secundario@dominio.com';
        } else {
            recLabel.textContent = 'E-mail principal';
            recIdentificador.type = 'email';
            recIdentificador.placeholder = 'nome@dominio.com';
        }
        recIdentificador.value = '';
    });

    document.getElementById('btnEsqueciSenha')?.addEventListener('click', () => {
        const emailLogin = document.getElementById('loginEmail')?.value.trim();
        if (emailLogin && recCanal?.value === 'EMAIL') recIdentificador.value = emailLogin;
        mostrarTelaAuth('forgot');
    });
    document.getElementById('btnVoltarLoginEsqueci')?.addEventListener('click', () => mostrarTelaAuth('login'));
    document.getElementById('btnTenhoTokenReset')?.addEventListener('click', () => mostrarTelaAuth('reset'));
    document.getElementById('btnVoltarLoginReset')?.addEventListener('click', () => mostrarTelaAuth('login'));

    document.getElementById('formEsqueciSenha')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnEnviarRecuperacao');
        btn.disabled = true;
        btn.textContent = 'Enviando...';
        try {
            const identificadorEnv = recIdentificador.value.trim();
            const resp = await apiFetch('/auth/esqueci-senha', {
                method: 'POST',
                body: JSON.stringify({ canal: recCanal.value, identificador: identificadorEnv })
            });
            const resetIdEl = document.getElementById('resetIdentificadorInput');
            if (resetIdEl) resetIdEl.value = identificadorEnv;
            showToast(resp.mensagem);
            mostrarTelaAuth('reset');
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Enviar Código / Link';
        }
    });

    document.getElementById('formRedefinirSenha')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const resetPwdEl = document.getElementById('resetNovaSenha');
        const resetConfEl = document.getElementById('resetConfirmacaoSenha');
        const novaSenha = resetPwdEl.value;
        const confirmacaoNovaSenha = resetConfEl.value;
        definirErroCampo(resetPwdEl, '');
        definirErroCampo(resetConfEl, '');
        if (!atualizarChecklistSenha(novaSenha, 'resetPwdRules')) {
            definirErroCampo(resetPwdEl, 'A nova senha precisa atender a todas as regras de segurança.');
            return showToast('A nova senha precisa atender a todas as regras de segurança.', 'error');
        }
        if (novaSenha !== confirmacaoNovaSenha) {
            definirErroCampo(resetConfEl, 'A confirmação da nova senha não coincide.');
            return showToast('A confirmação da nova senha não coincide.', 'error');
        }
        const btn = document.getElementById('btnConfirmarResetSenha');
        btn.disabled = true;
        btn.textContent = 'Redefinindo...';
        try {
            const identificadorReset = document.getElementById('resetIdentificadorInput')?.value.trim() || null;
            const resp = await apiFetch('/auth/redefinir-senha', {
                method: 'POST',
                body: JSON.stringify({
                    token: document.getElementById('resetTokenInput').value.trim(),
                    novaSenha,
                    confirmacaoNovaSenha,
                    identificador: identificadorReset
                })
            });
            document.getElementById('formRedefinirSenha').reset();
            showToast(resp.mensagem || 'Senha redefinida com sucesso!');
            mostrarTelaAuth('login');
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            btn.disabled = false;
            btn.textContent = 'Redefinir Senha';
        }
    });

    // Foto de Perfil (Canvas 256x256)
    const inputFotoPerfil = document.getElementById('inputFotoPerfil');
    document.getElementById('btnEscolherFoto')?.addEventListener('click', () => inputFotoPerfil.click());
    inputFotoPerfil?.addEventListener('change', (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        const reader = new FileReader();
        reader.onload = (ev) => {
            const img = new Image();
            img.onload = async () => {
                const canvas = document.createElement('canvas');
                canvas.width = 256;
                canvas.height = 256;
                const ctx = canvas.getContext('2d');
                const minSide = Math.min(img.width, img.height);
                ctx.drawImage(img, (img.width - minSide) / 2, (img.height - minSide) / 2, minSide, minSide, 0, 0, 256, 256);
                const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
                try {
                    const authAtualizado = await apiFetch('/auth/perfil', {
                        method: 'PUT',
                        body: JSON.stringify({ nome: state.user.nome, email: state.user.email, fotoPerfil: dataUrl })
                    });
                    salvarSessao(authAtualizado);
                    atualizarDadosUsuarioNaTela();
                    showToast('Foto de perfil atualizada.');
                } catch (err) { showToast(err.message, 'error'); }
                finally { inputFotoPerfil.value = ''; }
            };
            img.src = ev.target.result;
        };
        reader.readAsDataURL(file);
    });

    document.getElementById('btnRemoverFoto')?.addEventListener('click', async () => {
        const ok = await confirmarAcaoDestrutiva('Remover Foto de Perfil', 'Deseja voltar ao avatar com suas iniciais?', 'Remover Foto');
        if (!ok) return;
        try {
            const authAtualizado = await apiFetch('/auth/perfil', {
                method: 'PUT',
                body: JSON.stringify({ nome: state.user.nome, email: state.user.email, fotoPerfil: 'REMOVER' })
            });
            salvarSessao({ ...authAtualizado, fotoPerfil: null });
            atualizarDadosUsuarioNaTela();
            showToast('Foto de perfil removida.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    // Perfil & Alterar Senha & Excluir Conta
    document.getElementById('formAtualizarPerfil')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnSalvarPerfil');
        btn.disabled = true;
        try {
            const authAtualizado = await apiFetch('/auth/perfil', {
                method: 'PUT',
                body: JSON.stringify({
                    nome: document.getElementById('perfilInputNome').value.trim(),
                    email: document.getElementById('perfilInputEmail').value.trim(),
                    telefone: document.getElementById('perfilInputTelefone')?.value.trim() || '',
                    emailRecuperacao: document.getElementById('perfilInputEmailRecuperacao')?.value.trim() || ''
                })
            });
            if (!authAtualizado?.token) {
                resetarEstadoSessao();
                document.getElementById('navFamiliaBtn')?.classList.add('hidden');
                fecharSidebarMobile();
                mostrarTelaAuth('verify', authAtualizado.email);
                showToast('E-mail alterado! Confirme o código de 6 dígitos enviado para o novo endereço.');
                return;
            }
            const perfilAtualizado = await apiFetch('/auth/me');
            salvarSessao({ ...authAtualizado, ...perfilAtualizado });
            atualizarDadosUsuarioNaTela();
            showToast('Dados da conta atualizados.');
        } catch (err) { showToast(err.message, 'error'); }
        finally { btn.disabled = false; }
    });

    document.getElementById('formAlterarSenha')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const novaPwdEl = document.getElementById('novaSenhaInput');
        const confPwdEl = document.getElementById('confirmacaoNovaSenhaInput');
        const novaSenha = novaPwdEl.value;
        const confirmacaoNovaSenha = confPwdEl.value;
        definirErroCampo(novaPwdEl, '');
        definirErroCampo(confPwdEl, '');
        if (!atualizarChecklistSenha(novaSenha, 'perfilPwdRules')) {
            definirErroCampo(novaPwdEl, 'A nova senha precisa atender a todas as regras de segurança.');
            return showToast('A nova senha precisa atender a todas as regras de segurança.', 'error');
        }
        if (novaSenha !== confirmacaoNovaSenha) {
            definirErroCampo(confPwdEl, 'A confirmação da nova senha não coincide.');
            return showToast('A confirmação da nova senha não coincide.', 'error');
        }
        const btn = document.getElementById('btnAtualizarSenha');
        btn.disabled = true;
        try {
            await apiFetch('/auth/alterar-senha', {
                method: 'PUT',
                body: JSON.stringify({
                    senhaAtual: document.getElementById('senhaAtualInput').value,
                    novaSenha,
                    confirmacaoNovaSenha
                })
            });
            document.getElementById('formAlterarSenha').reset();
            showToast('Senha alterada com sucesso.');
        } catch (err) { showToast(err.message, 'error'); }
        finally { btn.disabled = false; }
    });

    document.getElementById('btnExportarMeusDados')?.addEventListener('click', async () => {
        const btn = document.getElementById('btnExportarMeusDados');
        if (btn) btn.disabled = true;
        try {
            const dados = await apiFetch('/auth/exportar-dados');
            const blob = new Blob([JSON.stringify(dados, null, 2)], { type: 'application/json;charset=utf-8' });
            const url = URL.createObjectURL(blob);
            const a = document.createElement('a');
            a.href = url;
            a.download = `financialfamily-meus-dados-${new Date().toISOString().slice(0, 10)}.json`;
            document.body.appendChild(a);
            a.click();
            a.remove();
            URL.revokeObjectURL(url);
            showToast('Seus dados foram exportados em JSON (LGPD Art. 18).');
        } catch (err) {
            showToast(err.message, 'error');
        } finally {
            if (btn) btn.disabled = false;
        }
    });

    document.getElementById('btnExcluirMinhaConta')?.addEventListener('click', async () => {
        const ok = await confirmarAcaoDestrutiva(
            'Excluir Conta Permanentemente',
            'ATENÇÃO: Todos os seus saldos, despesas e vínculos familiares serão apagados definitivamente. Deseja continuar?',
            'Excluir Minha Conta'
        );
        if (!ok) return;
        try {
            await apiFetch('/auth/conta', { method: 'DELETE' });
            limparSessao();
            showToast('Sua conta foi excluída permanentemente.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    // Família: Convite, Aceite por código, Switches Renda e Despesas
    document.getElementById('formEnviarConviteFamilia')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnEnviarConviteFamilia');
        btn.disabled = true;
        try {
            const input = document.getElementById('inputEmailConvidado');
            await apiFetch('/familia/convites', {
                method: 'POST',
                body: JSON.stringify({ emailConvidado: input.value.trim() })
            });
            input.value = '';
            showToast('Convite enviado com validade de 48h.');
            await carregarModuloFamilia();
        } catch (err) { showToast(err.message, 'error'); }
        finally { btn.disabled = false; }
    });

    document.getElementById('formAceitarConviteToken')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = document.getElementById('btnAceitarConviteToken');
        btn.disabled = true;
        try {
            const input = document.getElementById('inputTokenConvite');
            let token = input.value.trim();
            if (token.includes('convite=')) token = new URL(token).searchParams.get('convite') || token;
            await apiFetch('/familia/convites/aceitar', { method: 'POST', body: JSON.stringify({ token }) });
            input.value = '';
            showToast('Convite aceito com sucesso!');
            await carregarModuloFamilia();
            navegarPara('familia');
        } catch (err) { showToast(err.message, 'error'); }
        finally { btn.disabled = false; }
    });

    document.getElementById('chkCompartilharMinhaRenda')?.addEventListener('change', async (e) => {
        const compartilhar = e.target.checked;
        try {
            await apiFetch('/familia/compartilhar-renda', { method: 'PATCH', body: JSON.stringify({ compartilhar }) });
            showToast(compartilhar ? 'Sua renda agora entra na soma familiar.' : 'Sua renda foi ocultada da soma familiar.');
            await carregarModuloFamilia();
        } catch (err) {
            e.target.checked = !compartilhar;
            showToast(err.message, 'error');
        }
    });

    document.getElementById('chkCompartilharMinhasDespesas')?.addEventListener('change', async (e) => {
        const compartilhar = e.target.checked;
        try {
            await apiFetch('/familia/compartilhar-despesas', { method: 'PATCH', body: JSON.stringify({ compartilhar }) });
            showToast(compartilhar ? 'Suas despesas agora aparecem no consolidado familiar.' : 'Suas despesas foram ocultadas do consolidado familiar.');
            await carregarModuloFamilia();
        } catch (err) {
            e.target.checked = !compartilhar;
            showToast(err.message, 'error');
        }
    });

    // Modais de Despesa e Receita
    const modalDespesa = document.getElementById('modalDespesa');
    document.getElementById('btnNovaDespesa')?.addEventListener('click', () => {
        document.getElementById('formDespesa').reset();
        document.getElementById('despesaId').value = '';
        document.getElementById('modalDespesaTitulo').textContent = 'Nova Despesa';
        document.getElementById('despesaMes').value = state.mesAtual;
        document.getElementById('despesaAno').value = state.anoAtual;
        document.getElementById('despesaTotalParcelas').value = '1';
        document.getElementById('despesaIsFixa').disabled = false;
        document.getElementById('grupoParcelamentoWrap')?.classList.remove('hidden');
        atualizarPreviaParcelamento();
        abrirModalAcessivel(modalDespesa, document.getElementById('despesaDescricao'));
    });
    ['despesaIsFixa', 'despesaTotalParcelas', 'despesaValor', 'despesaMes', 'despesaAno'].forEach(elId => {
        document.getElementById(elId)?.addEventListener('input', atualizarPreviaParcelamento);
        document.getElementById(elId)?.addEventListener('change', atualizarPreviaParcelamento);
    });
    const fecharDespesa = () => fecharModalAcessivel(modalDespesa);
    document.getElementById('btnFecharModalDespesa')?.addEventListener('click', fecharDespesa);
    document.getElementById('btnCancelarDespesa')?.addEventListener('click', fecharDespesa);

    document.getElementById('formDespesa')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const id = document.getElementById('despesaId').value;
        const valor = parseValorMonetario(document.getElementById('despesaValor').value);
        if (!Number.isFinite(valor) || valor <= 0) {
            showToast('Informe um valor válido maior que zero (ex.: 150,00 ou 1.500,00).', 'error');
            document.getElementById('despesaValor')?.focus();
            return;
        }
        const totalParcelas = id ? 1 : Math.max(1, Number(document.getElementById('despesaTotalParcelas').value || 1));
        const payload = {
            descricao: document.getElementById('despesaDescricao').value.trim(),
            valor,
            mes: document.getElementById('despesaMes').value,
            ano: Number(document.getElementById('despesaAno').value),
            dataVencimento: isoToBrDate(document.getElementById('despesaDataVencimento').value),
            isFixa: document.getElementById('despesaIsFixa').checked,
            categoria: document.getElementById('despesaCategoria').value.trim() || 'Outros',
            ...(id ? {} : { totalParcelas })
        };
        try {
            if (id) {
                await apiFetch(`/despesas/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
                showToast('Despesa atualizada.');
            } else {
                await apiFetch('/despesas', { method: 'POST', body: JSON.stringify(payload) });
                showToast(totalParcelas > 1
                    ? `Despesa parcelada cadastrada (${totalParcelas} parcelas).`
                    : 'Despesa cadastrada.');
            }
            fecharDespesa();
            await atualizarTudo();
        } catch (err) { showToast(err.message, 'error'); }
    });

    const modalSaldo = document.getElementById('modalSaldo');
    document.getElementById('btnNovoSaldo')?.addEventListener('click', () => {
        saldoRecebidaAlteradaManual = false;
        document.getElementById('formSaldo').reset();
        document.getElementById('saldoId').value = '';
        document.getElementById('modalSaldoTitulo').textContent = 'Nova Receita';
        document.getElementById('saldoMes').value = state.mesAtual;
        document.getElementById('saldoAno').value = state.anoAtual;
        document.getElementById('saldoTotalParcelas').value = '1';
        const chkFixa = document.getElementById('saldoIsFixa');
        chkFixa.disabled = false;
        chkFixa.checked = false;
        document.getElementById('saldoIsRecebida').checked = true;
        document.getElementById('grupoSaldoParcelamentoWrap')?.classList.remove('hidden');
        atualizarPreviaParcelamentoSaldo();
        abrirModalAcessivel(modalSaldo, document.getElementById('saldoDescricao'));
    });
    document.getElementById('saldoIsRecebida')?.addEventListener('change', () => {
        saldoRecebidaAlteradaManual = true;
    });
    ['saldoIsFixa', 'saldoTotalParcelas', 'saldoValor', 'saldoMes', 'saldoAno'].forEach(elId => {
        document.getElementById(elId)?.addEventListener('input', atualizarPreviaParcelamentoSaldo);
        document.getElementById(elId)?.addEventListener('change', atualizarPreviaParcelamentoSaldo);
    });
    const fecharSaldo = () => fecharModalAcessivel(modalSaldo);
    document.getElementById('btnFecharModalSaldo')?.addEventListener('click', fecharSaldo);
    document.getElementById('btnCancelarSaldo')?.addEventListener('click', fecharSaldo);

    document.getElementById('formSaldo')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const id = document.getElementById('saldoId').value;
        const valor = parseValorMonetario(document.getElementById('saldoValor').value);
        if (!Number.isFinite(valor) || valor <= 0) {
            showToast('Informe um valor válido maior que zero (ex.: 3.500,00).', 'error');
            document.getElementById('saldoValor')?.focus();
            return;
        }
        const wrapParcelasOculto = document.getElementById('grupoSaldoParcelamentoWrap')?.classList.contains('hidden');
        const totalParcelas = wrapParcelasOculto
            ? 1
            : Math.max(1, Number(document.getElementById('saldoTotalParcelas').value || 1));
        const payload = {
            descricao: document.getElementById('saldoDescricao').value.trim(),
            valor,
            mes: document.getElementById('saldoMes').value,
            ano: Number(document.getElementById('saldoAno').value),
            isFixa: document.getElementById('saldoIsFixa').checked,
            isRecebida: document.getElementById('saldoIsRecebida').checked,
            ...(wrapParcelasOculto ? {} : { totalParcelas })
        };
        try {
            if (id) {
                await apiFetch(`/saldos/${id}`, { method: 'PUT', body: JSON.stringify(payload) });
                showToast(totalParcelas > 1
                    ? `Receita parcelada em ${totalParcelas} meses.`
                    : 'Receita atualizada.');
            } else {
                await apiFetch('/saldos', { method: 'POST', body: JSON.stringify(payload) });
                showToast(totalParcelas > 1
                    ? `Receita parcelada cadastrada (${totalParcelas} meses).`
                    : 'Receita cadastrada.');
            }
            fecharSaldo();
            await atualizarTudo();
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnFecharGuiaBoasVindas')?.addEventListener('click', fecharGuiaBoasVindas);
    document.getElementById('btnConcluirGuiaBoasVindas')?.addEventListener('click', fecharGuiaBoasVindas);
    document.getElementById('btnAbrirGuiaRapido')?.addEventListener('click', () => abrirGuiaBoasVindas(true));

    document.getElementById('btnFecharIosInstall')?.addEventListener('click', () => {
        localStorage.setItem('ff_ios_install_dismissed', '1');
        document.getElementById('iosInstallBanner')?.classList.add('hidden');
    });

    if ('serviceWorker' in navigator) {
        navigator.serviceWorker.register('/sw.js').catch(() => {});
    }

    document.getElementById('btnGerarCodigoTelegram')?.addEventListener('click', async () => {
        try {
            await apiFetch('/mensageria/vincular?notificarVencimentos=true', { method: 'POST' });
            await carregarStatusMensageria();
            showToast('Código gerado! Envie no Telegram para vincular seu celular.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnTestarTelegram')?.addEventListener('click', async () => {
        try {
            const resp = await apiFetch('/mensageria/testar', { method: 'POST' });
            showToast(resp?.enviado ? 'Mensagem de teste enviada ao seu Telegram!' : 'Não foi possível enviar o teste.', resp?.enviado ? 'success' : 'error');
        } catch (err) { showToast(err.message, 'error'); }
    });

    document.getElementById('btnDesvincularTelegram')?.addEventListener('click', async () => {
        try {
            await apiFetch('/mensageria/vincular', { method: 'DELETE' });
            await carregarStatusMensageria();
            showToast('Vínculo de alertas removido.');
        } catch (err) { showToast(err.message, 'error'); }
    });

    // Consentimento & Preferências de Cookies
    const cookieBanner = document.getElementById('cookieBanner');
    const modalCookies = document.getElementById('modalCookies');
    const chkCookiePreferencia = document.getElementById('chkCookiePreferencia');

    const aplicarPreferenciaCookies = (tipo) => {
        setCookie(COOKIE_CONSENT_NAME, tipo);
        if (tipo !== 'all') {
            localStorage.removeItem(STORAGE_KEEP_LOGGED_KEY);
            localStorage.removeItem(STORAGE_TOKEN_KEY);
            localStorage.removeItem(STORAGE_USER_KEY);
        }
        cookieBanner?.classList.add('hidden');
        fecharModalAcessivel(modalCookies);
        showToast(tipo === 'all' ? 'Preferências salvas: todos os cookies habilitados.' : 'Preferências salvas: apenas cookies essenciais ativos.');
    };

    if (!obterConsentimentoCookies()) cookieBanner?.classList.remove('hidden');

    const abrirModalCookies = () => {
        if (chkCookiePreferencia) chkCookiePreferencia.checked = obterConsentimentoCookies() === 'all';
        abrirModalAcessivel(modalCookies, chkCookiePreferencia);
    };

    ['btnAbrirCookiesAuth', 'btnAbrirCookiesHero', 'btnAbrirCookiesConta', 'btnAbrirCookiesFooter', 'btnCookiePersonalizar'].forEach(id => {
        document.getElementById(id)?.addEventListener('click', abrirModalCookies);
    });
    document.getElementById('btnFecharCookies')?.addEventListener('click', () => fecharModalAcessivel(modalCookies));
    document.getElementById('btnCookieEssenciais')?.addEventListener('click', () => aplicarPreferenciaCookies('essential'));
    document.getElementById('btnCookieAceitarTodos')?.addEventListener('click', () => aplicarPreferenciaCookies('all'));
    document.getElementById('btnSalvarCookiesEssenciais')?.addEventListener('click', () => aplicarPreferenciaCookies('essential'));
    document.getElementById('btnSalvarCookiesTodos')?.addEventListener('click', () => {
        aplicarPreferenciaCookies(chkCookiePreferencia?.checked ? 'all' : 'essential');
    });

    // Parâmetros da URL via fragmento (#resetToken= ou #convite=, com fallback para query string legada) e restauração segura via HttpOnly
    const hashRaw = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : '';
    const hashParams = new URLSearchParams(hashRaw);
    const urlParams = new URLSearchParams(window.location.search);
    const tokenConviteUrl = hashParams.get('convite') || urlParams.get('convite');
    const resetTokenUrl = hashParams.get('resetToken') || urlParams.get('resetToken');
    if (tokenConviteUrl) {
        document.getElementById('inputTokenConvite').value = tokenConviteUrl;
        window.history.replaceState({}, document.title, window.location.pathname);
    }

    if (resetTokenUrl) {
        document.getElementById('resetTokenInput').value = resetTokenUrl;
        window.history.replaceState({}, document.title, window.location.pathname);
        mostrarTelaAuth('reset');
        return;
    }

    const manterConectadoLocal = localStorage.getItem(STORAGE_KEEP_LOGGED_KEY) === 'true';
    if (!state.token && manterConectadoLocal) {
        try {
            const authRestaurado = await apiFetch('/auth/sessao');
            if (authRestaurado?.token) {
                salvarSessao(authRestaurado, true);
            }
        } catch (_) {
            localStorage.removeItem(STORAGE_KEEP_LOGGED_KEY);
        }
    }

    if (state.token) {
        try {
            const perfil = await apiFetch('/auth/me');
            if (perfil) {
                sincronizarUsuarioEmStorage(perfil);
                mostrarTelaApp();
                await atualizarTudo();
                if (tokenConviteUrl) navegarPara('account', 'familia');
                return;
            }
        } catch (_) {
            limparSessao();
        }
    } else {
        mostrarTelaAuth('login');
    }
});
