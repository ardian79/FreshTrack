// ponytail: native DOM + fetch replaces jQuery; zero extra dependencies
const $ = id => document.getElementById(id);
const today = () => new Date().toISOString().split('T')[0];
const esc = s => String(s).replace(/\\/g, '\\\\').replace(/'/g, "\\'");
const charts = {};
let toastTimer;

const DD_OPT = 'px-3.5 py-2 text-sm text-slate-700 hover:bg-emerald-50 hover:text-emerald-800 cursor-pointer transition-colors';

const BADGE = {
  Kritis: ['bg-red-50 text-red-700 ring-red-600/20', 'bg-red-600'],
  Cukup: ['bg-amber-50 text-amber-800 ring-amber-600/20', 'bg-amber-500'],
  Segar: ['bg-emerald-50 text-emerald-800 ring-emerald-600/20', 'bg-emerald-600']
};

const ICON = {
  edit: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M11 5H6a2 2 0 00-2 2v11a2 2 0 002 2h11a2 2 0 002-2v-5m-1.414-9.414a2 2 0 112.828 2.828L11.828 15H9v-2.828l8.586-8.586z"/></svg>',
  trash: '<svg class="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24" aria-hidden="true"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="1.8" d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16"/></svg>'
};

const BULAN = ['Semua Bulan', 'Januari', 'Februari', 'Maret', 'April', 'Mei', 'Juni', 'Juli', 'Agustus', 'September', 'Oktober', 'November', 'Desember'];
const STATUS_OPTS = ['Semua Status', 'Kritis', 'Cukup', 'Segar'];
const DROPDOWNS = ['dd-komoditas', 'dd-bulan', 'dd-status'];
const DD_INPUT = { komoditas: 'komoditas', bulan: 'filter-bulan', status: 'filter-status' };

function notify(msg, isError = false) {
  const el = $('toast');
  el.textContent = msg;
  el.className = `fixed bottom-20 md:bottom-6 right-4 md:right-6 z-50 max-w-sm text-sm font-medium px-4 py-3 rounded-xl shadow-lg border ${
    isError ? 'bg-red-700 text-white border-red-600' : 'bg-slate-900 text-white border-slate-700/60'
  }`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.add('hidden'), 3200);
}

async function api(url, body, method = body !== undefined ? 'POST' : 'GET') {
  const opts = body !== undefined
    ? { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }
    : { method };
  const res = await fetch(url, opts);
  if (!res.ok) {
    const txt = await res.text();
    let msg = txt || res.statusText;
    try { msg = JSON.parse(txt).pesan || msg; } catch {}
    throw new Error(msg);
  }
  return res.json();
}

const badgeStatus = s => {
  const [cls, dot] = BADGE[s] || BADGE.Segar;
  return `<span class="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-medium ring-1 ring-inset ${cls}"><span class="w-1.5 h-1.5 rounded-full ${dot} mr-1.5"></span>${BADGE[s] ? s : 'Segar'}</span>`;
};

const emptyState = (pesan, cols = 7, withImg = true) => `<tr><td colspan="${cols}" class="px-5 py-12 text-center bg-slate-50/40">
  ${withImg ? `<img src="./images/empty.png" alt="Kosong" class="w-20 h-20 mx-auto mb-3 opacity-55 grayscale" onerror="this.src='https://placehold.co/100x100/e2e8f0/94a3b8?text=Empty'">` : ''}
  <p class="text-slate-500 text-sm">${pesan}</p>
</td></tr>`;

const formatDate = d => d ? new Date(d).toLocaleDateString('id-ID', { year: 'numeric', month: 'short', day: 'numeric' }) : '-';
const openModal = id => $(id).classList.remove('hidden');
const closeModal = id => $(id).classList.add('hidden');
const actionBtn = (hoverCls, fn, label, icon) => `<button type="button" class="w-8 h-8 text-slate-500 ${hoverCls} rounded-lg transition-colors flex items-center justify-center cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600" onclick="${fn}" title="${label}" aria-label="${label}">${icon}</button>`;

function setDd(id, open) {
  $(id).classList.toggle('hidden', !open);
  $(`${id}-container`)?.querySelector('button')?.setAttribute('aria-expanded', String(open));
}

function showPage(pageId) {
  document.querySelectorAll('.page').forEach(el => el.classList.toggle('hidden', el.id !== `page-${pageId}`));
  document.querySelectorAll('.nav-btn').forEach(el => {
    const active = el.id === `btn-${pageId}`;
    ['text-emerald-800', 'bg-emerald-50/90', 'font-semibold'].forEach(c => el.classList.toggle(c, active));
    ['text-slate-600', 'font-medium', 'hover:bg-slate-100/80', 'hover:text-slate-900'].forEach(c => el.classList.toggle(c, !active));
    active ? el.setAttribute('aria-current', 'page') : el.removeAttribute('aria-current');
  });
  document.querySelectorAll('.mobile-nav').forEach(el => {
    const active = el.id === `m-btn-${pageId}`;
    ['text-emerald-700', 'font-semibold'].forEach(c => el.classList.toggle(c, active));
    ['text-slate-500', 'font-medium'].forEach(c => el.classList.toggle(c, !active));
    active ? el.setAttribute('aria-current', 'page') : el.removeAttribute('aria-current');
  });
  ({ dashboard: loadDashboard, input: loadKomoditasOptions, prioritas: loadPrioritas, riwayat: loadRiwayat, komoditas: loadKomoditasOptions })[pageId]?.();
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

async function loadDashboard() {
  const res = await api('/api/dashboard');
  $('dash-total-berat').textContent = parseFloat(res.totalBeratGudang || 0).toFixed(1);
  $('dash-total-batch').textContent = res.totalBatchGudang;
  $('dash-rekap-segar').textContent = res.rekapSegar;
  $('dash-rekap-cukup').textContent = res.rekapCukup;
  $('dash-rekap-kritis').textContent = res.rekapKritis;

  $('box-early-warning').classList.toggle('hidden', !(res.totalKritis > 0));
  if (res.totalKritis > 0) {
    $('warning-kritis').textContent = `Perhatian: Terdapat ${res.totalKritis} batch berstatus KRITIS. Segera lakukan distribusi!`;
  }

  $('tabel-dash-prioritas').innerHTML = res.prioritasSingkat?.length
    ? res.prioritasSingkat.map(b => `<tr class="hover:bg-slate-50/80 transition-colors">
        <td class="px-5 py-3.5 font-semibold text-slate-900">${b.komoditas}</td>
        <td class="px-5 py-3.5 text-slate-600">${b.lahan}</td>
        <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${b.berat} Kg</td>
        <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${b.sisaUmur} Hari</td>
        <td class="px-5 py-3.5 text-center">${badgeStatus(b.status)}</td>
      </tr>`).join('')
    : emptyState('Gudang kosong, belum ada batch aktif.', 5);

  const tooltip = { backgroundColor: '#0f172a', titleFont: { family: 'Inter', size: 12 }, bodyFont: { family: 'Inter', size: 12 }, padding: 10, cornerRadius: 8 };

  renderChart('chartKesegaran', {
    type: 'doughnut',
    data: {
      labels: ['Segar', 'Cukup', 'Kritis'],
      datasets: [{ data: [res.rekapSegar, res.rekapCukup, res.rekapKritis], backgroundColor: ['#059669', '#d97706', '#dc2626'], borderColor: '#ffffff', borderWidth: 2, hoverOffset: 4 }]
    },
    options: {
      responsive: true, maintainAspectRatio: false, cutout: '72%',
      plugins: {
        tooltip,
        legend: { position: 'bottom', labels: { usePointStyle: true, pointStyle: 'circle', boxWidth: 7, padding: 18, color: '#475569', font: { family: 'Inter', size: 12, weight: '500' } } }
      }
    }
  });

  const vol = res.volumeKomoditas || [];
  const rawLabels = vol.map(i => i.komoditas);
  $('chartPrioritasWrapper').style.width = $('chartPrioritas').style.width = `${Math.max(rawLabels.length * 105, 520)}px`;

  renderChart('chartPrioritas', {
    type: 'bar',
    data: {
      labels: rawLabels.map(wrapLabel),
      datasets: [{ label: 'Total Berat (Kg)', data: vol.map(i => i.totalBerat), backgroundColor: '#059669', hoverBackgroundColor: '#047857', borderRadius: { topLeft: 6, topRight: 6 }, maxBarThickness: 34 }]
    },
    options: {
      responsive: true, maintainAspectRatio: false,
      plugins: {
        legend: { display: false },
        tooltip: { ...tooltip, callbacks: { title: c => rawLabels[c[0].dataIndex], label: c => ` Total: ${c.raw.toFixed(1)} Kg` } }
      },
      scales: {
        y: { beginAtZero: true, border: { display: false }, grid: { color: '#f1f5f9' }, ticks: { color: '#64748b', font: { family: 'Inter', size: 11 } } },
        x: { border: { display: false }, grid: { display: false }, ticks: { color: '#334155', font: { family: 'Inter', size: 11, weight: '500' }, maxRotation: 0, minRotation: 0, autoSkip: false, padding: 6 } }
      }
    }
  });
}

async function loadKomoditasOptions() {
  const data = await api('/api/komoditas');
  $('dd-komoditas-list').innerHTML = data.map(k =>
    `<li class="${DD_OPT}" role="option" onclick="selectOption('komoditas', '${k.id}', '${esc(k.nama)} (${k.umur} Hari)')">${k.nama} <span class="text-slate-400">(${k.umur} Hari)</span></li>`
  ).join('');
  $('tabel-komoditas').innerHTML = data.length
    ? data.map(k => `<tr class="hover:bg-slate-50/80 transition-colors">
        <td class="px-5 py-3.5 font-semibold text-slate-900">${k.nama}</td>
        <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${k.umur} Hari</td>
        <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1">
          ${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editKomoditas(${k.id}, '${esc(k.nama)}', ${k.umur})`, 'Edit komoditas', ICON.edit)}
          ${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusKomoditas(${k.id})`, 'Hapus komoditas', ICON.trash)}
        </div></td>
      </tr>`).join('')
    : emptyState('Belum ada master komoditas.', 3, false);
}

async function loadPrioritas() {
  const data = await api('/api/prioritas');
  $('tabel-prioritas').innerHTML = data.length
    ? data.map(i => `<tr class="hover:bg-slate-50/80 transition-colors">
        <td class="px-5 py-3.5 font-semibold text-slate-900">${i.komoditas}</td>
        <td class="px-5 py-3.5 text-slate-600">${i.lahan}</td>
        <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${i.berat} Kg</td>
        <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(i.tanggalPanen)}</td>
        <td class="px-5 py-3.5 text-right tabular-nums font-semibold text-slate-900">${i.sisaUmur} Hari</td>
        <td class="px-5 py-3.5 text-center">${badgeStatus(i.status)}</td>
        <td class="px-5 py-3.5 text-center whitespace-nowrap"><div class="flex items-center justify-center gap-1.5">
          <button type="button" class="h-8 px-3 bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold rounded-lg transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600 focus-visible:ring-offset-1" onclick="kirimBarang(${i.idBatch}, '${esc(i.komoditas)}')">Kirim</button>
          ${actionBtn('hover:text-amber-700 hover:bg-amber-50', `editPrioritas(${i.idPanen}, '${esc(i.lahan)}', ${i.berat}, '${i.tanggalPanen}')`, 'Edit panen', ICON.edit)}
          ${actionBtn('hover:text-red-700 hover:bg-red-50', `hapusPrioritas(${i.idPanen})`, 'Hapus panen', ICON.trash)}
        </div></td>
      </tr>`).join('')
    : emptyState('Seluruh komoditas telah terdistribusi dengan baik.');
}

async function loadRiwayat() {
  const q = new URLSearchParams();
  const bulan = $('filter-bulan').value, status = $('filter-status').value, tujuan = $('filter-tujuan').value;
  if (bulan) q.set('bulan', parseInt(bulan));
  if (status) q.set('status', status);
  if (tujuan) q.set('tujuan', tujuan);

  const res = await api(`/api/riwayat${q.toString() ? '?' + q : ''}`);
  const cards = [
    ['Total Terkirim', `${res.totalBatchTerkirim} <span class="text-sm font-medium text-slate-500">Batch</span>`, 'bg-slate-400', 'text-slate-900'],
    ['Status Kritis', res.statusKritis || res.diselamatkanKritis || 0, 'bg-red-600', 'text-red-700'],
    ['Status Cukup', res.diselamatkanCukup || 0, 'bg-amber-500', 'text-amber-700'],
    ['Status Segar', res.diselamatkanSegar || 0, 'bg-emerald-600', 'text-emerald-700']
  ];
  $('rekap-riwayat-container').innerHTML = cards.map(([t, v, dot, vc]) =>
    `<div class="bg-white rounded-xl border border-slate-200/80 shadow-sm p-4 sm:p-5">
      <p class="text-xs font-semibold text-slate-500 uppercase tracking-wider flex items-center gap-2 mb-2"><span class="w-2 h-2 rounded-full ${dot}" aria-hidden="true"></span>${t}</p>
      <p class="text-2xl sm:text-3xl font-bold tracking-tight tabular-nums ${vc}">${v}</p>
    </div>`
  ).join('');

  $('tabel-riwayat').innerHTML = res.riwayat.length
    ? res.riwayat.map(i => `<tr class="hover:bg-slate-50/80 transition-colors">
        <td class="px-5 py-3.5 font-semibold text-slate-900">${i.komoditas}</td>
        <td class="px-5 py-3.5 text-slate-600">${i.lahan}</td>
        <td class="px-5 py-3.5 text-right tabular-nums text-slate-700">${i.berat} Kg</td>
        <td class="px-5 py-3.5 tabular-nums text-slate-600">${formatDate(i.tanggalKirim)}</td>
        <td class="px-5 py-3.5 font-medium text-slate-800">${i.tujuan}</td>
        <td class="px-5 py-3.5 text-center">${badgeStatus(i.statusKesegaran)}</td>
      </tr>`).join('')
    : emptyState('Belum ada riwayat pengiriman untuk filter ini.', 6, false);
}

function toggleDropdown(id) {
  const open = $(id).classList.contains('hidden');
  DROPDOWNS.forEach(d => setDd(d, false));
  if (open) setDd(id, true);
}

function selectOption(tipe, value, text) {
  $(DD_INPUT[tipe]).value = value;
  const labelEl = $(`dd-${tipe}-text`);
  labelEl.textContent = text;
  if (tipe === 'komoditas') labelEl.classList.toggle('text-slate-500', !value);
  setDd(`dd-${tipe}`, false);
  if (tipe !== 'komoditas') loadRiwayat();
}

function kirimBarang(idBatch, nama) {
  $('modal-id-batch').value = idBatch;
  $('modal-komoditas-teks').textContent = `Kirim ${nama} ke tujuan distribusi`;
  $('modal-tujuan').value = '';
  openModal('modal-kirim');
  setTimeout(() => $('modal-tujuan').focus(), 100);
}

async function konfirmasiKirim() {
  const tujuan = $('modal-tujuan').value.trim();
  if (!tujuan) { notify('Lokasi tujuan wajib diisi.', true); return $('modal-tujuan').focus(); }
  try {
    await api('/api/kirim', { idBatch: parseInt($('modal-id-batch').value), tujuan, tanggalKirim: today() });
    closeModal('modal-kirim');
    notify('Pengiriman berhasil dicatat.');
    loadPrioritas();
    loadDashboard();
  } catch (e) {
    notify('Gagal: ' + (e.message || 'Terjadi kesalahan sistem'), true);
  }
}

function editPrioritas(idPanen, lahan, berat, tanggalPanen) {
  $('edit-id-panen').value = idPanen;
  $('edit-lahan').value = lahan;
  $('edit-berat').value = berat;
  $('edit-tanggal-panen').value = tanggalPanen;
  openModal('modal-edit-prioritas');
}

async function simpanEditPrioritas() {
  const lahan = $('edit-lahan').value.trim(), berat = parseFloat($('edit-berat').value), tanggal = $('edit-tanggal-panen').value;
  if (!lahan || isNaN(berat) || berat <= 0 || !tanggal) return notify('Pastikan lahan, berat (>0), dan tanggal terisi dengan benar.', true);
  try {
    await api('/api/panen/update', { idPanen: parseInt($('edit-id-panen').value), lahan, berat, tanggal });
    closeModal('modal-edit-prioritas');
    notify('Data panen diperbarui.');
    loadPrioritas();
    loadDashboard();
  } catch (e) {
    notify('Error: ' + (e.message || 'Gagal menyimpan perubahan.'), true);
  }
}

async function hapusPrioritas(idPanen) {
  if (!confirm('Apakah Anda yakin ingin menghapus data panen ini? Data yang dihapus tidak akan muncul di riwayat.')) return;
  try {
    await api(`/api/panen/delete/${idPanen}`, undefined, 'POST');
    notify('Data panen dihapus.');
    loadPrioritas();
    loadDashboard();
  } catch (e) {
    notify('Gagal menghapus data: ' + e.message, true);
  }
}

function editKomoditas(id, nama, umur) {
  $('edit-id-komoditas').value = id;
  $('edit-nama-komoditas').value = nama;
  $('edit-umur-komoditas').value = umur;
  openModal('modal-edit-komoditas');
}

async function simpanEditKomoditas() {
  const nama = $('edit-nama-komoditas').value.trim(), umur = parseInt($('edit-umur-komoditas').value);
  if (!nama || isNaN(umur) || umur <= 0) return notify('Pastikan nama terisi dan umur minimal 1 hari.', true);
  try {
    await api('/api/komoditas/update', { id: parseInt($('edit-id-komoditas').value), nama, umur });
    closeModal('modal-edit-komoditas');
    notify('Master komoditas diperbarui.');
    loadKomoditasOptions();
  } catch (e) {
    notify('Gagal menyimpan komoditas: ' + (e.message || 'Terjadi kesalahan sistem'), true);
  }
}

async function hapusKomoditas(id) {
  if (!confirm('Apakah Anda yakin ingin menghapus komoditas ini? Data riwayat dan prioritas yang sudah ada tidak akan hilang.')) return;
  try {
    await api(`/api/komoditas/delete/${id}`, undefined, 'POST');
    notify('Komoditas dihapus.');
    loadKomoditasOptions();
  } catch (e) {
    notify('Gagal menghapus komoditas: ' + (e.message || 'Terjadi kesalahan sistem'), true);
  }
}

// Init
$('tanggal-panen').value = today();
$('dash-today-label').textContent = `Operasional Gudang · ${new Date().toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}`;
$('dd-bulan-list').innerHTML = BULAN.map((b, i) => `<li class="${DD_OPT}" role="option" onclick="selectOption('bulan', '${i || ''}', '${b}')">${b}</li>`).join('');
$('dd-status-list').innerHTML = STATUS_OPTS.map((s, i) => `<li class="${DD_OPT}" role="option" onclick="selectOption('status', '${i ? s : ''}', '${s}')">${s}</li>`).join('');

$('form-panen').addEventListener('submit', async e => {
  e.preventDefault();
  const komoditasId = $('komoditas').value, berat = parseFloat($('berat').value);
  if (!komoditasId) return notify('Silakan pilih komoditas terlebih dahulu.', true);
  if (isNaN(berat) || berat <= 0) return notify('Berat harus lebih dari 0 Kg.', true);
  try {
    await api('/api/panen', { komoditasId: parseInt(komoditasId), lahan: $('lahan').value.trim(), berat, tanggal: $('tanggal-panen').value });
    e.target.reset();
    $('komoditas').value = '';
    $('dd-komoditas-text').textContent = '-- Pilih Komoditas --';
    $('dd-komoditas-text').classList.add('text-slate-500');
    $('tanggal-panen').value = today();
    notify('Data panen tersimpan.');
    showPage('prioritas');
  } catch (err) {
    notify('Gagal menyimpan panen: ' + (err.message || 'Terjadi kesalahan sistem'), true);
  }
});

$('form-komoditas').addEventListener('submit', async e => {
  e.preventDefault();
  const umur = parseInt($('umur-komoditas').value);
  if (isNaN(umur) || umur <= 0) return notify('Umur simpan harus minimal 1 hari.', true);
  try {
    await api('/api/komoditas', { nama: $('nama-komoditas').value.trim(), umur });
    e.target.reset();
    notify('Komoditas baru ditambahkan.');
    loadKomoditasOptions();
  } catch (err) {
    notify('Gagal menyimpan komoditas: ' + (err.message || 'Terjadi kesalahan sistem'), true);
  }
});

window.addEventListener('click', e => {
  DROPDOWNS.forEach(d => { if (!e.target.closest(`#${d}-container`)) setDd(d, false); });
});

window.addEventListener('keydown', e => {
  if (e.key === 'Escape') {
    ['modal-kirim', 'modal-edit-prioritas', 'modal-edit-komoditas'].forEach(closeModal);
    DROPDOWNS.forEach(d => setDd(d, false));
  }
});

loadDashboard();
loadKomoditasOptions();
