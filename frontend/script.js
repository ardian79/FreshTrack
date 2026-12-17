const getElement = id => document.getElementById(id);
const today = () => new Date().toISOString().split('T')[0];
const escapeJsString = text => String(text ?? '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
const escapeHtml = text => String(text ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const TOKEN_KEY = 'freshtrack_token', PAGE_KEY = 'freshtrack_page';
const ROLE_PAGES = { AdminGudang: ['dashboard', 'input', 'prioritas', 'riwayat', 'komoditas', 'lahan', 'users'], PetugasLapangan: ['input', 'panen-saya'] };
const charts = {};
let toastTimer, confirmResolver = null, currentUser = null, cachedKomoditas = [], cachedLahan = [];

const DROPDOWN_OPTION_CLASS = 'px-3.5 py-2 text-sm text-slate-700 hover:bg-emerald-50 hover:text-emerald-800 cursor-pointer transition-colors';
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
const STATUS_OPTIONS = ['Semua Status', 'Kritis', 'Cukup', 'Segar'];
const DROPDOWNS = ['dd-komoditas', 'dd-lahan', 'dd-prioritas-lahan', 'dd-riwayat-lahan', 'dd-bulan', 'dd-status'];
const DROPDOWN_INPUT_IDS = { komoditas: 'komoditas', lahan: 'lahan-id', 'prioritas-lahan': 'filter-prioritas-lahan', 'riwayat-lahan': 'filter-riwayat-lahan', bulan: 'filter-bulan', status: 'filter-status' };

function notify(message, isError = false) {
    const toastElement = getElement('toast');
    toastElement.textContent = message;
    toastElement.className = `fixed bottom-20 md:bottom-6 right-4 md:right-6 z-50 max-w-sm text-sm font-medium px-4 py-3 rounded-xl shadow-lg border ${
        isError ? 'bg-red-700 text-white border-red-600' : 'bg-slate-900 text-white border-slate-700/60'
    }`;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastElement.classList.add('hidden'), 3200);
}

const setFieldError = (id, message = '', focusId) => {
    const errorElement = getElement(id);
    if (!errorElement) return message && notify(message, true);
    errorElement.textContent = message;
    errorElement.classList.toggle('hidden', !message);
    if (message && focusId) getElement(focusId)?.focus();
};

const safeLoad = (loaderFunction, fallbackMessage) => async () => {
    try { await loaderFunction(); } catch (error) { notify(error.message || fallbackMessage, true); }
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
    let response;
    try {
        response = await fetch(url, body !== undefined ? { method, headers, body: JSON.stringify(body) } : { method, headers });
    } catch {
        throw new Error('Tidak dapat terhubung ke server. Pastikan server backend sedang berjalan.');
    }
    if (response.status === 401 && !skipAuthRedirect) {
        localStorage.removeItem(TOKEN_KEY);
        currentUser = null;
        showLoginView();
    }
    if (!response.ok) {
        const responseText = await response.text();
        let errorMessage = 'Terjadi kesalahan pada server.';
        try { errorMessage = JSON.parse(responseText).pesan || errorMessage; } catch {
            if (responseText && responseText.length < 180 && !responseText.includes('<html')) errorMessage = responseText;
        }
        throw new Error(errorMessage);
    }
    return response.json();
}

const badgeStatus = statusName => {
    const [badgeClass, dotClass] = BADGE[statusName] || BADGE.Segar;
    return `<span class="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ring-1 ring-inset ${badgeClass}"><span class="w-1.5 h-1.5 rounded-full ${dotClass} mr-1.5"></span>${BADGE[statusName] ? statusName : 'Segar'}</span>`;
};

const statusPill = (pillClass, label) => `<span class="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ${pillClass}">${label}</span>`;
const emptyState = (pesan, columns = 7, withImage = true) => `<tr><td colspan="${columns}" class="px-5 py-12 text-center bg-slate-50/40">
    ${withImage ? `<img src="./images/assets/empty.webp" alt="Kosong" class="w-20 h-20 mx-auto mb-3 opacity-55 grayscale" onerror="this.src='https://placehold.co/100x100/e2e8f0/94a3b8?text=Empty'">` : ''}
    <p class="text-slate-500 text-sm">${escapeHtml(pesan)}</p></td></tr>`;
const formatDate = dateString => dateString ? new Date(dateString).toLocaleDateString('id-ID', { year: 'numeric', month: 'short', day: 'numeric' }) : '-';
const openModal = (id, focusId) => {
    const modal = getElement(id);
    modal.querySelectorAll('[role="alert"]').forEach(element => { element.textContent = ''; element.classList.add('hidden'); });
    modal.classList.remove('hidden');
    if (focusId) setTimeout(() => getElement(focusId)?.focus(), 80);
};
const closeModal = id => getElement(id).classList.add('hidden');

function resolveConfirm(confirmed) {
    closeModal('modal-konfirmasi');
    if (confirmResolver) { confirmResolver(confirmed); confirmResolver = null; }
}

function askConfirm(title, message, okLabel = 'Hapus') {
    if (confirmResolver) resolveConfirm(false);
    getElement('confirm-title').textContent = title;
    getElement('confirm-desc').textContent = message;
    getElement('confirm-ok').textContent = okLabel;
    openModal('modal-konfirmasi', 'confirm-cancel');
    return new Promise(resolve => { confirmResolver = resolve; });
}
const actionButton = (hoverClass, onClickHandler, label, icon) => `<button type="button" class="w-8 h-8 text-slate-500 ${hoverClass} rounded-lg transition-colors flex items-center justify-center cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600" onclick="${onClickHandler}" title="${escapeHtml(label)}" aria-label="${escapeHtml(label)}">${icon}</button>`;

const renderKpiCards = (containerId, cards) => {
    getElement(containerId).innerHTML = cards.map(([title, value, dotClass, valueClass]) =>
        `<div class="bg-white rounded-xl border border-slate-200/80 shadow-sm p-4 sm:p-5">
            <p class="text-xs font-semibold text-slate-500 uppercase tracking-wider flex items-center gap-2 mb-2"><span class="w-2 h-2 rounded-full ${dotClass}" aria-hidden="true"></span>${title}</p>
            <p class="text-2xl sm:text-3xl font-bold tracking-tight tabular-nums ${valueClass}">${value}</p>
        </div>`
    ).join('');
};

const renderLahanDropdown = (listId, tipe, daftarLahan, includeAll) => {
    const listElement = getElement(listId);
    if (!listElement) return;
    const rows = includeAll ? [`<li class="${DROPDOWN_OPTION_CLASS}" role="option" onclick="selectOption('${tipe}', '', 'Semua Lahan')">Semua Lahan</li>`] : [];
    listElement.innerHTML = rows.concat(daftarLahan.map(lahan => `<li class="${DROPDOWN_OPTION_CLASS}" role="option" onclick="selectOption('${tipe}', '${lahan.id}', '${escapeJsString(lahan.nama)}')">${escapeHtml(lahan.nama)}</li>`)).join('');
};

const resetDropdown = (inputId, textId, placeholder) => {
    getElement(inputId).value = '';
    getElement(textId).textContent = placeholder;
    getElement(textId).classList.add('text-slate-500');
};

function setDropdownOpen(id, isOpen) {
    getElement(id)?.classList.toggle('hidden', !isOpen);
    getElement(`${id}-container`)?.querySelector('button')?.setAttribute('aria-expanded', String(isOpen));
}

function showLoginView() {
    getElement('login-view').classList.remove('hidden');
    getElement('app-shell').classList.add('hidden');
    getElement('login-error').classList.add('hidden');
    getElement('login-password').value = '';
    setTimeout(() => getElement('login-username')?.focus(), 50);
}

function togglePasswordVisibility() {
    const input = getElement('login-password'), isHidden = input.type === 'password';
    input.type = isHidden ? 'text' : 'password';
    getElement('icon-eye-open').classList.toggle('hidden', isHidden);
    getElement('icon-eye-closed').classList.toggle('hidden', !isHidden);
}

function applyRoleUI(user) {
    currentUser = user;
    getElement('user-name').textContent = user.namaLengkap;
    getElement('user-role').textContent = user.role === 'AdminGudang' ? 'Admin Gudang' : 'Petugas Lapangan';
    document.querySelectorAll('[data-roles]').forEach(element => {
        element.classList.toggle('hidden', !element.dataset.roles.split(',').map(role => role.trim()).includes(user.role));
    });
    getElement('login-view').classList.add('hidden');
    getElement('app-shell').classList.remove('hidden');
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
    document.querySelectorAll('.page').forEach(element => element.classList.toggle('hidden', element.id !== `page-${pageId}`));
    const syncNavigation = (selector, prefix, activeClasses, inactiveClasses) => document.querySelectorAll(selector).forEach(element => {
        const isActive = element.id === `${prefix}-${pageId}`;
        activeClasses.forEach(className => element.classList.toggle(className, isActive));
        inactiveClasses.forEach(className => element.classList.toggle(className, !isActive));
        isActive ? element.setAttribute('aria-current', 'page') : element.removeAttribute('aria-current');
    });
    syncNavigation('.nav-btn', 'btn', ['bg-white', 'text-emerald-900', 'font-semibold', 'shadow-sm'], ['text-white', 'font-medium', 'hover:bg-emerald-800/80']);
    syncNavigation('.mobile-nav', 'm-btn', ['text-emerald-700', 'font-semibold'], ['text-slate-500', 'font-medium']);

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

function renderChart(id, chartConfig) {
    charts[id]?.destroy();
    charts[id] = new Chart(getElement(id).getContext('2d'), chartConfig);
}

function wrapLabel(label) {
    if (label.length <= 15) return label;
    return label.split(' ').reduce((lines, word) => {
        const lastIndex = lines.length - 1;
        if (lastIndex >= 0 && lines[lastIndex].length + word.length + 1 <= 15) lines[lastIndex] += ' ' + word;
        else lines.push(word);
        return lines;
    }, []);
}

const loadDashboard = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const response = await api('/api/dashboard');
    getElement('dash-total-berat').textContent = parseFloat(response.totalBeratGudang || 0).toFixed(1);
    getElement('dash-total-batch').textContent = response.totalBatchGudang;
    getElement('dash-rekap-segar').textContent = response.rekapSegar;
    getElement('dash-rekap-cukup').textContent = response.rekapCukup;
    getElement('dash-rekap-kritis').textContent = response.rekapKritis;

    getElement('box-early-warning').classList.toggle('hidden', !(response.totalKritis > 0));
    if (response.totalKritis > 0) {
        const batchTertua = response.batchTertua;
        const detail = batchTertua ? `, paling mendesak ${batchTertua.komoditas} dari ${batchTertua.lahan} dengan sisa ${batchTertua.sisaUmur} hari` : '';
        getElement('warning-kritis').textContent = `Terdapat ${response.totalKritis} batch kritis${detail}. Segera lakukan distribusi.`;
    }

    getElement('tabel-dash-prioritas').innerHTML = response.prioritasSingkat?.length
        ? response.prioritasSingkat.map(batch => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(batch.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(batch.lahan)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${batch.berat} Kg</td>
                <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${batch.sisaUmur} Hari</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(batch.status)}</td>
            </tr>`).join('')
        : emptyState('Gudang kosong, belum ada batch aktif.', 5);

    const tooltip = { backgroundColor: '#0f172a', titleFont: { family: 'Inter', size: 12 }, bodyFont: { family: 'Inter', size: 12 }, padding: 10, cornerRadius: 8 };
    renderChart('chartKesegaran', {
        type: 'doughnut',
        data: { labels: ['Segar', 'Cukup', 'Kritis'], datasets: [{ data: [response.rekapSegar, response.rekapCukup, response.rekapKritis], backgroundColor: ['#059669', '#d97706', '#dc2626'], borderColor: '#ffffff', borderWidth: 2, hoverOffset: 4 }] },
        options: { responsive: true, maintainAspectRatio: false, cutout: '72%', plugins: { tooltip, legend: { position: 'bottom', labels: { usePointStyle: true, pointStyle: 'circle', boxWidth: 7, padding: 14, color: '#475569', font: { family: 'Inter', size: 12, weight: '500' } } } } }
    });

    const volumeList = response.volumeKomoditas || [], rawLabels = volumeList.map(item => item.komoditas);
    getElement('chartPrioritasWrapper').style.width = getElement('chartPrioritas').style.width = `${Math.max(rawLabels.length * 105, 520)}px`;
    renderChart('chartPrioritas', {
        type: 'bar',
        data: { labels: rawLabels.map(wrapLabel), datasets: [{ label: 'Total Berat (Kg)', data: volumeList.map(item => item.totalBerat), backgroundColor: '#059669', hoverBackgroundColor: '#047857', borderRadius: { topLeft: 6, topRight: 6 }, maxBarThickness: 34 }] },
        options: {
            responsive: true, maintainAspectRatio: false,
            plugins: { legend: { display: false }, tooltip: { ...tooltip, callbacks: { title: context => rawLabels[context[0].dataIndex], label: context => ` Total: ${context.raw.toFixed(1)} Kg` } } },
            scales: {
                y: { beginAtZero: true, border: { display: false }, grid: { color: '#f1f5f9' }, ticks: { color: '#64748b', font: { family: 'Inter', size: 11 } } },
                x: { border: { display: false }, grid: { display: false }, ticks: { color: '#334155', font: { family: 'Inter', size: 11, weight: '500' }, maxRotation: 0, minRotation: 0, autoSkip: false, padding: 6 } }
            }
        }
    });
}, 'Gagal memuat data dashboard.');

const loadKomoditasOptions = safeLoad(async () => {
    const daftarKomoditas = await api('/api/komoditas');
    cachedKomoditas = daftarKomoditas;
    getElement('dd-komoditas-list').innerHTML = daftarKomoditas.map(komoditas =>
        `<li class="${DROPDOWN_OPTION_CLASS}" role="option" onclick="selectOption('komoditas', '${komoditas.id}', '${escapeJsString(komoditas.nama)} (${komoditas.umur} Hari)')">${escapeHtml(komoditas.nama)} <span class="text-slate-400">(${komoditas.umur} Hari)</span></li>`
    ).join('');
    if (getElement('edit-komoditas')) getElement('edit-komoditas').innerHTML = daftarKomoditas.map(komoditas => `<option value="${komoditas.id}">${escapeHtml(komoditas.nama)} (${komoditas.umur} Hari)</option>`).join('');
    if (getElement('tabel-komoditas')) {
        getElement('tabel-komoditas').innerHTML = daftarKomoditas.length
            ? daftarKomoditas.map(komoditas => `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(komoditas.nama)}</td>
                    <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${komoditas.umur} Hari</td>
                    <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${actionButton('hover:text-amber-700 hover:bg-amber-50', `editKomoditas(${komoditas.id}, '${escapeJsString(komoditas.nama)}', ${komoditas.umur})`, 'Edit komoditas', ICON.edit)}
                        ${actionButton('hover:text-red-700 hover:bg-red-50', `hapusKomoditas(${komoditas.id})`, 'Hapus komoditas', ICON.trash)}
                    </div></td></tr>`).join('')
            : emptyState('Belum ada master komoditas.', 3, false);
    }
}, 'Gagal memuat daftar komoditas.');

const loadLahanOptions = safeLoad(async () => {
    const daftarLahan = await api('/api/lahan');
    cachedLahan = daftarLahan;
    renderLahanDropdown('dd-lahan-list', 'lahan', daftarLahan, false);
    renderLahanDropdown('dd-prioritas-lahan-list', 'prioritas-lahan', daftarLahan, true);
    renderLahanDropdown('dd-riwayat-lahan-list', 'riwayat-lahan', daftarLahan, true);
    if (getElement('edit-lahan')) getElement('edit-lahan').innerHTML = daftarLahan.map(lahan => `<option value="${lahan.id}">${escapeHtml(lahan.nama)}</option>`).join('');
    if (getElement('tabel-lahan')) {
        getElement('tabel-lahan').innerHTML = daftarLahan.length
            ? daftarLahan.map(lahan => `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(lahan.nama)}</td>
                    <td class="px-5 py-3.5 text-center">${statusPill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Aktif')}</td>
                    <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${actionButton('hover:text-amber-700 hover:bg-amber-50', `editLahan(${lahan.id}, '${escapeJsString(lahan.nama)}')`, 'Edit lahan', ICON.edit)}
                        ${actionButton('hover:text-red-700 hover:bg-red-50', `hapusLahan(${lahan.id})`, 'Hapus lahan', ICON.trash)}
                    </div></td></tr>`).join('')
            : emptyState('Belum ada master lahan.', 3, false);
    }
}, 'Gagal memuat daftar lahan.');

const loadPanenSaya = safeLoad(async () => {
    const response = await api('/api/panen/saya');
    renderKpiCards('rekap-panen-saya', [
        ['Total Input Saya', `${response.totalInput} <span class="text-sm font-medium text-slate-500">Batch</span>`, 'bg-slate-400', 'text-slate-900'],
        ['Total Berat', `${parseFloat(response.totalBerat || 0).toFixed(1)} <span class="text-sm font-medium text-slate-500">Kg</span>`, 'bg-emerald-600', 'text-slate-900'],
        ['Di Gudang', response.diGudang || 0, 'bg-amber-500', 'text-amber-700'],
        ['Sudah Dikirim', response.sudahDikirim || 0, 'bg-emerald-600', 'text-emerald-700']
    ]);

    const items = response.items || [];
    getElement('tabel-panen-saya').innerHTML = items.length
        ? items.map(item => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(item.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(item.lahan)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${item.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(item.tanggalPanen)}</td>
                <td class="px-5 py-3.5 text-center">${item.sudahDikirim ? statusPill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Sudah Dikirim') : statusPill('bg-amber-50 text-amber-800 ring-1 ring-inset ring-amber-600/20', 'Di Gudang')}</td>
                <td class="px-5 py-3.5 text-center whitespace-nowrap">${item.sudahDikirim ? '<span class="text-xs text-slate-400 font-medium">Terkunci</span>' : `<div class="flex items-center justify-center gap-1">${actionButton('hover:text-amber-700 hover:bg-amber-50', `editPrioritas(${item.idPanen}, ${item.komoditasId}, ${item.lahanId}, ${item.berat}, '${item.tanggalPanen}')`, 'Edit panen', ICON.edit)}${actionButton('hover:text-red-700 hover:bg-red-50', `hapusPrioritas(${item.idPanen})`, 'Hapus panen', ICON.trash)}</div>`}</td>
            </tr>`).join('')
        : emptyState('Anda belum mencatat data panen. Silakan catat melalui menu Input Panen.', 6, false);
}, 'Gagal memuat data panen Anda.');

const loadPrioritas = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const lahanId = getElement('filter-prioritas-lahan')?.value;
    const daftarPrioritas = await api(lahanId ? `/api/prioritas?lahanId=${encodeURIComponent(lahanId)}` : '/api/prioritas');
    getElement('tabel-prioritas').innerHTML = daftarPrioritas.length
        ? daftarPrioritas.map(item => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(item.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(item.lahan)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(item.diinputOleh || '-')}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${item.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(item.tanggalPanen)}</td>
                <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${item.sisaUmur} Hari</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(item.status)}</td>
                <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1.5">
                    <button type="button" class="h-8 px-3 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold rounded-lg transition-colors cursor-pointer" onclick="kirimBarang(${item.idBatch}, '${escapeJsString(item.komoditas)}')">Kirim</button>
                    ${actionButton('hover:text-amber-700 hover:bg-amber-50', `editPrioritas(${item.idPanen}, ${item.komoditasId}, ${item.lahanId}, ${item.berat}, '${item.tanggalPanen}')`, 'Edit panen', ICON.edit)}
                    ${actionButton('hover:text-red-700 hover:bg-red-50', `hapusPrioritas(${item.idPanen})`, 'Hapus panen', ICON.trash)}
                </div></td></tr>`).join('')
        : emptyState('Seluruh komoditas telah terdistribusi dengan baik.', 8);
}, 'Gagal memuat antrean distribusi.');

const loadRiwayat = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const queryParams = new URLSearchParams();
    const bulan = getElement('filter-bulan').value, status = getElement('filter-status').value, tujuan = getElement('filter-tujuan').value, lahanId = getElement('filter-riwayat-lahan').value;
    if (bulan) queryParams.set('bulan', parseInt(bulan));
    if (status) queryParams.set('status', status);
    if (tujuan) queryParams.set('tujuan', tujuan);
    if (lahanId) queryParams.set('lahanId', parseInt(lahanId));

    const response = await api(`/api/riwayat${queryParams.toString() ? '?' + queryParams : ''}`);
    renderKpiCards('rekap-riwayat-container', [
        ['Total Terkirim', `${response.totalBatchTerkirim} <span class="text-sm font-medium text-slate-500">Batch</span>`, 'bg-slate-400', 'text-slate-900'],
        ['Status Kritis', response.statusKritis || 0, 'bg-red-600', 'text-red-700'],
        ['Status Cukup', response.diselamatkanCukup || 0, 'bg-amber-500', 'text-amber-700'],
        ['Status Segar', response.diselamatkanSegar || 0, 'bg-emerald-600', 'text-emerald-700']
    ]);

    getElement('tabel-riwayat').innerHTML = response.riwayat.length
        ? response.riwayat.map(item => `<tr class="hover:bg-emerald-50/45 transition-colors">
                <td class="px-5 py-3.5 font-semibold text-slate-900">${escapeHtml(item.komoditas)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(item.lahan)}</td>
                <td class="px-5 py-3.5 text-slate-600">${escapeHtml(item.diinputOleh || '-')}</td>
                <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${item.berat} Kg</td>
                <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(item.tanggalKirim)}</td>
                <td class="px-5 py-3.5 font-medium text-slate-800">${escapeHtml(item.tujuan)}</td>
                <td class="px-5 py-3.5 text-center">${badgeStatus(item.statusKesegaran)}</td>
            </tr>`).join('')
        : emptyState('Belum ada riwayat pengiriman untuk filter ini.', 7, false);
}, 'Gagal memuat riwayat distribusi.');

const loadUsers = safeLoad(async () => {
    if (currentUser?.role !== 'AdminGudang') return;
    const users = await api('/api/users');
    getElement('tabel-users').innerHTML = users.length
        ? users.map(user => {
                const isSelf = currentUser && currentUser.id === user.id;
                const toggleButton = isSelf ? '' : (user.isActive
                    ? actionButton('hover:text-red-700 hover:bg-red-50', `toggleUserStatus(${user.id}, false)`, 'Nonaktifkan akun', ICON.ban)
                    : actionButton('hover:text-emerald-700 hover:bg-emerald-50', `toggleUserStatus(${user.id}, true)`, 'Aktifkan akun', ICON.check));
                return `<tr class="hover:bg-emerald-50/45 transition-colors">
                    <td class="pl-5 pr-3 py-3.5 font-semibold text-slate-900">${escapeHtml(user.namaLengkap)}</td>
                    <td class="px-3 py-3.5 text-slate-600 font-mono text-xs">${escapeHtml(user.username)}</td>
                    <td class="px-3 py-3.5 text-center">${user.role === 'AdminGudang' ? statusPill('bg-slate-100 text-slate-800', 'Admin Gudang') : statusPill('bg-emerald-50 text-emerald-800 ring-1 ring-inset ring-emerald-600/20', 'Petugas Lapangan')}</td>
                    <td class="px-3 py-3.5 text-center">${user.isActive ? statusPill('bg-emerald-50 text-emerald-800', 'Aktif') : statusPill('bg-red-50 text-red-700', 'Nonaktif')}</td>
                    <td class="px-3.5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
                        ${toggleButton}${actionButton('hover:text-amber-700 hover:bg-amber-50', `bukaResetPassword(${user.id}, '${escapeJsString(user.namaLengkap)}')`, 'Reset kata sandi', ICON.key)}
                    </div></td></tr>`;
            }).join('')
        : emptyState('Belum ada data pengguna.', 5, false);
}, 'Gagal memuat daftar petugas.');

function toggleDropdown(id) {
    const isClosed = getElement(id).classList.contains('hidden');
    DROPDOWNS.forEach(dropdownId => setDropdownOpen(dropdownId, false));
    if (isClosed) setDropdownOpen(id, true);
}

function selectOption(tipe, value, text) {
    getElement(DROPDOWN_INPUT_IDS[tipe]).value = value;
    const labelElement = getElement(`dd-${tipe}-text`);
    labelElement.textContent = text;
    if (tipe === 'komoditas' || tipe === 'lahan') labelElement.classList.toggle('text-slate-500', !value);
    setDropdownOpen(`dd-${tipe}`, false);
    if (tipe === 'prioritas-lahan') loadPrioritas();
    else if (tipe === 'bulan' || tipe === 'status' || tipe === 'riwayat-lahan') loadRiwayat();
}

function kirimBarang(idBatch, nama) {
    getElement('modal-id-batch').value = idBatch;
    getElement('modal-komoditas-teks').textContent = `Kirim ${nama} ke tujuan distribusi`;
    getElement('modal-tujuan').value = '';
    openModal('modal-kirim', 'modal-tujuan');
}

async function konfirmasiKirim() {
    setFieldError('kirim-error');
    const tujuan = getElement('modal-tujuan').value.trim();
    if (!tujuan) return setFieldError('kirim-error', 'Lokasi tujuan pengiriman wajib diisi.', 'modal-tujuan');
    if (tujuan.length > 150) return setFieldError('kirim-error', 'Lokasi tujuan maksimal 150 karakter.', 'modal-tujuan');
    try {
        await api('/api/kirim', { idBatch: parseInt(getElement('modal-id-batch').value), tujuan, tanggalKirim: today() });
        closeModal('modal-kirim');
        notify('Pengiriman berhasil dicatat.');
        loadPrioritas(); loadDashboard();
    } catch (error) { setFieldError('kirim-error', error.message || 'Gagal mencatat pengiriman.'); }
}

const refreshPanenViews = () => currentUser?.role === 'AdminGudang' ? (loadPrioritas(), loadDashboard()) : loadPanenSaya();

async function editPrioritas(idPanen, komoditasId, lahanId, berat, tanggalPanen) {
    if (!cachedKomoditas.length) await loadKomoditasOptions();
    if (!cachedLahan.length) await loadLahanOptions();
    getElement('edit-id-panen').value = idPanen;
    getElement('edit-komoditas').value = String(komoditasId);
    getElement('edit-lahan').value = String(lahanId || '');
    getElement('edit-berat').value = berat;
    getElement('edit-tanggal-panen').value = tanggalPanen;
    getElement('edit-tanggal-panen').max = today();
    openModal('modal-edit-prioritas', 'edit-berat');
}

async function simpanEditPrioritas() {
    setFieldError('edit-prioritas-error');
    const komoditasId = parseInt(getElement('edit-komoditas').value), lahanId = parseInt(getElement('edit-lahan').value);
    const berat = parseFloat(getElement('edit-berat').value), tanggal = getElement('edit-tanggal-panen').value;
    const validationError = validatePanen(komoditasId, lahanId, berat, tanggal, 'edit-berat', 'edit-tanggal-panen');
    if (validationError) return setFieldError('edit-prioritas-error', ...validationError);
    try {
        await api('/api/panen/update', { idPanen: parseInt(getElement('edit-id-panen').value), komoditasId, lahanId, berat, tanggal });
        closeModal('modal-edit-prioritas');
        notify('Data panen diperbarui.');
        refreshPanenViews();
    } catch (error) { setFieldError('edit-prioritas-error', error.message || 'Gagal menyimpan perubahan.'); }
}

async function hapusPrioritas(idPanen) {
    if (!(await askConfirm('Hapus Data Panen?', 'Data panen yang dihapus tidak dapat dikembalikan.'))) return;
    try {
        await api(`/api/panen/delete/${idPanen}`, undefined, 'POST');
        notify('Data panen dihapus.');
        refreshPanenViews();
    } catch (error) { notify('Gagal menghapus data: ' + error.message, true); }
}

function editKomoditas(id, nama, umur) {
    getElement('edit-id-komoditas').value = id; getElement('edit-nama-komoditas').value = nama; getElement('edit-umur-komoditas').value = umur;
    openModal('modal-edit-komoditas', 'edit-nama-komoditas');
}

async function simpanEditKomoditas() {
    setFieldError('edit-komoditas-error');
    const nama = getElement('edit-nama-komoditas').value.trim(), umur = parseInt(getElement('edit-umur-komoditas').value);
    const validationError = validateKomoditas(nama, umur, 'edit-nama-komoditas', 'edit-umur-komoditas');
    if (validationError) return setFieldError('edit-komoditas-error', ...validationError);
    try {
        await api('/api/komoditas/update', { id: parseInt(getElement('edit-id-komoditas').value), nama, umur });
        closeModal('modal-edit-komoditas'); notify('Master komoditas diperbarui.'); loadKomoditasOptions();
    } catch (error) { setFieldError('edit-komoditas-error', error.message || 'Gagal menyimpan komoditas.'); }
}

async function hapusKomoditas(id) {
    if (!(await askConfirm('Hapus Komoditas?', 'Data riwayat dan prioritas yang sudah ada tidak akan hilang.'))) return;
    try { await api(`/api/komoditas/delete/${id}`, undefined, 'POST'); notify('Komoditas dihapus.'); loadKomoditasOptions(); }
    catch (error) { notify('Gagal menghapus komoditas: ' + error.message, true); }
}

function editLahan(id, nama) {
    getElement('edit-id-lahan').value = id; getElement('edit-nama-lahan').value = nama;
    openModal('modal-edit-lahan', 'edit-nama-lahan');
}

async function simpanEditLahan() {
    setFieldError('edit-lahan-error');
    const nama = getElement('edit-nama-lahan').value.trim();
    const validationError = validateLahan(nama, 'edit-nama-lahan');
    if (validationError) return setFieldError('edit-lahan-error', ...validationError);
    try {
        await api('/api/lahan/update', { id: parseInt(getElement('edit-id-lahan').value), nama });
        closeModal('modal-edit-lahan'); notify('Master lahan diperbarui.'); loadLahanOptions();
    } catch (error) { setFieldError('edit-lahan-error', error.message || 'Gagal menyimpan lahan.'); }
}

async function hapusLahan(id) {
    if (!(await askConfirm('Hapus Lahan?', 'Data panen yang sudah ada tidak akan hilang.'))) return;
    try { await api(`/api/lahan/delete/${id}`, undefined, 'POST'); notify('Lahan dihapus.'); loadLahanOptions(); }
    catch (error) { notify('Gagal menghapus lahan: ' + error.message, true); }
}

async function toggleUserStatus(id, isActive) {
    try {
        await api('/api/users/status', { id, isActive });
        notify(isActive ? 'Akun petugas diaktifkan.' : 'Akun petugas dinonaktifkan.');
        loadUsers();
    } catch (error) { notify('Gagal memperbarui status akun: ' + error.message, true); }
}

function bukaResetPassword(id, nama) {
    getElement('reset-pw-user-id').value = id;
    getElement('reset-pw-user-teks').textContent = `Atur ulang kata sandi untuk ${nama}`;
    getElement('reset-pw-input').value = '';
    openModal('modal-reset-password', 'reset-pw-input');
}

async function simpanResetPassword() {
    setFieldError('reset-pw-error');
    const password = getElement('reset-pw-input').value;
    if (password.trim().length < 6) return setFieldError('reset-pw-error', 'Kata sandi baru minimal 6 karakter dan tidak boleh hanya spasi.', 'reset-pw-input');
    if (password.length > 100) return setFieldError('reset-pw-error', 'Kata sandi baru maksimal 100 karakter.', 'reset-pw-input');
    try {
        await api('/api/users/reset-password', { id: parseInt(getElement('reset-pw-user-id').value), password });
        closeModal('modal-reset-password'); notify('Kata sandi berhasil direset.');
    } catch (error) { setFieldError('reset-pw-error', error.message || 'Gagal reset kata sandi.'); }
}

getElement('tanggal-panen').value = today();
getElement('tanggal-panen').max = today();
getElement('edit-tanggal-panen').max = today();
getElement('dash-today-label').textContent = `Operasional Gudang · ${new Date().toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}`;
getElement('dd-bulan-list').innerHTML = BULAN.map((namaBulan, index) => `<li class="${DROPDOWN_OPTION_CLASS}" role="option" onclick="selectOption('bulan', '${index || ''}', '${namaBulan}')">${namaBulan}</li>`).join('');
getElement('dd-status-list').innerHTML = STATUS_OPTIONS.map((namaStatus, index) => `<li class="${DROPDOWN_OPTION_CLASS}" role="option" onclick="selectOption('status', '${index ? namaStatus : ''}', '${namaStatus}')">${namaStatus}</li>`).join('');

[['form-kirim', konfirmasiKirim], ['form-edit-prioritas', simpanEditPrioritas], ['form-edit-komoditas', simpanEditKomoditas], ['form-edit-lahan', simpanEditLahan], ['form-reset-password', simpanResetPassword]]
    .forEach(([formId, submitHandler]) => getElement(formId).addEventListener('submit', event => { event.preventDefault(); submitHandler(); }));

getElement('form-login').addEventListener('submit', async event => {
    event.preventDefault();
    setFieldError('login-error');
    const username = getElement('login-username').value.trim(), password = getElement('login-password').value;
    if (!username) return setFieldError('login-error', 'Username wajib diisi.', 'login-username');
    if (!password) return setFieldError('login-error', 'Kata sandi wajib diisi.', 'login-password');
    const loginButton = getElement('btn-login');
    loginButton.disabled = true; loginButton.textContent = 'Memproses...';
    try {
        const response = await api('/api/login', { username, password }, 'POST', true);
        localStorage.setItem(TOKEN_KEY, response.token);
        applyRoleUI(response.user);
        showPage(response.user.role === 'AdminGudang' ? 'dashboard' : 'input');
        notify(`Selamat datang, ${response.user.namaLengkap}!`);
    } catch (error) {
        setFieldError('login-error', error.message || 'Gagal masuk ke sistem.');
    } finally { loginButton.disabled = false; loginButton.textContent = 'Masuk'; }
});

getElement('form-panen').addEventListener('submit', async event => {
    event.preventDefault();
    setFieldError('panen-error');
    const komoditasId = parseInt(getElement('komoditas').value), lahanId = parseInt(getElement('lahan-id').value);
    const berat = parseFloat(getElement('berat').value), tanggal = getElement('tanggal-panen').value;
    const validationError = validatePanen(komoditasId, lahanId, berat, tanggal, 'berat', 'tanggal-panen');
    if (validationError) return setFieldError('panen-error', ...validationError);
    try {
        await api('/api/panen', { komoditasId, lahanId, berat, tanggal });
        event.target.reset();
        resetDropdown('komoditas', 'dd-komoditas-text', '-- Pilih Komoditas --');
        resetDropdown('lahan-id', 'dd-lahan-text', '-- Pilih Lahan --');
        getElement('tanggal-panen').value = today();
        notify('Data panen tersimpan.');
        if (currentUser?.role === 'AdminGudang') showPage('prioritas');
    } catch (error) { setFieldError('panen-error', error.message || 'Gagal menyimpan data panen.'); }
});

getElement('form-komoditas').addEventListener('submit', async event => {
    event.preventDefault();
    setFieldError('komoditas-error');
    const nama = getElement('nama-komoditas').value.trim(), umur = parseInt(getElement('umur-komoditas').value);
    const validationError = validateKomoditas(nama, umur, 'nama-komoditas', 'umur-komoditas');
    if (validationError) return setFieldError('komoditas-error', ...validationError);
    try {
        await api('/api/komoditas', { nama, umur });
        event.target.reset(); closeModal('modal-tambah-komoditas'); notify('Komoditas baru ditambahkan.'); loadKomoditasOptions();
    } catch (error) { setFieldError('komoditas-error', error.message || 'Gagal menyimpan komoditas.'); }
});

getElement('form-lahan').addEventListener('submit', async event => {
    event.preventDefault();
    setFieldError('lahan-error');
    const nama = getElement('nama-lahan').value.trim();
    const validationError = validateLahan(nama, 'nama-lahan');
    if (validationError) return setFieldError('lahan-error', ...validationError);
    try {
        await api('/api/lahan', { nama });
        event.target.reset(); closeModal('modal-tambah-lahan'); notify('Lahan baru ditambahkan.'); loadLahanOptions();
    } catch (error) { setFieldError('lahan-error', error.message || 'Gagal menyimpan lahan.'); }
});

getElement('form-user').addEventListener('submit', async event => {
    event.preventDefault();
    setFieldError('user-error');
    const namaLengkap = getElement('user-nama-lengkap').value.trim(), username = getElement('user-username').value.trim(), password = getElement('user-password').value;
    if (!namaLengkap) return setFieldError('user-error', 'Nama lengkap tidak boleh kosong.', 'user-nama-lengkap');
    if (namaLengkap.length > 100) return setFieldError('user-error', 'Nama lengkap maksimal 100 karakter.', 'user-nama-lengkap');
    if (username.length < 3 || username.includes(' ')) return setFieldError('user-error', 'Username minimal 3 karakter dan tanpa spasi.', 'user-username');
    if (username.length > 50) return setFieldError('user-error', 'Username maksimal 50 karakter.', 'user-username');
    if (password.trim().length < 6) return setFieldError('user-error', 'Kata sandi minimal 6 karakter dan tidak boleh hanya spasi.', 'user-password');
    if (password.length > 100) return setFieldError('user-error', 'Kata sandi maksimal 100 karakter.', 'user-password');
    try {
        await api('/api/users', { namaLengkap, username, password });
        event.target.reset(); closeModal('modal-tambah-user'); notify('Akun petugas lapangan berhasil dibuat.'); loadUsers();
    } catch (error) { setFieldError('user-error', error.message || 'Gagal membuat akun petugas.'); }
});

window.addEventListener('click', event => DROPDOWNS.forEach(dropdownId => { if (!event.target.closest(`#${dropdownId}-container`)) setDropdownOpen(dropdownId, false); }));
window.addEventListener('keydown', event => {
    if (event.key === 'Escape') {
        resolveConfirm(false);
        ['modal-kirim', 'modal-edit-prioritas', 'modal-tambah-komoditas', 'modal-tambah-lahan', 'modal-tambah-user', 'modal-edit-komoditas', 'modal-edit-lahan', 'modal-reset-password'].forEach(closeModal);
        DROPDOWNS.forEach(dropdownId => setDropdownOpen(dropdownId, false));
    }
});

(async function initAuth() {
    const token = localStorage.getItem(TOKEN_KEY);
    if (!token) return showLoginView();
    try {
        const user = await api('/api/me');
        applyRoleUI(user);
        const savedPage = sessionStorage.getItem(PAGE_KEY);
        showPage(ROLE_PAGES[user.role]?.includes(savedPage) ? savedPage : (user.role === 'AdminGudang' ? 'dashboard' : 'input'));
    } catch {
        localStorage.removeItem(TOKEN_KEY);
        showLoginView();
    }
})();
