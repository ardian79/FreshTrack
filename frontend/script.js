const $ = id => document.getElementById(id);
const today = () => new Date().toISOString().split('T')[0];
const esc = s => String(s ?? '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
const escHtml = s => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const TOKEN_KEY = 'freshtrack_token', PAGE_KEY = 'freshtrack_page';
const ROLE_PAGES = { AdminGudang: ['dashboard', 'input', 'prioritas', 'riwayat', 'komoditas', 'lahan', 'users'], PetugasLapangan: ['input', 'panen-saya'] };
const charts = {};
let toastTimer, confirmResolver = null, currentUser = null, cachedKomoditas = [], cachedLahan = [];

const DD_OPT = 'px-3.5 py-2 text-sm text-slate-700 hover:bg-emerald-50 hover:text-emerald-800 cursor-pointer transition-colors';
const BADGE = {
    Kritis: ['bg-red-50 text-red-700 ring-red-600/20', 'bg-red-600'],
    Cukup: ['bg-amber-50 text-amber-800 ring-amber-600/20', 'bg-amber-500'],
    Segar: ['bg-emerald-50 text-emerald-800 ring-emerald-600/20', 'bg-emerald-600']
};
const ICON = {
    edit: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z"/></svg>',
    trash: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"/></svg>',
    key: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z"/></svg>',
    ban: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M18.364 18.364A9 9 0 005.636 5.636m12.728 12.728A9 9 0 015.636 5.636m12.728 12.728L5.636 5.636"/></svg>',
    check: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z"/></svg>'
};

const BULAN = ['Semua Bulan', 'Januari', 'Februari', 'Maret', 'April', 'Mei', 'Juni', 'Juli', 'Agustus', 'September', 'Oktober', 'November', 'Desember'];
const STATUS_OPTS = ['Semua Status', 'Kritis', 'Cukup', 'Segar'];
const DROPDOWNS = ['dd-komoditas', 'dd-lahan', 'dd-prioritas-lahan', 'dd-riwayat-lahan', 'dd-bulan', 'dd-status'];
const DD_INPUT = { komoditas: 'komoditas', lahan: 'lahan-id', 'prioritas-lahan': 'filter-prioritas-lahan', 'riwayat-lahan': 'filter-riwayat-lahan', bulan: 'filter-bulan', status: 'filter-status' };

function notify(msg, isError = false) {
    const el = $('toast');
    el.textContent = msg;
    el.className = `fixed bottom-20 md:bottom-6 right-4 md:right-6 z-50 max-w-sm text-sm font-medium px-4 py-3 rounded-xl shadow-lg border ${
        isError ? 'bg-red-700 text-white border-red-600' : 'bg-slate-900 text-white border-slate-700/60'
    }`;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add('hidden'), 3200);
}

const setErr = (id, msg = '', focusId) => {
    const el = $(id);
    if (!el) return msg && notify(msg, true);
    el.textContent = msg;
    el.classList.toggle('hidden', !msg);
    if (msg && focusId) $(focusId)?.focus();
};

const safeLoad = (fn, fallback) => async () => {
    try { await fn(); } catch (e) { notify(e.message || fallback, true); }
};

function validatePanen(komoditasId, lahanId, berat, tanggal, beratId, tanggalId) {
    if (!komoditasId || isNaN(komoditasId)) return ['Silakan pilih komoditas terlebih dahulu.'];
    if (!lahanId || isNaN(lahanId)) return ['Silakan pilih asal lahan terlebih dahulu.'];
    if (isNaN(berat) || berat <= 0) return ['Berat panen harus lebih dari 0 Kg.', beratId];
    if (!tanggal) return ['Tanggal panen wajib diisi.', tanggalId];
    if (tanggal > today()) return ['Tanggal panen tidak boleh melebihi hari ini.', tanggalId];
    return null;
}

function validateKomoditas(nama, umur, namaId, umurId) {
    if (!nama) return ['Nama komoditas tidak boleh kosong.', namaId];
    if (nama.length > 100) return ['Nama komoditas maksimal 100 karakter.', namaId];
    if (isNaN(umur) || umur < 1 || umur > 365) return ['Umur simpan harus antara 1 sampai 365 hari.', umurId];
    return null;
}

function validateLahan(nama, namaId) {
    if (!nama) return ['Nama lahan tidak boleh kosong.', namaId];
    if (nama.length > 100) return ['Nama lahan maksimal 100 karakter.', namaId];
    return null;
}

async function api(url, body, method = body !== undefined ? 'POST' : 'GET', skipAuthRedirect = false) {
    const headers = {};
    const token = localStorage.getItem(TOKEN_KEY);
    if (token) headers['Authorization'] = `Bearer ${token}`;
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    let res;
    try {
        res = await fetch(url, body !== undefined ? { method, headers, body: JSON.stringify(body) } : { method, headers });
    } catch {
        throw new Error('Tidak dapat terhubung ke server. Pastikan server backend sedang berjalan.');
    }
    if (res.status === 401 && !skipAuthRedirect) {
        localStorage.removeItem(TOKEN_KEY);
        currentUser = null;
        showLoginView();
    }
    if (!res.ok) {
        const txt = await res.text();
        let msg = 'Terjadi kesalahan pada server.';
        try { msg = JSON.parse(txt).pesan || msg; } catch {
            if (txt && txt.length < 180 && !txt.includes('<html')) msg = txt;
        }
        throw new Error(msg);
    }
    return res.json();
}

const badgeStatus = s => {
    const [cls, dot] = BADGE[s] || BADGE.Segar;
    return `<span class="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ring-1 ring-inset ${cls}"><span class="w-1.5 h-1.5 rounded-full ${dot} mr-1.5"></span>${BADGE[s] ? s : 'Segar'}</span>`;
};

const pill = (cls, label) => `<span class="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${cls}">${label}</span>`;
const emptyState = (pesan, cols = 7, withImg = true) => `<tr><td colspan="${cols}" class="px-5 py-12 text-center bg-slate-50/40">
    ${withImg ? `<img src="./images/assets/empty.webp" alt="Kosong" class="w-20 h-20 mx-auto mb-3 opacity-55 grayscale" onerror="this.src='https://placehold.co/100x100/e2e8f0/94a3b8?text=Empty'">` : ''}
    <p class="text-slate-500 text-sm">${escHtml(pesan)}</p></td></tr>`;
const formatDate = d => d ? new Date(d).toLocaleDateString('id-ID', { year: 'numeric', month: 'short', day: 'numeric' }) : '-';
const openModal = (id, focusId) => {
    const modal = $(id);
    modal.querySelectorAll('[role="alert"]').forEach(el => { el.textContent = ''; el.classList.add('hidden'); });
    modal.classList.remove('hidden');
    if (focusId) setTimeout(() => $(focusId)?.focus(), 80);
};
const closeModal = id => $(id).classList.add('hidden');

function resolveConfirm(ok) {
    closeModal('modal-konfirmasi');
    if (confirmResolver) { confirmResolver(ok); confirmResolver = null; }
}

function askConfirm(title, message, okLabel = 'Hapus') {
    if (confirmResolver) resolveConfirm(false);
    $('confirm-title').textContent = title;
    $('confirm-desc').textContent = message;
    $('confirm-ok').textContent = okLabel;
    openModal('modal-konfirmasi', 'confirm-cancel');
    return new Promise(resolve => { confirmResolver = resolve; });
}
const actionBtn = (hoverCls, fn, label, icon) => `<button type="button" class="w-8 h-8 text-slate-500 ${hoverCls} rounded-lg transition-colors flex items-center justify-center cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600" onclick="${fn}" title="${escHtml(label)}" aria-label="${escHtml(label)}">${icon}</button>`;

const renderKpiCards = (id, cards) => {
    $(id).innerHTML = cards.map(([t, v, dot, vc]) =>
        `<div class="bg-white rounded-xl border border-slate-200/80 shadow-sm p-4 sm:p-5">
            <p class="text-xs font-semibold text-slate-500 uppercase tracking-wider flex items-center gap-2 mb-2"><span class="w-2 h-2 rounded-full ${dot}" aria-hidden="true"></span>${t}</p>
            <p class="text-2xl sm:text-3xl font-bold tracking-tight tabular-nums ${vc}">${v}</p>
        </div>`
    ).join('');
};

const renderLahanDd = (listId, tipe, data, includeAll) => {
    const el = $(listId);
    if (!el) return;
    const rows = includeAll ? [`<li class="${DD_OPT}" role="option" onclick="selectOption('${tipe}', '', 'Semua Lahan')">Semua Lahan</li>`] : [];
    el.innerHTML = rows.concat(data.map(l => `<li class="${DD_OPT}" role="option" onclick="selectOption('${tipe}', '${l.id}', '${esc(l.nama)}')">${escHtml(l.nama)}</li>`)).join('');
};

const resetDd = (inputId, textId, placeholder) => {
    $(inputId).value = '';
    $(textId).textContent = placeholder;
    $(textId).classList.add('text-slate-500');
};

function setDd(id, open) {
    $(id)?.classList.toggle('hidden', !open);
    $(`${id}-container`)?.querySelector('button')?.setAttribute('aria-expanded', String(open));
}

function showLoginView() {
    $('login-view').classList.remove('hidden');
    $('app-shell').classList.add('hidden');
    $('login-error').classList.add('hidden');
    $('login-password').value = '';
    setTimeout(() => $('login-username')?.focus(), 50);
}

function togglePasswordVisibility() {
    const input = $('login-password'), hidden = input.type === 'password';
    input.type = hidden ? 'text' : 'password';
    $('icon-eye-open').classList.toggle('hidden', hidden);
    $('icon-eye-closed').classList.toggle('hidden', !hidden);
}

function applyRoleUI(user) {
    currentUser = user;
    $('user-name').textContent = user.namaLengkap;
    $('user-role').textContent = user.role === 'AdminGudang' ? 'Admin Gudang' : 'Petugas Lapangan';
    document.querySelectorAll('[data-roles]').forEach(el => {
        el.classList.toggle('hidden', !el.dataset.roles.split(',').map(r => r.trim()).includes(user.role));
    });
    $('login-view').classList.add('hidden');
    $('app-shell').classList.remove('hidden');
}

function logout() {
    localStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(PAGE_KEY);
    currentUser = null;
    showLoginView();
    notify('Anda telah keluar dari sistem.');
}

function showPage(pageId) {
    sessionStorage.setItem(PAGE_KEY, pageId);
    document.querySelectorAll('.page').forEach(el => el.classList.toggle('hidden', el.id !== `page-${pageId}`));
    const syncNav = (sel, prefix, onCls, offCls) => document.querySelectorAll(sel).forEach(el => {
        const active = el.id === `${prefix}-${pageId}`;
        onCls.forEach(c => el.classList.toggle(c, active));
        offCls.forEach(c => el.classList.toggle(c, !active));
        active ? el.setAttribute('aria-current', 'page') : el.removeAttribute('aria-current');
    });
    syncNav('.nav-btn', 'btn', ['bg-white', 'text-emerald-900', 'font-semibold', 'shadow-sm'], ['text-white', 'font-medium', 'hover:bg-emerald-800/80']);
    syncNav('.mobile-nav', 'm-btn', ['text-emerald-700', 'font-semibold'], ['text-slate-500', 'font-medium']);

    const loaders = {
        dashboard: loadDashboard,
        input: () => Promise.all([loadKomoditasOptions(), loadLahanOptions()]),
        'panen-saya': () => Promise.all([loadPanenSaya(), loadKomoditasOptions(), loadLahanOptions()]),
        prioritas: () => Promise.all([loadPrioritas(), loadKomoditasOptions(), loadLahanOptions()]),
        riwayat: () => Promise.all([loadRiwayat(), loadLahanOptions()]),
        komoditas: loadKomoditasOptions,
        lahan: loadLahanOptions,
        users: loadUsers
    };
    loaders[pageId]?.();
}

function renderChart(id, cfg) {
    charts[id]?.destroy();
    charts[id] = new Chart($(id).getContext('2d'), cfg);
}

function wrapLabel(label) {
    if (label.length <= 15) return label;
    return label.split(' ').reduce((lines, w) => {
        const last = lines.length - 1;
        if (last >= 0 && lines[last].length + w.length + 1 <= 15) lines[last] += ' ' + w;
        else lines.push(w);
        return lines;
    }, []);
}

const loadDashboard = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const res = await api('/api/dashboard');
    $('dash-total-berat').textContent = parseFloat(res.totalBeratGudang || 0).toFixed(1);
    $('dash-total-batch').textContent = res.totalBatchGudang;
    $('dash-rekap-segar').textContent = res.rekapSegar;
    $('dash-rekap-cukup').textContent = res.rekapCukup;
    $('dash-rekap-kritis').textContent = res.rekapKritis;

    $('box-early-warning').classList.toggle('hidden', !(res.totalKritis > 0));
    if (res.totalKritis > 0) {
        const t = res.batchTertua;
        const detail = t ? `, paling mendesak ${t.komoditas} dari ${t.lahan} dengan sisa ${t.sisaUmur} hari` : '';
        $('warning-kritis').textContent = `Terdapat ${res.totalKritis} batch kritis${detail}. Segera lakukan distribusi.`;
    }

    $('tabel-dash-prioritas').innerHTML = res.prioritasSingkat?.length
        ? res.prioritasSingkat.map(b => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(b.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(b.lahan)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${b.berat} Kg</td>
                <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${b.sisaUmur} Hari</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(b.status)}</td>
            </tr>`).join('')
        : emptyState('Gudang kosong, belum ada batch aktif.', 5);

    const tooltip = { backgroundColor: '#0f172a', titleFont: { family: 'Inter', size: 12 }, bodyFont: { family: 'Inter', size: 12 }, padding: 10, cornerRadius: 8 };
    renderChart('chartKesegaran', {
        type: 'doughnut',
        data: { labels: ['Segar', 'Cukup', 'Kritis'], datasets: [{ data: [res.rekapSegar, res.rekapCukup, res.rekapKritis], backgroundColor: ['#059669', '#d97706', '#dc2626'], borderColor: '#ffffff', borderWidth: 2, hoverOffset: 4 }] },
        options: { responsive: true, maintainAspectRatio: false, cutout: '72%', plugins: { tooltip, legend: { position: 'bottom', labels: { usePointStyle: true, pointStyle: 'circle', boxWidth: 7, padding: 14, color: '#475569', font: { family: 'Inter', size: 12, weight: '500' } } } } }
    });

    const vol = res.volumeKomoditas || [], rawLabels = vol.map(i => i.komoditas);
    $('chartPrioritasWrapper').style.width = $('chartPrioritas').style.width = `${Math.max(rawLabels.length * 105, 520)}px`;
    renderChart('chartPrioritas', {
        type: 'bar',
        data: { labels: rawLabels.map(wrapLabel), datasets: [{ label: 'Total Berat (Kg)', data: vol.map(i => i.totalBerat), backgroundColor: '#059669', hoverBackgroundColor: '#047857', borderRadius: { topLeft: 6, topRight: 6 }, maxBarThickness: 34 }] },
        options: {
            responsive: true, maintainAspectRatio: false,
            plugins: { legend: { display: false }, tooltip: { ...tooltip, callbacks: { title: c => rawLabels[c[0].dataIndex], label: c => ` Total: ${c.raw.toFixed(1)} Kg` } } },
            scales: {
                y: { beginAtZero: true, border: { display: false }, grid: { color: '#f1f5f9' }, ticks: { color: '#64748b', font: { family: 'Inter', size: 11 } } },
                x: { border: { display: false }, grid: { display: false }, ticks: { color: '#334155', font: { family: 'Inter', size: 11, weight: '500' }, maxRotation: 0, minRotation: 0, autoSkip: false, padding: 6 } }
            }
        }
    });
}, 'Gagal memuat data dashboard.');

const loadKomoditasOptions = safeLoad(async () => {
    const data = await api('/api/komoditas');
    cachedKomoditas = data;
    $('dd-komoditas-list').innerHTML = data.map(k =>
        `<li class="${DD_OPT}" role="option" onclick="selectOption('komoditas', '${k.id}', '${esc(k.nama)} (${k.umur} Hari)')">${escHtml(k.nama)} <span class="text-slate-400">(${k.umur} Hari)</span></li>`
    ).join('');
    if ($('edit-komoditas')) $('edit-komoditas').innerHTML = data.map(k => `<option value="${k.id}">${escHtml(k.nama)} (${k.umur} Hari)</option>`).join('');
    if ($('tabel-komoditas')) {
        $('tabel-komoditas').innerHTML = data.length
            ? data.map(k => `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(k.nama)}</td>
                    <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${k.umur} Hari</td>
                    <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editKomoditas(${k.id}, '${esc(k.nama)}', ${k.umur})`, 'Edit komoditas', ICON.edit)}
                        ${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusKomoditas(${k.id})`, 'Hapus komoditas', ICON.trash)}
                    </div></td></tr>`).join('')
            : emptyState('Belum ada master komoditas.', 3, false);
    }
}, 'Gagal memuat daftar komoditas.');

const loadLahanOptions = safeLoad(async () => {
    const data = await api('/api/lahan');
    cachedLahan = data;
    renderLahanDd('dd-lahan-list', 'lahan', data, false);
    renderLahanDd('dd-prioritas-lahan-list', 'prioritas-lahan', data, true);
    renderLahanDd('dd-riwayat-lahan-list', 'riwayat-lahan', data, true);
    if ($('edit-lahan')) $('edit-lahan').innerHTML = data.map(l => `<option value="${l.id}">${escHtml(l.nama)}</option>`).join('');
    if ($('tabel-lahan')) {
        $('tabel-lahan').innerHTML = data.length
            ? data.map(l => `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(l.nama)}</td>
                    <td class="px-5 py-3.5 text-center">${pill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Aktif')}</td>
                    <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editLahan(${l.id}, '${esc(l.nama)}')`, 'Edit lahan', ICON.edit)}
                        ${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusLahan(${l.id})`, 'Hapus lahan', ICON.trash)}
                    </div></td></tr>`).join('')
            : emptyState('Belum ada master lahan.', 3, false);
    }
}, 'Gagal memuat daftar lahan.');

const loadPanenSaya = safeLoad(async () => {
    const res = await api('/api/panen/saya');
    renderKpiCards('rekap-panen-saya', [
        ['Total Input Saya', `${res.totalInput} <span class="text-sm font-medium text-slate-500">Batch</span>`, 'bg-slate-400', 'text-slate-900'],
        ['Total Berat', `${parseFloat(res.totalBerat || 0).toFixed(1)} <span class="text-sm font-medium text-slate-500">Kg</span>`, 'bg-emerald-600', 'text-slate-900'],
        ['Di Gudang', res.diGudang || 0, 'bg-amber-500', 'text-amber-700'],
        ['Sudah Dikirim', res.sudahDikirim || 0, 'bg-emerald-600', 'text-emerald-700']
    ]);

    const items = res.items || [];
    $('tabel-panen-saya').innerHTML = items.length
        ? items.map(i => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(i.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(i.lahan)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${i.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(i.tanggalPanen)}</td>
                <td class="px-5 py-3.5 text-center">${i.sudahDikirim ? pill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Sudah Dikirim') : pill('bg-amber-50 text-amber-800 ring-1 ring-inset ring-amber-600/20', 'Di Gudang')}</td>
                <td class="px-5 py-3.5 text-center whitespace-nowrap">${i.sudahDikirim ? '<span class="text-xs text-slate-400 font-medium">Terkunci</span>' : `<div class="flex items-center justify-center gap-1">${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editPrioritas(${i.idPanen}, ${i.komoditasId}, ${i.lahanId}, ${i.berat}, '${i.tanggalPanen}')`, 'Edit panen', ICON.edit)}${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusPrioritas(${i.idPanen})`, 'Hapus panen', ICON.trash)}</div>`}</td>
            </tr>`).join('')
        : emptyState('Anda belum mencatat data panen. Silakan catat melalui menu Input Panen.', 6, false);
}, 'Gagal memuat data panen Anda.');

const loadPrioritas = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const lahanId = $('filter-prioritas-lahan')?.value;
    const data = await api(lahanId ? `/api/prioritas?lahanId=${encodeURIComponent(lahanId)}` : '/api/prioritas');
    $('tabel-prioritas').innerHTML = data.length
        ? data.map(i => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(i.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(i.lahan)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(i.diinputOleh || '-')}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${i.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(i.tanggalPanen)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${i.sisaUmur} Hari</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(i.status)}</td>
                <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1.5">
                    <button type="button" class="h-8 px-3 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold rounded-lg transition-colors cursor-pointer" onclick="kirimBarang(${i.idBatch}, '${esc(i.komoditas)}')">Kirim</button>
                    ${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editPrioritas(${i.idPanen}, ${i.komoditasId}, ${i.lahanId}, ${i.berat}, '${i.tanggalPanen}')`, 'Edit panen', ICON.edit)}
                    ${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusPrioritas(${i.idPanen})`, 'Hapus panen', ICON.trash)}
                </div></td></tr>`).join('')
        : emptyState('Seluruh komoditas telah terdistribusi dengan baik.', 8);
}, 'Gagal memuat antrean distribusi.');

const loadRiwayat = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const q = new URLSearchParams();
    const bulan = $('filter-bulan').value, status = $('filter-status').value, tujuan = $('filter-tujuan').value, lahanId = $('filter-riwayat-lahan').value;
    if (bulan) q.set('bulan', parseInt(bulan));
    if (status) q.set('status', status);
    if (tujuan) q.set('tujuan', tujuan);
    if (lahanId) q.set('lahanId', parseInt(lahanId));

    const res = await api(`/api/riwayat${q.toString() ? '?' + q : ''}`);
    renderKpiCards('rekap-riwayat-container', [
        ['Total Terkirim', `${res.totalBatchTerkirim} <span class="text-sm font-medium text-slate-500">Batch</span>`, 'bg-slate-400', 'text-slate-900'],
        ['Status Kritis', res.statusKritis || 0, 'bg-red-600', 'text-red-700'],
        ['Status Cukup', res.diselamatkanCukup || 0, 'bg-amber-500', 'text-amber-700'],
        ['Status Segar', res.diselamatkanSegar || 0, 'bg-emerald-600', 'text-emerald-700']
    ]);

    $('tabel-riwayat').innerHTML = res.riwayat.length
        ? res.riwayat.map(i => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escHtml(i.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(i.lahan)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escHtml(i.diinputOleh || '-')}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${i.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(i.tanggalKirim)}</td>
                <td class="px-5 py-3.5 font-medium text-slate-800">${escHtml(i.tujuan)}</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(i.statusKesegaran)}</td>
            </tr>`).join('')
        : emptyState('Belum ada riwayat pengiriman untuk filter ini.', 7, false);
}, 'Gagal memuat riwayat distribusi.');

const loadUsers = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const users = await api('/api/users');
    $('tabel-users').innerHTML = users.length
        ? users.map(u => {
                const isSelf = currentUser && currentUser.id === u.id;
                const toggleBtn = isSelf ? '' : (u.isActive
                    ? actionBtn('hover:text-red-700 hover:bg-red-50', `toggleUserStatus(${u.id}, false)`, 'Nonaktifkan akun', ICON.ban)
                    : actionBtn('hover:text-emerald-700 hover:bg-emerald-50', `toggleUserStatus(${u.id}, true)`, 'Aktifkan akun', ICON.check));
                return `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="pl-5 pr-3 py-3.5 font-semibold text-slate-900">${escHtml(u.namaLengkap)}</td>
                    <td class="px-3 py-3.5 text-slate-600 font-mono text-xs">${escHtml(u.username)}</td>
                    <td class="px-3 py-3.5 text-center">${u.role === 'AdminGudang' ? pill('bg-slate-100 text-slate-800', 'Admin Gudang') : pill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Petugas Lapangan')}</td>
                    <td class="px-3 py-3.5 text-center">${u.isActive ? pill('bg-emerald-50 text-emerald-800', 'Aktif') : pill('bg-red-50 text-red-700', 'Nonaktif')}</td>
                    <td class="px-3.5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${toggleBtn}${actionBtn('hover:text-amber-700 hover:bg-amber-50', `bukaResetPassword(${u.id}, '${esc(u.namaLengkap)}')`, 'Reset kata sandi', ICON.key)}
                    </div></td></tr>`;
            }).join('')
        : emptyState('Belum ada data pengguna.', 5, false);
}, 'Gagal memuat daftar petugas.');

function toggleDropdown(id) {
    const open = $(id).classList.contains('hidden');
    DROPDOWNS.forEach(d => setDd(d, false));
    if (open) setDd(id, true);
}

function selectOption(tipe, value, text) {
    $(DD_INPUT[tipe]).value = value;
    const labelEl = $(`dd-${tipe}-text`);
    labelEl.textContent = text;
    if (tipe === 'komoditas' || tipe === 'lahan') labelEl.classList.toggle('text-slate-500', !value);
    setDd(`dd-${tipe}`, false);
    if (tipe === 'prioritas-lahan') loadPrioritas();
    else if (tipe === 'bulan' || tipe === 'status' || tipe === 'riwayat-lahan') loadRiwayat();
}

function kirimBarang(idBatch, nama) {
    $('modal-id-batch').value = idBatch;
    $('modal-komoditas-teks').textContent = `Kirim ${nama} ke tujuan distribusi`;
    $('modal-tujuan').value = '';
    openModal('modal-kirim', 'modal-tujuan');
}

async function konfirmasiKirim() {
    setErr('kirim-error');
    const tujuan = $('modal-tujuan').value.trim();
    if (!tujuan) return setErr('kirim-error', 'Lokasi tujuan pengiriman wajib diisi.', 'modal-tujuan');
    if (tujuan.length > 150) return setErr('kirim-error', 'Lokasi tujuan maksimal 150 karakter.', 'modal-tujuan');
    try {
        await api('/api/kirim', { idBatch: parseInt($('modal-id-batch').value), tujuan, tanggalKirim: today() });
        closeModal('modal-kirim');
        notify('Pengiriman berhasil dicatat.');
        loadPrioritas(); loadDashboard();
    } catch (e) { setErr('kirim-error', e.message || 'Gagal mencatat pengiriman.'); }
}

const refreshPanenViews = () => currentUser?.role === 'AdminGudang' ? (loadPrioritas(), loadDashboard()) : loadPanenSaya();

async function editPrioritas(idPanen, komoditasId, lahanId, berat, tanggalPanen) {
    if (!cachedKomoditas.length) await loadKomoditasOptions();
    if (!cachedLahan.length) await loadLahanOptions();
    $('edit-id-panen').value = idPanen;
    $('edit-komoditas').value = String(komoditasId);
    $('edit-lahan').value = String(lahanId || '');
    $('edit-berat').value = berat;
    $('edit-tanggal-panen').value = tanggalPanen;
    $('edit-tanggal-panen').max = today();
    openModal('modal-edit-prioritas', 'edit-berat');
}

async function simpanEditPrioritas() {
    setErr('edit-prioritas-error');
    const komoditasId = parseInt($('edit-komoditas').value), lahanId = parseInt($('edit-lahan').value);
    const berat = parseFloat($('edit-berat').value), tanggal = $('edit-tanggal-panen').value;
    const err = validatePanen(komoditasId, lahanId, berat, tanggal, 'edit-berat', 'edit-tanggal-panen');
    if (err) return setErr('edit-prioritas-error', ...err);
    try {
        await api('/api/panen/update', { idPanen: parseInt($('edit-id-panen').value), komoditasId, lahanId, berat, tanggal });
        closeModal('modal-edit-prioritas');
        notify('Data panen diperbarui.');
        refreshPanenViews();
    } catch (e) { setErr('edit-prioritas-error', e.message || 'Gagal menyimpan perubahan.'); }
}

async function hapusPrioritas(idPanen) {
    if (!(await askConfirm('Hapus Data Panen?', 'Data panen yang dihapus tidak dapat dikembalikan.'))) return;
    try {
        await api(`/api/panen/delete/${idPanen}`, undefined, 'POST');
        notify('Data panen dihapus.');
        refreshPanenViews();
    } catch (e) { notify('Gagal menghapus data: ' + e.message, true); }
}

function editKomoditas(id, nama, umur) {
    $('edit-id-komoditas').value = id; $('edit-nama-komoditas').value = nama; $('edit-umur-komoditas').value = umur;
    openModal('modal-edit-komoditas', 'edit-nama-komoditas');
}

async function simpanEditKomoditas() {
    setErr('edit-komoditas-error');
    const nama = $('edit-nama-komoditas').value.trim(), umur = parseInt($('edit-umur-komoditas').value);
    const err = validateKomoditas(nama, umur, 'edit-nama-komoditas', 'edit-umur-komoditas');
    if (err) return setErr('edit-komoditas-error', ...err);
    try {
        await api('/api/komoditas/update', { id: parseInt($('edit-id-komoditas').value), nama, umur });
        closeModal('modal-edit-komoditas'); notify('Master komoditas diperbarui.'); loadKomoditasOptions();
    } catch (e) { setErr('edit-komoditas-error', e.message || 'Gagal menyimpan komoditas.'); }
}

async function hapusKomoditas(id) {
    if (!(await askConfirm('Hapus Komoditas?', 'Data riwayat dan prioritas yang sudah ada tidak akan hilang.'))) return;
    try { await api(`/api/komoditas/delete/${id}`, undefined, 'POST'); notify('Komoditas dihapus.'); loadKomoditasOptions(); }
    catch (e) { notify('Gagal menghapus komoditas: ' + e.message, true); }
}

function editLahan(id, nama) {
    $('edit-id-lahan').value = id; $('edit-nama-lahan').value = nama;
    openModal('modal-edit-lahan', 'edit-nama-lahan');
}

async function simpanEditLahan() {
    setErr('edit-lahan-error');
    const nama = $('edit-nama-lahan').value.trim();
    const err = validateLahan(nama, 'edit-nama-lahan');
    if (err) return setErr('edit-lahan-error', ...err);
    try {
        await api('/api/lahan/update', { id: parseInt($('edit-id-lahan').value), nama });
        closeModal('modal-edit-lahan'); notify('Master lahan diperbarui.'); loadLahanOptions();
    } catch (e) { setErr('edit-lahan-error', e.message || 'Gagal menyimpan lahan.'); }
}

async function hapusLahan(id) {
    if (!(await askConfirm('Hapus Lahan?', 'Data panen yang sudah ada tidak akan hilang.'))) return;
    try { await api(`/api/lahan/delete/${id}`, undefined, 'POST'); notify('Lahan dihapus.'); loadLahanOptions(); }
    catch (e) { notify('Gagal menghapus lahan: ' + e.message, true); }
}

async function toggleUserStatus(id, isActive) {
    try {
        await api('/api/users/status', { id, isActive });
        notify(isActive ? 'Akun petugas diaktifkan.' : 'Akun petugas dinonaktifkan.');
        loadUsers();
    } catch (e) { notify('Gagal memperbarui status akun: ' + e.message, true); }
}

function bukaResetPassword(id, nama) {
    $('reset-pw-user-id').value = id;
    $('reset-pw-user-teks').textContent = `Atur ulang kata sandi untuk ${nama}`;
    $('reset-pw-input').value = '';
    openModal('modal-reset-password', 'reset-pw-input');
}

async function simpanResetPassword() {
    setErr('reset-pw-error');
    const password = $('reset-pw-input').value;
    if (password.trim().length < 6) return setErr('reset-pw-error', 'Kata sandi baru minimal 6 karakter dan tidak boleh hanya spasi.', 'reset-pw-input');
    if (password.length > 100) return setErr('reset-pw-error', 'Kata sandi baru maksimal 100 karakter.', 'reset-pw-input');
    try {
        await api('/api/users/reset-password', { id: parseInt($('reset-pw-user-id').value), password });
        closeModal('modal-reset-password'); notify('Kata sandi berhasil direset.');
    } catch (e) { setErr('reset-pw-error', e.message || 'Gagal reset kata sandi.'); }
}

$('tanggal-panen').value = today();
$('tanggal-panen').max = today();
$('edit-tanggal-panen').max = today();
$('dash-today-label').textContent = `Operasional Gudang · ${new Date().toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}`;
$('dd-bulan-list').innerHTML = BULAN.map((b, i) => `<li class="${DD_OPT}" role="option" onclick="selectOption('bulan', '${i || ''}', '${b}')">${b}</li>`).join('');
$('dd-status-list').innerHTML = STATUS_OPTS.map((s, i) => `<li class="${DD_OPT}" role="option" onclick="selectOption('status', '${i ? s : ''}', '${s}')">${s}</li>`).join('');

[['form-kirim', konfirmasiKirim], ['form-edit-prioritas', simpanEditPrioritas], ['form-edit-komoditas', simpanEditKomoditas], ['form-edit-lahan', simpanEditLahan], ['form-reset-password', simpanResetPassword]]
    .forEach(([id, fn]) => $(id).addEventListener('submit', e => { e.preventDefault(); fn(); }));

$('form-login').addEventListener('submit', async e => {
    e.preventDefault();
    setErr('login-error');
    const username = $('login-username').value.trim(), password = $('login-password').value;
    if (!username) return setErr('login-error', 'Username wajib diisi.', 'login-username');
    if (!password) return setErr('login-error', 'Kata sandi wajib diisi.', 'login-password');
    const btn = $('btn-login');
    btn.disabled = true; btn.textContent = 'Memproses...';
    try {
        const res = await api('/api/login', { username, password }, 'POST', true);
        localStorage.setItem(TOKEN_KEY, res.token);
        applyRoleUI(res.user);
        showPage(res.user.role === 'AdminGudang' ? 'dashboard' : 'input');
        notify(`Selamat datang, ${res.user.namaLengkap}!`);
    } catch (err) {
        setErr('login-error', err.message || 'Gagal masuk ke sistem.');
    } finally { btn.disabled = false; btn.textContent = 'Masuk'; }
});

$('form-panen').addEventListener('submit', async e => {
    e.preventDefault();
    setErr('panen-error');
    const komoditasId = parseInt($('komoditas').value), lahanId = parseInt($('lahan-id').value);
    const berat = parseFloat($('berat').value), tanggal = $('tanggal-panen').value;
    const err = validatePanen(komoditasId, lahanId, berat, tanggal, 'berat', 'tanggal-panen');
    if (err) return setErr('panen-error', ...err);
    try {
        await api('/api/panen', { komoditasId, lahanId, berat, tanggal });
        e.target.reset();
        resetDd('komoditas', 'dd-komoditas-text', '-- Pilih Komoditas --');
        resetDd('lahan-id', 'dd-lahan-text', '-- Pilih Lahan --');
        $('tanggal-panen').value = today();
        notify('Data panen tersimpan.');
        if (currentUser?.role === 'AdminGudang') showPage('prioritas');
    } catch (err) { setErr('panen-error', err.message || 'Gagal menyimpan data panen.'); }
});

$('form-komoditas').addEventListener('submit', async e => {
    e.preventDefault();
    setErr('komoditas-error');
    const nama = $('nama-komoditas').value.trim(), umur = parseInt($('umur-komoditas').value);
    const err = validateKomoditas(nama, umur, 'nama-komoditas', 'umur-komoditas');
    if (err) return setErr('komoditas-error', ...err);
    try {
        await api('/api/komoditas', { nama, umur });
        e.target.reset(); closeModal('modal-tambah-komoditas'); notify('Komoditas baru ditambahkan.'); loadKomoditasOptions();
    } catch (err) { setErr('komoditas-error', err.message || 'Gagal menyimpan komoditas.'); }
});

$('form-lahan').addEventListener('submit', async e => {
    e.preventDefault();
    setErr('lahan-error');
    const nama = $('nama-lahan').value.trim();
    const err = validateLahan(nama, 'nama-lahan');
    if (err) return setErr('lahan-error', ...err);
    try {
        await api('/api/lahan', { nama });
        e.target.reset(); closeModal('modal-tambah-lahan'); notify('Lahan baru ditambahkan.'); loadLahanOptions();
    } catch (err) { setErr('lahan-error', err.message || 'Gagal menyimpan lahan.'); }
});

$('form-user').addEventListener('submit', async e => {
    e.preventDefault();
    setErr('user-error');
    const namaLengkap = $('user-nama-lengkap').value.trim(), username = $('user-username').value.trim(), password = $('user-password').value;
    if (!namaLengkap) return setErr('user-error', 'Nama lengkap tidak boleh kosong.', 'user-nama-lengkap');
    if (namaLengkap.length > 100) return setErr('user-error', 'Nama lengkap maksimal 100 karakter.', 'user-nama-lengkap');
    if (username.length < 3 || username.includes(' ')) return setErr('user-error', 'Username minimal 3 karakter dan tanpa spasi.', 'user-username');
    if (username.length > 50) return setErr('user-error', 'Username maksimal 50 karakter.', 'user-username');
    if (password.trim().length < 6) return setErr('user-error', 'Kata sandi minimal 6 karakter dan tidak boleh hanya spasi.', 'user-password');
    if (password.length > 100) return setErr('user-error', 'Kata sandi maksimal 100 karakter.', 'user-password');
    try {
        await api('/api/users', { namaLengkap, username, password });
        e.target.reset(); closeModal('modal-tambah-user'); notify('Akun petugas lapangan berhasil dibuat.'); loadUsers();
    } catch (err) { setErr('user-error', err.message || 'Gagal membuat akun petugas.'); }
});

window.addEventListener('click', e => DROPDOWNS.forEach(d => { if (!e.target.closest(`#${d}-container`)) setDd(d, false); }));
window.addEventListener('keydown', e => {
    if (e.key === 'Escape') {
        resolveConfirm(false);
        ['modal-kirim', 'modal-edit-prioritas', 'modal-tambah-komoditas', 'modal-tambah-lahan', 'modal-tambah-user', 'modal-edit-komoditas', 'modal-edit-lahan', 'modal-reset-password'].forEach(closeModal);
        DROPDOWNS.forEach(d => setDd(d, false));
    }
});

(async function initAuth() {
    const token = localStorage.getItem(TOKEN_KEY);
    if (!token) return showLoginView();
    try {
        const user = await api('/api/me');
        applyRoleUI(user);
        const saved = sessionStorage.getItem(PAGE_KEY);
        showPage(ROLE_PAGES[user.role]?.includes(saved) ? saved : (user.role === 'AdminGudang' ? 'dashboard' : 'input'));
    } catch {
        localStorage.removeItem(TOKEN_KEY);
        showLoginView();
    }
})();
