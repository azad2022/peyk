/* Peyk Building Manager — Official Plugin v1.4.0 (ir.peyk.building)
 * Uses ONLY the public window.PeykPlugin async API.
 * Strictly offline, integer money arithmetic, Jalali UI display with ISO storage.
 * Zero inline scripts, zero inline event handlers, strict CSP compliance.
 */
(function () {
  'use strict';

  var J = window.PeykJalali;
  var D = window.BuildingDomain;

  var COLLECTIONS = {
    META: 'meta',
    BUILDINGS: 'buildings',
    UNITS: 'units',
    CHARGE_PERIODS: 'charge_periods',
    CHARGE_ITEMS: 'charge_items',
    PAYMENTS: 'payments',
    EXPENSES: 'expenses',
    MAINTENANCE: 'maintenance'
  };

  var state = {
    tab: 'dashboard',
    expensesSubTab: 'expenses', // expenses | maintenance
    chargeFilter: 'all', // all | debtors | settled
    unitSearch: '',
    unitSort: 'number', // number | debt_desc | area_desc
    expenseSearch: '',
    expenseCategoryFilter: 'all',
    maintenanceFilter: 'all', // all | registered | in_progress | done
    selectedBuildingId: null,
    buildings: [],
    units: [],
    chargePeriods: [],
    chargeItems: [],
    payments: [],
    expenses: [],
    maintenance: [],
    modal: null,
    modalView: null,
    savedScrollY: 0,
    lightboxOpen: false,
    isBusy: false,
    toastTimer: null
  };

  var ICONS = {
    building: '<svg viewBox="0 0 24 24" width="28" height="28" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 21h18"/><path d="M5 21V7l7-4 7 4v14"/><path d="M9 10h1m4 0h1m-6 4h1m4 0h1m-4 7v-3h2v3"/></svg>',
    unit: '<svg viewBox="0 0 24 24" width="28" height="28" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="4" y="3" width="16" height="18" rx="2"/><path d="M9 7h1m4 0h1M9 11h1m4 0h1M9 15h1m4 0h1"/></svg>',
    receipt: '<svg viewBox="0 0 24 24" width="28" height="28" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5 3v18l3-2 2 2 2-2 2 2 2-2 3 2V3l-3 2-2-2-2 2-2-2-2 2-3-2z"/><path d="M9 9h6M9 13h6"/></svg>',
    wrench: '<svg viewBox="0 0 24 24" width="28" height="28" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17l3 3 5.3-5.3a4 4 0 0 0 5.4-5.4l-2.6 2.6-2-2 2.6-2.6z"/></svg>',
    search: '<svg class="search-ico" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg>',
    arrowDown: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 5v14m0 0-5-5m5 5 5-5"/></svg>',
    arrowUp: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 19V5m0 0-5 5m5-5 5 5"/></svg>',
    back: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 6 6 6-6 6"/></svg>',
    close: '<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M18 6 6 18M6 6l12 12"/></svg>'
  };

  function formatFloorLabel(floor) {
    var f = Math.trunc(Number(floor) || 0);
    if (f < 0) return 'زیرزمین ' + J.toPersianDigits(Math.abs(f));
    if (f === 0) return 'همکف';
    return 'طبقه ' + J.toPersianDigits(f);
  }

  function normSearch(str) {
    return J.toEnglishDigits(String(str === null || str === undefined ? '' : str)).trim().toLowerCase();
  }

  async function batchChunked(upserts, deletes) {
    var CHUNK = 400;
    var uList = Array.isArray(upserts) ? upserts : [];
    var dList = Array.isArray(deletes) ? deletes : [];
    var i;
    for (i = 0; i < dList.length; i += CHUNK) {
      await window.PeykPlugin.storage.batch({ deletes: dList.slice(i, i + CHUNK) });
    }
    for (i = 0; i < uList.length; i += CHUNK) {
      await window.PeykPlugin.storage.batch({ upserts: uList.slice(i, i + CHUNK) });
    }
  }

  function esc(str) {
    return String(str === null || str === undefined ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function isSafeImageDataUrl(url) {
    return typeof url === 'string' && /^data:image\/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+$/i.test(url.trim());
  }

  function showToast(message, type) {
    var root = document.getElementById('toastRoot');
    if (state.toastTimer) clearTimeout(state.toastTimer);
    root.className = 'toast ' + (type || '');
    root.setAttribute('aria-hidden', 'false');
    root.textContent = message;
    state.toastTimer = setTimeout(function () {
      root.className = 'hidden';
      root.setAttribute('aria-hidden', 'true');
      root.textContent = '';
    }, 3200);
  }

  function getActiveBuilding() {
    for (var i = 0; i < state.buildings.length; i++) {
      if (state.buildings[i].id === state.selectedBuildingId) return state.buildings[i];
    }
    return state.buildings[0] || null;
  }

  function activeCurrency() {
    var b = getActiveBuilding();
    return (b && b.currency) ? b.currency : 'تومان';
  }

  function getUnitById(unitId) {
    for (var i = 0; i < state.units.length; i++) {
      if (state.units[i].id === unitId) return state.units[i];
    }
    return null;
  }

  function normalizeList(records) {
    if (!Array.isArray(records)) return [];
    return records.map(function (r) { return r && r.payload ? r.payload : null; }).filter(Boolean);
  }

  function syncBodyLock() {
    var locked = Boolean(state.lightboxOpen);
    document.documentElement.classList.toggle('modal-open', locked);
    document.body.classList.toggle('modal-open', locked);
    document.body.classList.toggle('form-open', Boolean(state.modalView));
  }

  async function loadAllData() {
    var api = window.PeykPlugin;
    var results = await Promise.all([
      api.storage.list(COLLECTIONS.BUILDINGS),
      api.storage.list(COLLECTIONS.UNITS),
      api.storage.list(COLLECTIONS.CHARGE_PERIODS),
      api.storage.list(COLLECTIONS.CHARGE_ITEMS),
      api.storage.list(COLLECTIONS.PAYMENTS),
      api.storage.list(COLLECTIONS.EXPENSES),
      api.storage.list(COLLECTIONS.MAINTENANCE),
      api.storage.get(COLLECTIONS.META, 'ui_prefs')
    ]);

    state.buildings = normalizeList(results[0]);
    state.units = normalizeList(results[1]).sort(function (a, b) {
      return D.naturalCompareUnitNumber(a.number, b.number);
    });
    state.chargePeriods = normalizeList(results[2]).sort(function (a, b) {
      return String(b.createdAt || '').localeCompare(String(a.createdAt || ''));
    });
    state.chargeItems = normalizeList(results[3]);
    state.payments = normalizeList(results[4]).sort(function (a, b) {
      return String(b.date || '').localeCompare(String(a.date || ''));
    });
    state.expenses = normalizeList(results[5]).sort(function (a, b) {
      return String(b.date || '').localeCompare(String(a.date || ''));
    });
    state.maintenance = normalizeList(results[6]).sort(function (a, b) {
      return String(b.date || '').localeCompare(String(a.date || ''));
    });

    var prefs = results[7] && results[7].payload ? results[7].payload : null;
    if (prefs && prefs.selectedBuildingId && state.buildings.some(function (b) { return b.id === prefs.selectedBuildingId; })) {
      state.selectedBuildingId = prefs.selectedBuildingId;
    } else if (state.buildings.length > 0) {
      state.selectedBuildingId = state.buildings[0].id;
    } else {
      state.selectedBuildingId = null;
    }
  }

  async function saveSelectedBuilding(buildingId) {
    state.selectedBuildingId = buildingId || null;
    await window.PeykPlugin.storage.set(COLLECTIONS.META, 'ui_prefs', {
      selectedBuildingId: state.selectedBuildingId
    });
  }

  function renderHeader() {
    var titleEl = document.getElementById('topbarTitle');
    var subEl = document.getElementById('topbarSub');
    var selectWrap = document.getElementById('buildingSelectWrap');
    var selectEl = document.getElementById('buildingSelect');
    var active = getActiveBuilding();

    if (active) {
      titleEl.textContent = active.name;
      subEl.textContent = active.managerName
        ? ('مدیر: ' + active.managerName + ' • ' + active.currency)
        : ('واحد پول: ' + active.currency + ' • آفلاین');
    } else {
      titleEl.textContent = 'مدیریت ساختمان';
      subEl.textContent = 'آفلاین و اختصاصی روی دستگاه';
    }

    var isFormOpen = Boolean(state.modalView);
    var bottomNav = document.getElementById('bottomNav');
    if (bottomNav) bottomNav.classList.toggle('hidden', isFormOpen);

    if (state.buildings.length > 0 && !isFormOpen) {
      if (selectWrap) selectWrap.classList.remove('hidden');
      selectEl.classList.remove('hidden');
      selectEl.innerHTML = state.buildings.map(function (b) {
        return '<option value="' + esc(b.id) + '"' + (b.id === (active && active.id) ? ' selected' : '') + '>' + esc(b.name) + '</option>';
      }).join('');
    } else {
      if (selectWrap) selectWrap.classList.add('hidden');
      selectEl.classList.add('hidden');
      selectEl.innerHTML = '';
    }

    var navBtns = document.querySelectorAll('.nav-btn');
    for (var i = 0; i < navBtns.length; i++) {
      var isAct = navBtns[i].getAttribute('data-nav') === state.tab;
      navBtns[i].classList.toggle('active', isAct);
      navBtns[i].setAttribute('aria-current', isAct ? 'page' : 'false');
    }
  }

  function renderNoBuildingWelcome() {
    return (
      '<div class="card">' +
      '  <div class="empty-state">' +
      '    <div class="empty-art">' + ICONS.building + '</div>' +
      '    <div class="empty-title">به مدیریت ساختمان پیک خوش آمدید</div>' +
      '    <div class="muted" style="margin-bottom:16px;line-height:1.7;">برای شروع، اولین ساختمان خود را ثبت کنید یا فایل پشتیبان قبلی را بازیابی نمایید. تمام اطلاعات کاملاً آفلاین و اختصاصی روی گوشی شما ذخیره می‌شوند.</div>' +
      '    <div style="display:flex;flex-direction:column;gap:8px;">' +
      '      <button type="button" class="btn btn-block" data-action="open-building-modal">+ افزودن اولین ساختمان</button>' +
      '      <button type="button" class="btn btn-outline btn-block" data-action="import-backup">بازیابی از فایل پشتیبان JSON</button>' +
      '    </div>' +
      '  </div>' +
      '</div>'
    );
  }

  function renderDashboard(active, summary) {
    var cur = active.currency || 'تومان';
    var openMaint = state.maintenance.filter(function (m) {
      return m.buildingId === active.id && m.status !== 'done';
    }).length;

    var recent = [];
    state.payments.forEach(function (p) {
      if (p.buildingId === active.id) {
        var u = getUnitById(p.unitId);
        recent.push({
          type: 'payment',
          id: p.id,
          unitId: p.unitId,
          date: p.date,
          title: 'پرداخت شارژ واحد ' + (u ? u.number : (p.unitNumber || '—')),
          sub: p.reference ? ('پیگیری: ' + p.reference) : (p.notes || 'ثبت‌شده'),
          amount: p.amount
        });
      }
    });
    state.expenses.forEach(function (e) {
      if (e.buildingId === active.id) {
        recent.push({
          type: 'expense',
          id: e.id,
          date: e.date,
          title: e.title,
          sub: D.categoryLabel(e.category),
          amount: e.amount
        });
      }
    });
    recent.sort(function (a, b) { return String(b.date).localeCompare(String(a.date)); });
    recent = recent.slice(0, 6);

    var recentHtml = recent.length === 0
      ? '<div class="muted" style="text-align:center;padding:16px;">هنوز فعالیت مالی ثبت نشده است. با دکمه‌های بالا اولین شارژ یا هزینه را ثبت کنید.</div>'
      : recent.map(function (item) {
          var isPay = item.type === 'payment';
          var actionAttr = isPay
            ? ('data-action="edit-payment" data-id="' + esc(item.id) + '"')
            : ('data-action="edit-expense" data-id="' + esc(item.id) + '"');
          return (
            '<div class="list-item clickable" role="button" tabindex="0" ' + actionAttr + '>' +
            '  <div class="list-item-head">' +
            '    <div class="activity-row">' +
            '      <span class="activity-ico ' + (isPay ? 'pay' : 'exp') + '">' + (isPay ? ICONS.arrowDown : ICONS.arrowUp) + '</span>' +
            '      <div style="min-width:0;flex:1;">' +
            '        <div class="list-item-title">' + esc(item.title) + '</div>' +
            '        <div class="list-item-meta">' + esc(J.isoToJalaliString(item.date, true)) + ' • ' + esc(item.sub) + '</div>' +
            '      </div>' +
            '    </div>' +
            '    <span class="badge ' + (isPay ? 'badge-success' : 'badge-danger') + '">' +
                   (isPay ? '+' : '−') + esc(J.formatMoney(item.amount, cur)) +
            '    </span>' +
            '  </div>' +
            '</div>'
          );
        }).join('');

    var isNegative = summary.cashBalance < 0;
    return (
      '<div class="hero-balance' + (isNegative ? ' negative' : '') + '">' +
      '  <div class="hero-top-row">' +
      '    <div class="hero-label">' + (isNegative ? 'کسری فعلی صندوق ساختمان' : 'موجودی فعلی صندوق ساختمان') + '</div>' +
      '    <span class="hero-pill">' + esc(J.toPersianDigits(summary.unitCount)) + ' واحد</span>' +
      '  </div>' +
      '  <div class="hero-amount">' + esc(J.formatMoney(summary.cashBalance, cur)) + '</div>' +
      '  <div class="hero-progress">' +
      '    <div class="hero-progress-meta">' +
      '      <span>درصد وصول شارژ</span>' +
      '      <span>' + esc(J.toPersianDigits(summary.collectionRate)) + '٪</span>' +
      '    </div>' +
      '    <div class="hero-progress-track">' +
      '      <div class="hero-progress-fill" style="width:' + summary.collectionRate + '%"></div>' +
      '    </div>' +
      '  </div>' +
      '  <div class="hero-row">' +
      '    <div class="hero-mini">' +
      '      <div class="hero-mini-label">دریافتی</div>' +
      '      <div class="hero-mini-val">' + esc(J.formatMoney(summary.totalCollected, '')) + '</div>' +
      '    </div>' +
      '    <div class="hero-mini">' +
      '      <div class="hero-mini-label">بدهی کل</div>' +
      '      <div class="hero-mini-val">' + esc(J.formatMoney(summary.totalDebt, '')) + '</div>' +
      '    </div>' +
      '    <div class="hero-mini">' +
      '      <div class="hero-mini-label">هزینه‌ها</div>' +
      '      <div class="hero-mini-val">' + esc(J.formatMoney(summary.totalExpenses, '')) + '</div>' +
      '    </div>' +
      '  </div>' +
      '</div>' +

      '<div class="stats-grid">' +
      '  <button type="button" class="stat-box" data-action="go-tab" data-tab="units">' +
      '    <div class="stat-label"><span>تعداد واحدها</span><span>‹</span></div>' +
      '    <div class="stat-val primary">' + esc(J.toPersianDigits(summary.unitCount)) + ' واحد</div>' +
      '  </button>' +
      '  <button type="button" class="stat-box" data-action="go-debtors">' +
      '    <div class="stat-label"><span>وضعیت تسویه</span><span>‹</span></div>' +
      '    <div class="stat-val badge-wrap">' +
      '      <span class="badge badge-success">' + esc(J.toPersianDigits(summary.settledCount)) + ' تسویه</span>' +
      '      <span class="badge badge-danger">' + esc(J.toPersianDigits(summary.debtorCount)) + ' بدهکار</span>' +
      '    </div>' +
      '  </button>' +
      '  <button type="button" class="stat-box" data-action="go-tab" data-tab="charges">' +
      '    <div class="stat-label"><span>کل شارژ تعریف‌شده</span><span>‹</span></div>' +
      '    <div class="stat-val">' + esc(J.formatMoney(summary.totalCharged, cur)) + '</div>' +
      '  </button>' +
      '  <button type="button" class="stat-box" data-action="go-maintenance">' +
      '    <div class="stat-label"><span>تعمیرات باز</span><span>‹</span></div>' +
      '    <div class="stat-val ' + (openMaint > 0 ? 'danger' : 'success') + '">' + esc(J.toPersianDigits(openMaint)) + ' مورد</div>' +
      '  </button>' +
      '</div>' +

      '<div class="quick-actions">' +
      '  <button type="button" class="btn" data-action="open-charge-modal">+ تعریف شارژ ماهانه</button>' +
      '  <button type="button" class="btn btn-success" data-action="open-payment-modal">+ ثبت پرداخت</button>' +
      '  <button type="button" class="btn btn-soft" data-action="open-expense-modal">+ ثبت هزینه</button>' +
      '  <button type="button" class="btn btn-outline" data-action="open-maintenance-modal">+ درخواست تعمیر</button>' +
      '</div>' +

      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">آخرین فعالیت‌های مالی</h2>' +
      '    <button type="button" class="btn btn-outline btn-sm" data-action="open-buildings-manager">ساختمان‌ها</button>' +
      '  </div>' +
         recentHtml +
      '</div>'
    );
  }

  function buildFilteredUnitsHtml(active, summary) {
    var cur = active.currency || 'تومان';
    var q = normSearch(state.unitSearch);
    var rows = summary.perUnit.filter(function (row) {
      if (!q) return true;
      var u = row.unit;
      var hay = [u.number, u.ownerName, u.residentName, u.phone].map(normSearch).join(' ');
      return hay.indexOf(q) !== -1;
    });

    if (state.unitSort === 'debt_desc') {
      rows.sort(function (a, b) {
        if (b.debt !== a.debt) return b.debt - a.debt;
        return D.naturalCompareUnitNumber(a.unit.number, b.unit.number);
      });
    } else if (state.unitSort === 'area_desc') {
      rows.sort(function (a, b) {
        var diff = (Number(b.unit.area) || 0) - (Number(a.unit.area) || 0);
        if (diff !== 0) return diff;
        return D.naturalCompareUnitNumber(a.unit.number, b.unit.number);
      });
    }

    if (summary.perUnit.length === 0) {
      return (
        '<div class="empty-state">' +
        '  <div class="empty-art">' + ICONS.unit + '</div>' +
        '  <div class="empty-title">هنوز واحدی ثبت نشده</div>' +
        '  <div class="muted">واحدهای ساختمان را اضافه کنید تا بتوانید شارژ و پرداخت ثبت کنید.</div>' +
        '</div>'
      );
    }
    if (rows.length === 0) {
      return '<div class="empty-state"><div class="empty-title">واحدی با این جستجو پیدا نشد</div><div class="muted">عبارت جستجو را تغییر دهید یا پاک کنید.</div></div>';
    }

    return rows.map(function (row) {
      var u = row.unit;
      var badge = row.isSettled
        ? '<span class="badge badge-success">تسویه' + (row.credit > 0 ? (' (+' + esc(J.formatMoney(row.credit, '')) + ')') : '') + '</span>'
        : '<span class="badge badge-danger">بدهی: ' + esc(J.formatMoney(row.debt, cur)) + '</span>';
      return (
        '<div class="list-item">' +
        '  <div class="list-item-head">' +
        '    <div>' +
        '      <div class="list-item-title">واحد ' + esc(u.number) + ' • ' + esc(formatFloorLabel(u.floor)) + '</div>' +
        '      <div class="list-item-meta">' +
                 esc(D.occupancyLabel(u.occupancyStatus)) +
                 ' • ' + esc(J.toPersianDigits(u.area)) + ' متر' +
                 (u.ownerName ? (' • مالک: ' + esc(u.ownerName)) : '') +
                 (u.residentName ? (' • ساکن: ' + esc(u.residentName)) : '') +
                 (u.phone ? (' • ' + esc(J.toPersianDigits(u.phone))) : '') +
        '      </div>' +
        '    </div>' +
             badge +
        '  </div>' +
        '  <div class="list-item-meta" style="margin-top:6px;">' +
             'کل شارژ: ' + esc(J.formatMoney(row.charged, cur)) + ' | پرداختی: ' + esc(J.formatMoney(row.paid, cur)) +
        '  </div>' +
        '  <div class="list-item-actions">' +
        '    <button type="button" class="btn btn-success btn-sm" data-action="open-payment-modal" data-unit-id="' + esc(u.id) + '">پرداخت</button>' +
        '    <button type="button" class="btn btn-outline btn-sm" data-action="open-unit-ledger" data-unit-id="' + esc(u.id) + '">سوابق</button>' +
        '    <button type="button" class="btn btn-outline btn-sm" data-action="open-unit-notice" data-unit-id="' + esc(u.id) + '">اعلان بدهی</button>' +
        '    <button type="button" class="btn btn-soft btn-sm" data-action="edit-unit" data-id="' + esc(u.id) + '">ویرایش</button>' +
        '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-unit" data-id="' + esc(u.id) + '">حذف</button>' +
        '  </div>' +
        '</div>'
      );
    }).join('');
  }

  function renderUnits(active, summary) {
    return (
      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">واحدهای ' + esc(active.name) + '</h2>' +
      '    <div class="btn-row">' +
      '      <button type="button" class="btn btn-outline btn-sm" data-action="open-buildings-manager">ساختمان‌ها</button>' +
      '      <button type="button" class="btn btn-sm" data-action="open-unit-modal">+ واحد جدید</button>' +
      '    </div>' +
      '  </div>' +
      '  <div class="muted" style="margin-bottom:10px;">' +
           (active.address ? (esc(active.address) + ' • ') : '') +
           esc(J.toPersianDigits(active.floors || 1)) + ' طبقه • ' +
           esc(J.toPersianDigits(summary.unitCount)) + ' واحد ثبت‌شده' +
      '  </div>' +
      '  <div class="filter-bar">' +
      '    <div class="search-wrap">' + ICONS.search +
      '      <input id="unitSearchInput" class="search-input" type="search" value="' + esc(state.unitSearch) + '" placeholder="جستجوی شماره واحد، نام یا تماس..." aria-label="جستجوی واحدها">' +
      '    </div>' +
      '    <select id="unitSortSelect" class="sort-select" aria-label="مرتب‌سازی واحدها">' +
      '      <option value="number"' + (state.unitSort === 'number' ? ' selected' : '') + '>شماره واحد</option>' +
      '      <option value="debt_desc"' + (state.unitSort === 'debt_desc' ? ' selected' : '') + '>بیشترین بدهی</option>' +
      '      <option value="area_desc"' + (state.unitSort === 'area_desc' ? ' selected' : '') + '>متراژ</option>' +
      '    </select>' +
      '  </div>' +
      '  <div id="unitsList">' + buildFilteredUnitsHtml(active, summary) + '</div>' +
      '</div>'
    );
  }

  function renderCharges(active, summary) {
    var cur = active.currency || 'تومان';
    var filtered = summary.perUnit.filter(function (row) {
      if (state.chargeFilter === 'debtors') return !row.isSettled;
      if (state.chargeFilter === 'settled') return row.isSettled;
      return true;
    });

    var periods = state.chargePeriods.filter(function (p) { return p.buildingId === active.id; });
    var periodHtml = periods.length === 0
      ? '<div class="muted" style="padding:10px 0;">هنوز دوره شارژی تعریف نشده است.</div>'
      : periods.map(function (p) {
          var modeText = p.splitMode === 'equal' ? 'تقسیم مساوی' : (p.splitMode === 'area' ? 'بر اساس متراژ' : 'مبلغ سفارشی');
          var count = state.chargeItems.filter(function (c) { return c.periodId === p.id; }).length;
          return (
            '<div class="list-item">' +
            '  <div class="list-item-head">' +
            '    <div>' +
            '      <div class="list-item-title">' + esc(p.title || J.jalaliPeriodLabel(p.periodYm)) + '</div>' +
            '      <div class="list-item-meta">' + esc(J.jalaliPeriodLabel(p.periodYm)) + ' • ' + modeText + ' • ' + esc(J.toPersianDigits(count)) + ' واحد • ' + esc(J.isoToJalaliString(p.createdDate, false)) + '</div>' +
            '    </div>' +
            '    <span class="badge badge-primary">' + esc(J.formatMoney(p.totalAmount, cur)) + '</span>' +
            '  </div>' +
            '  <div class="list-item-actions">' +
            '    <button type="button" class="btn btn-soft btn-sm" data-action="open-charge-detail" data-id="' + esc(p.id) + '">جزئیات و ویرایش</button>' +
            '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-charge" data-id="' + esc(p.id) + '">حذف دوره</button>' +
            '  </div>' +
            '</div>'
          );
        }).join('');

    var unitDebtHtml = filtered.length === 0
      ? '<div class="muted" style="padding:10px 0;">موردی با این فیلتر پیدا نشد.</div>'
      : filtered.map(function (row) {
          return (
            '<div class="list-item">' +
            '  <div class="list-item-head">' +
            '    <div>' +
            '      <div class="list-item-title">واحد ' + esc(row.unit.number) + (row.unit.residentName ? (' • ' + esc(row.unit.residentName)) : '') + '</div>' +
            '      <div class="list-item-meta">شارژ: ' + esc(J.formatMoney(row.charged, cur)) + ' • پرداختی: ' + esc(J.formatMoney(row.paid, cur)) + '</div>' +
            '    </div>' +
            (row.isSettled
              ? '<span class="badge badge-success">تسویه' + (row.credit > 0 ? (' (+' + esc(J.formatMoney(row.credit, '')) + ')') : '') + '</span>'
              : '<span class="badge badge-danger">بدهی: ' + esc(J.formatMoney(row.debt, cur)) + '</span>') +
            '  </div>' +
            '  <div class="list-item-actions">' +
            '    <button type="button" class="btn btn-success btn-sm" data-action="open-payment-modal" data-unit-id="' + esc(row.unit.id) + '">ثبت پرداخت</button>' +
            '    <button type="button" class="btn btn-outline btn-sm" data-action="open-unit-ledger" data-unit-id="' + esc(row.unit.id) + '">تاریخچه</button>' +
            '    <button type="button" class="btn btn-outline btn-sm" data-action="open-unit-notice" data-unit-id="' + esc(row.unit.id) + '">اعلان بدهی</button>' +
            '  </div>' +
            '</div>'
          );
        }).join('');

    return (
      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">دوره‌های شارژ ماهانه</h2>' +
      '    <button type="button" class="btn btn-sm" data-action="open-charge-modal">+ تعریف شارژ</button>' +
      '  </div>' +
         periodHtml +
      '</div>' +

      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">وضعیت پرداخت واحدها</h2>' +
      '    <div class="btn-row">' +
      '      <button type="button" class="btn btn-outline btn-sm" data-action="open-all-debtors-notice">گزارش متنی</button>' +
      '      <button type="button" class="btn btn-success btn-sm" data-action="open-payment-modal">+ پرداخت</button>' +
      '    </div>' +
      '  </div>' +
      '  <div class="chips">' +
      '    <button type="button" class="chip ' + (state.chargeFilter === 'all' ? 'active' : '') + '" data-action="filter-charge" data-val="all">همه (' + esc(J.toPersianDigits(summary.unitCount)) + ')</button>' +
      '    <button type="button" class="chip ' + (state.chargeFilter === 'debtors' ? 'active' : '') + '" data-action="filter-charge" data-val="debtors">بدهکاران (' + esc(J.toPersianDigits(summary.debtorCount)) + ')</button>' +
      '    <button type="button" class="chip ' + (state.chargeFilter === 'settled' ? 'active' : '') + '" data-action="filter-charge" data-val="settled">تسویه‌شده (' + esc(J.toPersianDigits(summary.settledCount)) + ')</button>' +
      '  </div>' +
         unitDebtHtml +
      '</div>'
    );
  }

  function buildFilteredExpensesHtml(active) {
    var cur = active.currency || 'تومان';
    var q = normSearch(state.expenseSearch);
    var baseList = state.expenses.filter(function (e) { return e.buildingId === active.id; });
    var expList = baseList.filter(function (e) {
      if (state.expenseCategoryFilter !== 'all' && e.category !== state.expenseCategoryFilter) return false;
      if (!q) return true;
      var hay = [e.title, e.notes, D.categoryLabel(e.category)].map(normSearch).join(' ');
      return hay.indexOf(q) !== -1;
    });

    if (baseList.length === 0) {
      return (
        '<div class="empty-state">' +
        '  <div class="empty-art">' + ICONS.receipt + '</div>' +
        '  <div class="empty-title">هزینه‌ای ثبت نشده</div>' +
        '  <div class="muted">تمام هزینه‌ها همراه با دسته‌بندی و تصویر رسید قابل ثبت هستند.</div>' +
        '</div>'
      );
    }
    if (expList.length === 0) {
      return '<div class="empty-state"><div class="empty-title">هزینه‌ای با این فیلتر یافت نشد</div><div class="muted">دسته‌بندی یا عبارت جستجو را تغییر دهید.</div></div>';
    }

    return expList.map(function (e) {
      var receiptHtml = isSafeImageDataUrl(e.receiptDataUrl)
        ? '<button type="button" class="receipt-thumb-btn" data-action="open-lightbox" data-id="' + esc(e.id) + '" aria-label="مشاهده بزرگ تصویر رسید">' +
            '<img src="' + esc(e.receiptDataUrl) + '" alt="تصویر رسید ' + esc(e.title) + '" class="receipt-preview">' +
          '</button>'
        : '';
      return (
        '<div class="list-item">' +
        '  <div class="list-item-head">' +
        '    <div>' +
        '      <div class="list-item-title">' + esc(e.title) + '</div>' +
        '      <div class="list-item-meta">' + esc(D.categoryLabel(e.category)) + ' • ' + esc(J.isoToJalaliString(e.date, true)) + '</div>' +
        '    </div>' +
        '    <span class="badge badge-danger">' + esc(J.formatMoney(e.amount, cur)) + '</span>' +
        '  </div>' +
           (e.notes ? ('<div class="list-item-meta" style="margin-top:6px;">' + esc(e.notes) + '</div>') : '') +
           receiptHtml +
        '  <div class="list-item-actions">' +
        '    <button type="button" class="btn btn-soft btn-sm" data-action="edit-expense" data-id="' + esc(e.id) + '">ویرایش</button>' +
        '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-expense" data-id="' + esc(e.id) + '">حذف</button>' +
        '  </div>' +
        '</div>'
      );
    }).join('');
  }

  function renderExpensesTab(active) {
    var cur = active.currency || 'تومان';
    var switcher = (
      '<div class="chips">' +
      '  <button type="button" class="chip ' + (state.expensesSubTab === 'expenses' ? 'active' : '') + '" data-action="subtab-expenses" data-val="expenses">هزینه‌های ساختمان</button>' +
      '  <button type="button" class="chip ' + (state.expensesSubTab === 'maintenance' ? 'active' : '') + '" data-action="subtab-expenses" data-val="maintenance">درخواست‌های تعمیر</button>' +
      '</div>'
    );

    if (state.expensesSubTab === 'maintenance') {
      var allM = state.maintenance.filter(function (m) { return m.buildingId === active.id; });
      var list = allM.filter(function (m) {
        return state.maintenanceFilter === 'all' || m.status === state.maintenanceFilter;
      });
      var mChips = (
        '<div class="chips">' +
        '  <button type="button" class="chip ' + (state.maintenanceFilter === 'all' ? 'active' : '') + '" data-action="filter-maintenance" data-val="all">همه (' + esc(J.toPersianDigits(allM.length)) + ')</button>' +
        D.MAINTENANCE_STATUSES.map(function (st) {
          var cnt = allM.filter(function (m) { return m.status === st.id; }).length;
          return '<button type="button" class="chip ' + (state.maintenanceFilter === st.id ? 'active' : '') + '" data-action="filter-maintenance" data-val="' + st.id + '">' + st.label + ' (' + esc(J.toPersianDigits(cnt)) + ')</button>';
        }).join('') +
        '</div>'
      );
      var body = allM.length === 0
        ? '<div class="empty-state"><div class="empty-art">' + ICONS.wrench + '</div><div class="empty-title">درخواست تعمیری ثبت نشده</div><div class="muted">خرابی‌ها و پیگیری تعمیرات ساختمان را اینجا ثبت کنید.</div></div>'
        : (list.length === 0
            ? '<div class="empty-state"><div class="empty-title">درخواستی در این وضعیت نیست</div></div>'
            : list.map(function (m) {
                var badgeCls = m.status === 'done' ? 'badge-success' : (m.status === 'in_progress' ? 'badge-warning' : 'badge-neutral');
                return (
                  '<div class="list-item">' +
                  '  <div class="list-item-head">' +
                  '    <div>' +
                  '      <div class="list-item-title">' + esc(m.location) + '</div>' +
                  '      <div class="list-item-meta">' + esc(J.isoToJalaliString(m.date, true)) + (m.cost ? (' • برآورد/هزینه: ' + esc(J.formatMoney(m.cost, cur))) : '') + '</div>' +
                  '    </div>' +
                  '    <span class="badge ' + badgeCls + '">' + esc(D.maintenanceStatusLabel(m.status)) + '</span>' +
                  '  </div>' +
                  '  <div style="margin-top:6px;font-size:13px;">' + esc(m.description) + '</div>' +
                  '  <div class="list-item-actions">' +
                  '    <button type="button" class="btn btn-soft btn-sm" data-action="edit-maintenance" data-id="' + esc(m.id) + '">ویرایش / وضعیت</button>' +
                  '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-maintenance" data-id="' + esc(m.id) + '">حذف</button>' +
                  '  </div>' +
                  '</div>'
                );
              }).join(''));

      return (
        '<div class="card">' +
        '  <div class="card-header">' +
        '    <h2 class="card-title">تعمیرات و نگهداری</h2>' +
        '    <button type="button" class="btn btn-sm" data-action="open-maintenance-modal">+ درخواست جدید</button>' +
        '  </div>' +
           switcher + mChips + body +
        '</div>'
      );
    }

    var catChips = (
      '<div class="chips">' +
      '  <button type="button" class="chip ' + (state.expenseCategoryFilter === 'all' ? 'active' : '') + '" data-action="filter-expense-cat" data-val="all">همه دسته‌ها</button>' +
      D.EXPENSE_CATEGORIES.map(function (c) {
        return '<button type="button" class="chip ' + (state.expenseCategoryFilter === c.id ? 'active' : '') + '" data-action="filter-expense-cat" data-val="' + c.id + '">' + c.label + '</button>';
      }).join('') +
      '</div>'
    );

    return (
      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">ثبت و مدیریت هزینه‌ها</h2>' +
      '    <button type="button" class="btn btn-sm" data-action="open-expense-modal">+ هزینه جدید</button>' +
      '  </div>' +
         switcher +
      '  <div class="filter-bar">' +
      '    <div class="search-wrap">' + ICONS.search +
      '      <input id="expenseSearchInput" class="search-input" type="search" value="' + esc(state.expenseSearch) + '" placeholder="جستجو در عنوان یا توضیحات هزینه..." aria-label="جستجوی هزینه‌ها">' +
      '    </div>' +
      '  </div>' +
         catChips +
      '  <div id="expensesList">' + buildFilteredExpensesHtml(active) + '</div>' +
      '</div>'
    );
  }

  function renderReports(active, summary) {
    var cur = active.currency || 'تومان';
    var monthly = D.computeMonthlyReport(active.id, state.payments, state.expenses, J.isoToJalaliYearMonth);
    var catBreakdown = D.computeExpenseCategoryBreakdown(active.id, state.expenses);
    var maxVal = 1;
    monthly.forEach(function (r) {
      if (r.income > maxVal) maxVal = r.income;
      if (r.expense > maxVal) maxVal = r.expense;
    });

    var catHtml = catBreakdown.rows.length === 0
      ? '<div class="muted" style="text-align:center;padding:10px;">هنوز هزینه‌ای برای دسته‌بندی ثبت نشده است.</div>'
      : catBreakdown.rows.map(function (c) {
          var safeCat = ['repairs', 'cleaning', 'security', 'water', 'electricity', 'other'].indexOf(c.category) !== -1
            ? c.category : 'other';
          return (
            '<div class="chart-row">' +
            '  <div class="chart-label-row">' +
            '    <strong>' + esc(c.label) + ' <span class="muted">(' + esc(J.toPersianDigits(c.count)) + ' مورد)</span></strong>' +
            '    <span>' + esc(J.formatMoney(c.total, cur)) + ' • ' + esc(J.toPersianDigits(c.percent)) + '٪</span>' +
            '  </div>' +
            '  <div class="chart-track"><div class="cat-bar cat-' + safeCat + '" style="width:' + c.percent + '%"></div></div>' +
            '</div>'
          );
        }).join('');

    var chartHtml = monthly.length === 0
      ? '<div class="muted" style="text-align:center;padding:12px;">داده ماهانه‌ای برای نمایش وجود ندارد.</div>'
      : monthly.map(function (r) {
          var incW = 0;
          var expW = 0;
          if (typeof BigInt === 'function') {
            incW = Number((BigInt(Math.max(0, Math.trunc(r.income))) * BigInt(100)) / BigInt(maxVal));
            expW = Number((BigInt(Math.max(0, Math.trunc(r.expense))) * BigInt(100)) / BigInt(maxVal));
          } else {
            incW = Math.round((r.income * 100) / maxVal);
            expW = Math.round((r.expense * 100) / maxVal);
          }
          incW = Math.min(100, Math.max(0, incW));
          expW = Math.min(100, Math.max(0, expW));
          return (
            '<div class="chart-row">' +
            '  <div class="chart-label-row">' +
            '    <strong>' + esc(J.jalaliPeriodLabel(r.period)) + '</strong>' +
            '    <span class="' + (r.balance >= 0 ? 'badge badge-success' : 'badge badge-danger') + '">تراز: ' + esc(J.formatMoney(r.balance, cur)) + '</span>' +
            '  </div>' +
            '  <div class="muted">درآمد: ' + esc(J.formatMoney(r.income, cur)) + '</div>' +
            '  <div class="chart-track"><div class="chart-bar-income" style="width:' + incW + '%"></div></div>' +
            '  <div class="muted">هزینه: ' + esc(J.formatMoney(r.expense, cur)) + '</div>' +
            '  <div class="chart-track"><div class="chart-bar-expense" style="width:' + expW + '%"></div></div>' +
            '</div>'
          );
        }).join('');

    var unitRowsHtml = summary.perUnit.map(function (row) {
      return (
        '<div class="list-item">' +
        '  <div class="list-item-head">' +
        '    <div class="list-item-title">واحد ' + esc(row.unit.number) + (row.unit.residentName ? (' • ' + esc(row.unit.residentName)) : '') + '</div>' +
        '    <span class="badge ' + (row.isSettled ? 'badge-success' : 'badge-danger') + '">' +
               (row.isSettled ? ('تسویه' + (row.credit > 0 ? (' (+' + esc(J.formatMoney(row.credit, '')) + ')') : '')) : ('بدهکار: ' + esc(J.formatMoney(row.debt, cur)))) +
        '    </span>' +
        '  </div>' +
        '  <div class="list-item-meta">شارژ: ' + esc(J.formatMoney(row.charged, cur)) + ' | پرداختی: ' + esc(J.formatMoney(row.paid, cur)) + '</div>' +
        '  <div class="list-item-actions">' +
        '    <button type="button" class="btn btn-outline btn-sm" data-action="open-unit-notice" data-unit-id="' + esc(row.unit.id) + '">اعلان بدهی</button>' +
        '  </div>' +
        '</div>'
      );
    }).join('') || '<div class="muted">واحدی ثبت نشده است.</div>';

    return (
      '<div class="card">' +
      '  <h2 class="card-title" style="margin-bottom:10px;">خلاصه مالی ' + esc(active.name) + '</h2>' +
      '  <div class="stats-grid">' +
      '    <div class="stat-box"><div class="stat-label">مجموع شارژ</div><div class="stat-val">' + esc(J.formatMoney(summary.totalCharged, cur)) + '</div></div>' +
      '    <div class="stat-box"><div class="stat-label">مجموع دریافتی (' + esc(J.toPersianDigits(summary.paymentCount)) + ')</div><div class="stat-val success">' + esc(J.formatMoney(summary.totalCollected, cur)) + '</div></div>' +
      '    <div class="stat-box"><div class="stat-label">مجموع هزینه‌ها (' + esc(J.toPersianDigits(summary.expenseCount)) + ')</div><div class="stat-val danger">' + esc(J.formatMoney(summary.totalExpenses, cur)) + '</div></div>' +
      '    <div class="stat-box"><div class="stat-label">مانده صندوق (' + esc(J.toPersianDigits(summary.collectionRate)) + '٪ وصول)</div><div class="stat-val ' + (summary.cashBalance < 0 ? 'danger' : 'primary') + '">' + esc(J.formatMoney(summary.cashBalance, cur)) + '</div></div>' +
      '  </div>' +
      '</div>' +

      '<div class="card">' +
      '  <h2 class="card-title" style="margin-bottom:10px;">تفکیک هزینه‌ها بر اساس دسته‌بندی</h2>' +
         catHtml +
      '</div>' +

      '<div class="card">' +
      '  <h2 class="card-title" style="margin-bottom:10px;">گزارش ماهانه درآمد و هزینه</h2>' +
         chartHtml +
      '</div>' +

      '<div class="card">' +
      '  <div class="card-header">' +
      '    <h2 class="card-title">گزارش مالی هر واحد</h2>' +
      '    <button type="button" class="btn btn-soft btn-sm" data-action="open-all-debtors-notice">اعلان گروهی بدهکاران</button>' +
      '  </div>' +
         unitRowsHtml +
      '</div>' +

      '<div class="card">' +
      '  <h2 class="card-title" style="margin-bottom:8px;">پشتیبان‌گیری و خروجی گزارش</h2>' +
      '  <div class="muted" style="margin-bottom:10px;">خروجی CSV سازگار با اکسل و پشتیبان کامل JSON برای بازیابی امن اطلاعات.</div>' +
      '  <div class="btn-row">' +
      '    <button type="button" class="btn btn-soft" data-action="export-csv">خروجی CSV</button>' +
      '    <button type="button" class="btn" data-action="export-backup">پشتیبان کامل JSON</button>' +
      '    <button type="button" class="btn btn-outline" data-action="import-backup">بازیابی پشتیبان</button>' +
      '  </div>' +
      '</div>'
    );
  }

  function render() {
    renderHeader();
    syncBodyLock();
    var root = document.getElementById('appRoot');
    if (state.modalView) {
      root.innerHTML =
        '<section class="form-screen" role="dialog" aria-modal="true" aria-label="' + esc(state.modalView.title || 'فرم') + '">' +
        '  <div class="form-screen-header">' +
        '    <button type="button" class="form-back-btn" data-action="close-modal" aria-label="بازگشت">' +
               ICONS.back + '<span>بازگشت</span>' +
        '    </button>' +
        '    <h2 class="form-screen-title">' + esc(state.modalView.title || '') + '</h2>' +
        '  </div>' +
        '  <div class="form-screen-body">' +
             state.modalView.html +
        '  </div>' +
        '</section>';
      return;
    }
    var active = getActiveBuilding();
    if (!active) {
      root.innerHTML = renderNoBuildingWelcome();
      return;
    }
    var summary = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    if (state.tab === 'dashboard') root.innerHTML = renderDashboard(active, summary);
    else if (state.tab === 'units') root.innerHTML = renderUnits(active, summary);
    else if (state.tab === 'charges') root.innerHTML = renderCharges(active, summary);
    else if (state.tab === 'expenses') root.innerHTML = renderExpensesTab(active);
    else if (state.tab === 'reports') root.innerHTML = renderReports(active, summary);
  }

  function closeModal() {
    var wasOpen = Boolean(state.modalView);
    var restoreY = state.savedScrollY || 0;
    state.modal = null;
    state.modalView = null;
    var overlayRoot = document.getElementById('modalRoot');
    if (overlayRoot) {
      overlayRoot.className = 'hidden';
      overlayRoot.setAttribute('aria-hidden', 'true');
      overlayRoot.removeAttribute('aria-label');
      overlayRoot.innerHTML = '';
    }
    render();
    if (wasOpen) {
      try {
        window.scrollTo(0, restoreY);
      } catch (_) {
        // Ignore on older WebView
      }
    }
  }

  function openModalHtml(title, innerHtml) {
    if (!state.modalView) {
      state.savedScrollY = (typeof window.scrollY === 'number' ? window.scrollY : 0) ||
        (document.documentElement && document.documentElement.scrollTop) || 0;
    }
    var overlayRoot = document.getElementById('modalRoot');
    if (overlayRoot) {
      overlayRoot.className = 'hidden';
      overlayRoot.setAttribute('aria-hidden', 'true');
      overlayRoot.innerHTML = '';
    }
    state.modalView = {
      title: title || '',
      html: innerHtml || ''
    };
    render();
    try {
      window.scrollTo(0, 0);
    } catch (_) {
      // Ignore on older WebView
    }
    if (document.documentElement) document.documentElement.scrollTop = 0;
    if (document.body) document.body.scrollTop = 0;
  }

  function openLightbox(src, caption) {
    if (!isSafeImageDataUrl(src)) return;
    state.lightboxOpen = true;
    var root = document.getElementById('lightboxRoot');
    root.className = 'lightbox-backdrop';
    root.setAttribute('aria-hidden', 'false');
    root.innerHTML =
      '<img class="lightbox-img" src="' + esc(src) + '" alt="' + esc(caption || 'تصویر رسید') + '">' +
      (caption ? ('<div class="lightbox-caption">' + esc(caption) + '</div>') : '') +
      '<button type="button" class="btn btn-outline" style="color:#fff;border-color:rgba(255,255,255,0.4);" data-action="close-lightbox">بستن تصویر</button>';
    syncBodyLock();
  }

  function closeLightbox() {
    state.lightboxOpen = false;
    var root = document.getElementById('lightboxRoot');
    root.className = 'hidden';
    root.setAttribute('aria-hidden', 'true');
    root.innerHTML = '';
    syncBodyLock();
  }

  function setFormError(msg) {
    var el = document.getElementById('modalFormError');
    if (el) {
      el.textContent = msg;
      el.classList.remove('hidden');
      try {
        el.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
      } catch (_) {
        // Fallback for older WebView
      }
    }
  }

  function openConfirmModal(title, description, onConfirm, confirmLabel) {
    state.modal = { type: 'confirm', onConfirm: onConfirm };
    openModalHtml(
      title,
      '<p class="muted" style="font-size:13px;margin-top:0;line-height:1.7;">' + esc(description) + '</p>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn btn-danger" data-action="confirm-modal-ok">' + esc(confirmLabel || 'بله، حذف شود') + '</button>' +
      '</div>'
    );
  }

  function openNoticeModal(title, text, fileNamePrefix) {
    state.modal = { type: 'notice', text: text, fileNamePrefix: fileNamePrefix || 'peyk_debt_notice' };
    openModalHtml(
      title,
      '<div class="muted" style="margin-bottom:8px;">این متن آماده کپی و ارسال در گروه یا گفتگوی پیک است.</div>' +
      '<textarea id="noticeTextarea" class="notice-box" readonly>' + esc(text) + '</textarea>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">بستن</button>' +
      '  <button type="button" class="btn btn-soft" data-action="export-notice-txt">ذخیره فایل متنی</button>' +
      '  <button type="button" class="btn" data-action="copy-notice-text">کپی متن</button>' +
      '</div>'
    );
  }

  function openBuildingModal(existing) {
    var b = existing || {};
    var floorsVal = (b.floors !== undefined && b.floors !== null) ? b.floors : 4;
    state.modal = { type: 'building', id: b.id || null };
    openModalHtml(
      b.id ? 'ویرایش ساختمان' : 'افزودن ساختمان جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>نام ساختمان *</label><input id="fBName" type="text" value="' + esc(b.name || '') + '" placeholder="مثلاً برج سرو"></div>' +
      '<div class="field"><label>آدرس</label><input id="fBAddr" type="text" value="' + esc(b.address || '') + '" placeholder="آدرس کوتاه"></div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>نام مدیر</label><input id="fBManager" type="text" value="' + esc(b.managerName || '') + '"></div>' +
      '  <div class="field"><label>تعداد طبقات *</label><input id="fBFloors" type="text" inputmode="numeric" value="' + esc(floorsVal) + '"></div>' +
      '</div>' +
      '<div class="field"><label>واحد پول</label>' +
      '  <select id="fBCurrency">' +
      '    <option value="تومان"' + ((!b.currency || b.currency === 'تومان') ? ' selected' : '') + '>تومان</option>' +
      '    <option value="ریال"' + (b.currency === 'ریال' ? ' selected' : '') + '>ریال</option>' +
      '  </select>' +
      (b.id ? '  <div class="muted" style="margin-top:4px;">توجه: تغییر واحد پول، مبالغ ثبت‌شده قبلی را به‌صورت خودکار تبدیل نمی‌کند.</div>' : '') +
      '</div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn" data-action="save-building">ذخیره</button>' +
      '</div>'
    );
  }

  function openBuildingsManagerModal() {
    var active = getActiveBuilding();
    var activeId = active ? active.id : null;
    var rows = state.buildings.map(function (b) {
      var isCurrent = b.id === activeId;
      var unitCnt = state.units.filter(function (u) { return u.buildingId === b.id; }).length;
      return (
        '<div class="list-item">' +
        '  <div class="list-item-head">' +
        '    <div>' +
        '      <div class="list-item-title">' + esc(b.name) + (isCurrent ? ' <span class="badge badge-primary">فعال</span>' : '') + '</div>' +
        '      <div class="list-item-meta">' + esc(J.toPersianDigits(unitCnt)) + ' واحد • ' + esc(b.currency || 'تومان') + '</div>' +
        '    </div>' +
             (isCurrent ? '' : '<button type="button" class="btn btn-outline btn-sm" data-action="select-building-modal" data-id="' + esc(b.id) + '">انتخاب</button>') +
        '  </div>' +
        '  <div class="list-item-actions">' +
        '    <button type="button" class="btn btn-soft btn-sm" data-action="edit-building" data-id="' + esc(b.id) + '">ویرایش</button>' +
        '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-building" data-id="' + esc(b.id) + '">حذف</button>' +
        '  </div>' +
        '</div>'
      );
    }).join('') || '<div class="muted">ساختمانی ثبت نشده است.</div>';

    openModalHtml(
      'مدیریت ساختمان‌ها',
      rows +
      '<div class="modal-actions space-between">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">بستن</button>' +
      '  <button type="button" class="btn" data-action="open-building-modal">+ ساختمان جدید</button>' +
      '</div>'
    );
  }

  function openUnitModal(existing) {
    var u = existing || {};
    var floorVal = (u.floor !== undefined && u.floor !== null) ? u.floor : 1;
    var areaVal = (u.area !== undefined && u.area !== null) ? u.area : 100;
    state.modal = { type: 'unit', id: u.id || null };
    openModalHtml(
      u.id ? 'ویرایش واحد' : 'افزودن واحد جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>شماره واحد *</label><input id="fUNum" type="text" value="' + esc(u.number || '') + '" placeholder="مثلاً ۱۰۱"></div>' +
      '  <div class="field"><label>طبقه * (۰ همکف، منفی زیرزمین)</label><input id="fUFloor" type="text" inputmode="text" value="' + esc(floorVal) + '" placeholder="مثلاً 1 یا -1"></div>' +
      '</div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>متراژ (مترمربع) *</label><input id="fUArea" type="text" inputmode="numeric" value="' + esc(areaVal) + '"></div>' +
      '  <div class="field"><label>وضعیت سکونت</label>' +
      '    <select id="fUStatus">' +
             D.OCCUPANCY_STATUSES.map(function (s) {
               return '<option value="' + s.id + '"' + ((u.occupancyStatus || 'owner') === s.id ? ' selected' : '') + '>' + s.label + '</option>';
             }).join('') +
      '    </select>' +
      '  </div>' +
      '</div>' +
      '<div class="field"><label>نام مالک</label><input id="fUOwner" type="text" value="' + esc(u.ownerName || '') + '"></div>' +
      '<div class="field"><label>نام ساکن / مستأجر</label><input id="fUResident" type="text" value="' + esc(u.residentName || '') + '"></div>' +
      '<div class="field"><label>شماره تماس (اختیاری)</label><input id="fUPhone" type="tel" value="' + esc(u.phone || '') + '"></div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn" data-action="save-unit">ذخیره واحد</button>' +
      '</div>'
    );
  }

  function updateCustomChargeTotal() {
    var totalEl = document.getElementById('customChargeTotal');
    if (!totalEl) return;
    var inputs = document.querySelectorAll('.fChargeCustom');
    var sum = 0;
    var hasInvalid = false;
    for (var i = 0; i < inputs.length; i++) {
      var raw = inputs[i].value.trim();
      if (!raw) continue;
      var parsed = J.parseIntegerMoney(raw);
      if (parsed === null) {
        hasInvalid = true;
      } else {
        sum += parsed;
      }
    }
    totalEl.textContent = hasInvalid
      ? 'مقدار نامعتبر وجود دارد'
      : J.formatMoney(sum, activeCurrency());
  }

  function openChargeModal() {
    var active = getActiveBuilding();
    if (!active) return;
    var bUnits = state.units.filter(function (u) { return u.buildingId === active.id; });
    if (bUnits.length === 0) {
      showToast('ابتدا حداقل یک واحد برای ساختمان ثبت کنید.', 'error');
      return;
    }
    var curYm = J.currentJalaliYearMonth();
    state.modal = { type: 'charge' };
    var customInputs = bUnits.map(function (u) {
      return '<div class="field"><label>مبلغ واحد ' + esc(u.number) + ' (' + esc(active.currency) + ')</label>' +
        '<input type="text" inputmode="numeric" class="fChargeCustom" data-unit-id="' + esc(u.id) + '" placeholder="0"></div>';
    }).join('');

    openModalHtml(
      'تعریف شارژ ماهانه جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>عنوان دوره</label><input id="fCTitle" type="text" value="شارژ ' + esc(J.jalaliPeriodLabel(curYm)) + '"></div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>دوره شمسی (YYYY-MM) *</label><input id="fCPeriod" type="text" value="' + esc(curYm) + '" placeholder="1405-10"></div>' +
      '  <div class="field"><label>روش تقسیم</label>' +
      '    <select id="fCMode">' +
      '      <option value="equal">مساوی بین همه واحدها</option>' +
      '      <option value="area">بر اساس متراژ</option>' +
      '      <option value="custom">مبلغ سفارشی هر واحد</option>' +
      '    </select>' +
      '  </div>' +
      '</div>' +
      '<div id="fCTotalWrap" class="field"><label>مبلغ کل شارژ (' + esc(active.currency) + ') *</label><input id="fCTotal" type="text" inputmode="numeric" placeholder="مثلاً 6000000"></div>' +
      '<div id="fCCustomWrap" class="hidden">' +
      '  <div class="custom-total-bar"><span>جمع مبالغ سفارشی:</span><span id="customChargeTotal">' + esc(J.formatMoney(0, active.currency)) + '</span></div>' +
         customInputs +
      '</div>' +
      '<div class="muted" style="margin-bottom:4px;">تمام مبالغ به عدد صحیح محاسبه می‌شوند و مانده تقسیم بدون خطا بین واحدها سرشکن می‌گردد.</div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn" data-action="save-charge">محاسبه و ثبت</button>' +
      '</div>'
    );
  }

  function openChargeDetailModal(periodId) {
    var active = getActiveBuilding();
    var period = state.chargePeriods.find(function (p) { return p.id === periodId; });
    if (!active || !period) return;
    var cur = active.currency || 'تومان';
    var items = state.chargeItems
      .filter(function (c) { return c.periodId === periodId; })
      .sort(function (a, b) {
        var ua = getUnitById(a.unitId);
        var ub = getUnitById(b.unitId);
        return D.naturalCompareUnitNumber(ua ? ua.number : '', ub ? ub.number : '');
      });
    state.modal = { type: 'charge_detail', id: periodId };

    var itemsHtml = items.map(function (c) {
      var u = getUnitById(c.unitId);
      return (
        '<div class="list-item">' +
        '  <div class="list-item-head">' +
        '    <div>' +
        '      <div class="list-item-title">واحد ' + esc(u ? u.number : 'حذف‌شده') + '</div>' +
        '      <div class="list-item-meta">' + esc(u && u.residentName ? u.residentName : (u && u.ownerName ? u.ownerName : '—')) + '</div>' +
        '    </div>' +
        '    <span class="badge badge-primary">' + esc(J.formatMoney(c.amount, cur)) + '</span>' +
        '  </div>' +
        '</div>'
      );
    }).join('') || '<div class="muted">رکوردی برای این دوره یافت نشد.</div>';

    openModalHtml(
      'جزئیات و ویرایش دوره شارژ',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>عنوان دوره *</label><input id="fCDTitle" type="text" value="' + esc(period.title || '') + '"></div>' +
      '<div class="muted" style="margin-bottom:10px;">دوره: ' + esc(J.jalaliPeriodLabel(period.periodYm)) + ' • مجموع: ' + esc(J.formatMoney(period.totalAmount, cur)) + '</div>' +
      '<h4 style="margin:8px 0 6px;">سهم هر واحد (' + esc(J.toPersianDigits(items.length)) + ')</h4>' +
      itemsHtml +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">بستن</button>' +
      '  <button type="button" class="btn" data-action="save-charge-title">ذخیره عنوان</button>' +
      '</div>'
    );
  }

  function openPaymentModal(preselectUnitId, existingPayment) {
    var active = getActiveBuilding();
    if (!active) return;
    var bUnits = state.units.filter(function (u) { return u.buildingId === active.id; });
    if (bUnits.length === 0) {
      showToast('ابتدا حداقل یک واحد ثبت کنید.', 'error');
      return;
    }
    var p = existingPayment || null;
    var summary = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    var defaultUnitId = (p && p.unitId) || preselectUnitId || bUnits[0].id;
    var defaultRow = summary.perUnit.find(function (r) { return r.unit.id === defaultUnitId; });
    var cur = active.currency || 'تومان';
    var dateJ = J.toEnglishDigits(J.isoToJalaliString((p && p.date) || J.todayIso(), false));
    var initialAmt = p ? String(p.amount) : (defaultRow && defaultRow.debt > 0 ? String(defaultRow.debt) : '');
    state.modal = { type: 'payment', id: p ? p.id : null };

    var hintHtml = (!p && defaultRow && defaultRow.debt > 0)
      ? '<div id="pDebtHint" class="hint-banner">' +
        '  <span>بدهی فعلی این واحد: ' + esc(J.formatMoney(defaultRow.debt, cur)) + '</span>' +
        '  <button type="button" class="btn btn-sm btn-soft" data-action="fill-full-debt" data-debt="' + defaultRow.debt + '">تسویه کامل</button>' +
        '</div>'
      : '<div id="pDebtHint" class="hint-banner hidden"></div>';

    openModalHtml(
      p ? 'ویرایش پرداخت' : 'ثبت پرداخت جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>انتخاب واحد *</label>' +
      '  <select id="fPUnit">' +
           bUnits.map(function (u) {
             return '<option value="' + esc(u.id) + '"' + (u.id === defaultUnitId ? ' selected' : '') + '>واحد ' + esc(u.number) + (u.residentName ? (' - ' + esc(u.residentName)) : '') + '</option>';
           }).join('') +
      '  </select>' +
      '</div>' +
         hintHtml +
      '<div class="field-row">' +
      '  <div class="field"><label>مبلغ پرداختی (' + esc(cur) + ') *</label><input id="fPAmount" type="text" inputmode="numeric" value="' + esc(initialAmt) + '"></div>' +
      '  <div class="field"><label>تاریخ (شمسی یا میلادی) *</label><input id="fPDate" type="text" value="' + esc(dateJ) + '" placeholder="1405/10/02"></div>' +
      '</div>' +
      '<div class="field"><label>شماره پیگیری (اختیاری)</label><input id="fPRef" type="text" value="' + esc((p && p.reference) || '') + '" placeholder="کد پیگیری بانکی یا نقدی"></div>' +
      '<div class="field"><label>توضیحات</label><textarea id="fPNotes" placeholder="توضیح اختیاری">' + esc((p && p.notes) || '') + '</textarea></div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn btn-success" data-action="save-payment">' + (p ? 'ذخیره تغییرات' : 'ثبت پرداخت') + '</button>' +
      '</div>'
    );
  }

  function openUnitLedgerModal(unitId) {
    var active = getActiveBuilding();
    var u = getUnitById(unitId);
    if (!active || !u) return;
    var cur = active.currency || 'تومان';
    var summary = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    var row = summary.perUnit.find(function (r) { return r.unit.id === unitId; });
    var unitPayments = state.payments.filter(function (p) { return p.unitId === unitId; });
    var unitCharges = state.chargeItems.filter(function (c) { return c.unitId === unitId; });

    var payHtml = unitPayments.length === 0
      ? '<div class="muted">پرداختی ثبت نشده است.</div>'
      : unitPayments.map(function (p) {
          return (
            '<div class="list-item">' +
            '  <div class="list-item-head">' +
            '    <div><strong>' + esc(J.formatMoney(p.amount, cur)) + '</strong>' +
            '      <div class="list-item-meta">' + esc(J.isoToJalaliString(p.date, true)) + (p.reference ? (' • پیگیری: ' + esc(p.reference)) : '') + (p.notes ? (' • ' + esc(p.notes)) : '') + '</div>' +
            '    </div>' +
            '  </div>' +
            '  <div class="list-item-actions">' +
            '    <button type="button" class="btn btn-soft btn-sm" data-action="edit-payment" data-id="' + esc(p.id) + '">ویرایش</button>' +
            '    <button type="button" class="btn btn-danger btn-sm" data-action="confirm-delete-payment" data-id="' + esc(p.id) + '">حذف</button>' +
            '  </div>' +
            '</div>'
          );
        }).join('');

    var chargeHtml = unitCharges.length === 0
      ? '<div class="muted">شارژی ثبت نشده است.</div>'
      : unitCharges.map(function (c) {
          return '<div class="list-item"><div class="list-item-head"><span>' + esc(c.title || J.jalaliPeriodLabel(c.periodYm)) + '</span><strong>' + esc(J.formatMoney(c.amount, cur)) + '</strong></div></div>';
        }).join('');

    openModalHtml(
      'سوابق مالی واحد ' + u.number,
      '<div class="stats-grid">' +
      '  <div class="stat-box"><div class="stat-label">کل شارژ</div><div class="stat-val">' + esc(J.formatMoney(row ? row.charged : 0, cur)) + '</div></div>' +
      '  <div class="stat-box"><div class="stat-label">مانده بدهی</div><div class="stat-val ' + (row && row.debt > 0 ? 'danger' : 'success') + '">' + esc(J.formatMoney(row ? row.debt : 0, cur)) + '</div></div>' +
      '</div>' +
      '<h4 style="margin:8px 0 6px;">پرداخت‌های ثبت‌شده (' + esc(J.toPersianDigits(unitPayments.length)) + ')</h4>' + payHtml +
      '<h4 style="margin:12px 0 6px;">شارژهای منظور‌شده (' + esc(J.toPersianDigits(unitCharges.length)) + ')</h4>' + chargeHtml +
      '<div class="modal-actions space-between">' +
      '  <div class="btn-row">' +
      '    <button type="button" class="btn btn-outline btn-sm" data-action="close-modal">بستن</button>' +
      '    <button type="button" class="btn btn-soft btn-sm" data-action="open-unit-notice" data-unit-id="' + esc(u.id) + '">اعلان بدهی</button>' +
      '  </div>' +
      '  <button type="button" class="btn btn-success btn-sm" data-action="open-payment-modal" data-unit-id="' + esc(u.id) + '">+ پرداخت</button>' +
      '</div>'
    );
  }

  function openExpenseModal(existing) {
    var e = existing || {};
    var active = getActiveBuilding();
    var todayJ = J.toEnglishDigits(J.isoToJalaliString(e.date || J.todayIso(), false));
    var safeReceipt = isSafeImageDataUrl(e.receiptDataUrl) ? e.receiptDataUrl : null;
    state.modal = { type: 'expense', id: e.id || null, receiptDataUrl: safeReceipt };

    openModalHtml(
      e.id ? 'ویرایش هزینه' : 'ثبت هزینه جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>عنوان هزینه *</label><input id="fETitle" type="text" value="' + esc(e.title || '') + '" placeholder="مثلاً تعمیر آسانسور"></div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>دسته‌بندی</label>' +
      '    <select id="fECat">' +
             D.EXPENSE_CATEGORIES.map(function (c) {
               return '<option value="' + c.id + '"' + ((e.category || 'repairs') === c.id ? ' selected' : '') + '>' + c.label + '</option>';
             }).join('') +
      '    </select>' +
      '  </div>' +
      '  <div class="field"><label>مبلغ (' + esc(active ? active.currency : 'تومان') + ') *</label><input id="fEAmount" type="text" inputmode="numeric" value="' + esc((e.amount !== undefined && e.amount !== null) ? e.amount : '') + '"></div>' +
      '</div>' +
      '<div class="field"><label>تاریخ (شمسی یا میلادی) *</label><input id="fEDate" type="text" value="' + esc(todayJ) + '"></div>' +
      '<div class="field"><label>توضیحات</label><textarea id="fENotes">' + esc(e.notes || '') + '</textarea></div>' +
      '<div class="field">' +
      '  <label>تصویر رسید (اختیاری)</label>' +
      '  <div class="btn-row">' +
      '    <button type="button" class="btn btn-soft btn-sm" data-action="pick-receipt">انتخاب تصویر رسید</button>' +
      '    <button type="button" class="btn btn-outline btn-sm' + (safeReceipt ? '' : ' hidden') + '" id="btnRemoveReceipt" data-action="remove-receipt">حذف رسید</button>' +
      '  </div>' +
      '  <img id="receiptPreview" class="receipt-preview' + (safeReceipt ? '' : ' hidden') + '" style="margin-top:8px;"' + (safeReceipt ? (' src="' + esc(safeReceipt) + '"') : '') + ' alt="پیش‌نمایش رسید">' +
      '</div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn" data-action="save-expense">ذخیره هزینه</button>' +
      '</div>'
    );
  }

  function openMaintenanceModal(existing) {
    var m = existing || {};
    var todayJ = J.toEnglishDigits(J.isoToJalaliString(m.date || J.todayIso(), false));
    var costVal = (m.cost !== undefined && m.cost !== null && m.cost !== 0) ? m.cost : '';
    state.modal = { type: 'maintenance', id: m.id || null };

    openModalHtml(
      m.id ? 'ویرایش درخواست تعمیر' : 'ثبت درخواست تعمیر جدید',
      '<div id="modalFormError" class="form-error hidden"></div>' +
      '<div class="field"><label>محل خرابی *</label><input id="fMLoc" type="text" value="' + esc(m.location || '') + '" placeholder="مثلاً لابی یا پارکینگ"></div>' +
      '<div class="field"><label>شرح مشکل *</label><textarea id="fMDesc">' + esc(m.description || '') + '</textarea></div>' +
      '<div class="field-row">' +
      '  <div class="field"><label>تاریخ *</label><input id="fMDate" type="text" value="' + esc(todayJ) + '"></div>' +
      '  <div class="field"><label>وضعیت</label>' +
      '    <select id="fMStatus">' +
             D.MAINTENANCE_STATUSES.map(function (s) {
               return '<option value="' + s.id + '"' + ((m.status || 'registered') === s.id ? ' selected' : '') + '>' + s.label + '</option>';
             }).join('') +
      '    </select>' +
      '  </div>' +
      '</div>' +
      '<div class="field"><label>هزینه اختیاری (' + esc(activeCurrency()) + ')</label><input id="fMCost" type="text" inputmode="numeric" value="' + esc(costVal) + '"></div>' +
      '<div class="modal-actions">' +
      '  <button type="button" class="btn btn-outline" data-action="close-modal">انصراف</button>' +
      '  <button type="button" class="btn" data-action="save-maintenance">ذخیره</button>' +
      '</div>'
    );
  }

  async function handleSaveBuilding() {
    var name = D.sanitizeText(document.getElementById('fBName').value, 60);
    if (!name) return setFormError('نام ساختمان الزامی است.');
    var floors = J.parsePositiveInt(document.getElementById('fBFloors').value);
    if (floors === null) return setFormError('تعداد طبقات باید عدد صحیح مثبت باشد.');
    var address = D.sanitizeText(document.getElementById('fBAddr').value, 160);
    var managerName = D.sanitizeText(document.getElementById('fBManager').value, 60);
    var currency = document.getElementById('fBCurrency').value || 'تومان';
    var editId = state.modal && state.modal.id;
    var existing = editId ? state.buildings.find(function (b) { return b.id === editId; }) : null;
    var id = editId || D.generateId('bld');
    var payload = {
      id: id,
      name: name,
      address: address,
      managerName: managerName,
      floors: floors,
      currency: currency,
      createdAt: (existing && existing.createdAt) || new Date().toISOString()
    };
    await window.PeykPlugin.storage.set(COLLECTIONS.BUILDINGS, id, payload);
    await saveSelectedBuilding(id);
    await loadAllData();
    closeModal();
    render();
    showToast('ساختمان با موفقیت ذخیره شد.', 'success');
  }

  async function handleSaveUnit() {
    var active = getActiveBuilding();
    if (!active) return;
    var number = D.sanitizeText(document.getElementById('fUNum').value, 24);
    var floor = J.parseSignedInt(document.getElementById('fUFloor').value);
    var area = J.parsePositiveInt(document.getElementById('fUArea').value);
    if (!number) return setFormError('شماره واحد الزامی است.');
    if (floor === null || floor < -20 || floor > 200) {
      return setFormError('شماره طبقه باید عدد صحیح معتبر باشد (مثلاً -1 تا 200).');
    }
    if (area === null) return setFormError('متراژ واحد باید عدد صحیح مثبت باشد.');

    var id = (state.modal && state.modal.id) || D.generateId('unit');
    var normNum = normSearch(number);
    var duplicate = state.units.some(function (u) {
      return u.buildingId === active.id &&
        u.id !== id &&
        normSearch(u.number || '') === normNum;
    });
    if (duplicate) {
      return setFormError('شماره واحد «' + number + '» قبلاً در این ساختمان ثبت شده است.');
    }

    var payload = {
      id: id,
      buildingId: active.id,
      number: number,
      floor: floor,
      area: area,
      ownerName: D.sanitizeText(document.getElementById('fUOwner').value, 60),
      residentName: D.sanitizeText(document.getElementById('fUResident').value, 60),
      phone: D.sanitizeText(document.getElementById('fUPhone').value, 24),
      occupancyStatus: document.getElementById('fUStatus').value || 'owner'
    };
    await window.PeykPlugin.storage.set(COLLECTIONS.UNITS, id, payload);
    await loadAllData();
    closeModal();
    render();
    showToast('واحد با موفقیت ذخیره شد.', 'success');
  }

  async function handleSaveCharge() {
    var active = getActiveBuilding();
    if (!active) return;
    var bUnits = state.units.filter(function (u) { return u.buildingId === active.id; });
    var rawPeriod = J.toEnglishDigits(document.getElementById('fCPeriod').value || '').trim().replace(/\//g, '-');
    var ymMatch = /^(\d{4})-(\d{1,2})$/.exec(rawPeriod);
    var ymMonth = ymMatch ? parseInt(ymMatch[2], 10) : 0;
    if (!ymMatch || ymMonth < 1 || ymMonth > 12) {
      return setFormError('دوره شمسی باید به فرمت YYYY-MM با ماه ۰۱ تا ۱۲ باشد (مثلاً 1405-10).');
    }
    var periodYm = ymMatch[1] + '-' + (ymMonth < 10 ? ('0' + ymMonth) : String(ymMonth));
    var title = D.sanitizeText(document.getElementById('fCTitle').value, 80) || ('شارژ ' + J.jalaliPeriodLabel(periodYm));
    var mode = document.getElementById('fCMode').value;

    var totalAmount = 0;
    var customMap = Object.create(null);
    if (mode === 'custom') {
      var inputs = document.querySelectorAll('.fChargeCustom');
      for (var i = 0; i < inputs.length; i++) {
        var uid = inputs[i].getAttribute('data-unit-id');
        var rawVal = inputs[i].value;
        var parsed = rawVal.trim() === '' ? 0 : J.parseIntegerMoney(rawVal);
        if (parsed === null) return setFormError('مبالغ سفارشی باید عدد صحیح بدون اعشار باشند.');
        customMap[uid] = parsed;
      }
    } else {
      totalAmount = J.parsePositiveInt(document.getElementById('fCTotal').value);
      if (totalAmount === null) return setFormError('مبلغ کل شارژ باید عدد صحیح مثبت باشد.');
    }

    var calc;
    try {
      calc = D.calculateChargeAllocations(bUnits, mode, totalAmount, customMap);
    } catch (err) {
      return setFormError(err.message || 'خطا در محاسبه شارژ');
    }

    var periodId = D.generateId('chg');
    var nowIso = new Date().toISOString();
    var todayIso = J.todayIso();
    var periodPayload = {
      id: periodId,
      buildingId: active.id,
      periodYm: periodYm,
      title: title,
      splitMode: mode,
      totalAmount: calc.totalAmount,
      createdDate: todayIso,
      createdAt: nowIso
    };

    var upserts = [{
      collection: COLLECTIONS.CHARGE_PERIODS,
      recordId: periodId,
      payload: periodPayload
    }];

    calc.allocations.forEach(function (alloc) {
      var itemId = D.generateId('cit');
      upserts.push({
        collection: COLLECTIONS.CHARGE_ITEMS,
        recordId: itemId,
        payload: {
          id: itemId,
          periodId: periodId,
          buildingId: active.id,
          unitId: alloc.unitId,
          periodYm: periodYm,
          title: title,
          amount: alloc.amount
        }
      });
    });

    await batchChunked(upserts, []);
    await loadAllData();
    closeModal();
    render();
    showToast('دوره شارژ به‌صورت اتمیک ثبت شد.', 'success');
  }

  async function handleSaveChargeTitle() {
    var periodId = state.modal && state.modal.id;
    var period = state.chargePeriods.find(function (p) { return p.id === periodId; });
    if (!period) return;
    var newTitle = D.sanitizeText(document.getElementById('fCDTitle').value, 80);
    if (!newTitle) return setFormError('عنوان دوره شارژ نمی‌تواند خالی باشد.');

    var updatedPeriod = Object.assign({}, period, { title: newTitle });
    var upserts = [{
      collection: COLLECTIONS.CHARGE_PERIODS,
      recordId: periodId,
      payload: updatedPeriod
    }];
    state.chargeItems.filter(function (c) { return c.periodId === periodId; }).forEach(function (c) {
      upserts.push({
        collection: COLLECTIONS.CHARGE_ITEMS,
        recordId: c.id,
        payload: Object.assign({}, c, { title: newTitle })
      });
    });
    await batchChunked(upserts, []);
    await loadAllData();
    closeModal();
    render();
    showToast('عنوان دوره شارژ به‌روزرسانی شد.', 'success');
  }

  async function handleSavePayment() {
    var active = getActiveBuilding();
    if (!active) return;
    var unitId = document.getElementById('fPUnit').value;
    var unit = getUnitById(unitId);
    var amount = J.parsePositiveInt(document.getElementById('fPAmount').value);
    var dateIso = J.parseJalaliInputToIso(document.getElementById('fPDate').value);
    if (!unit) return setFormError('لطفاً واحد را انتخاب کنید.');
    if (amount === null) return setFormError('مبلغ پرداختی باید عدد صحیح مثبت باشد.');
    if (!dateIso) return setFormError('تاریخ واردشده معتبر نیست (مثلاً 1405/10/02).');

    var editId = state.modal && state.modal.id;
    var existing = editId ? state.payments.find(function (x) { return x.id === editId; }) : null;
    var id = editId || D.generateId('pay');
    await window.PeykPlugin.storage.set(COLLECTIONS.PAYMENTS, id, {
      id: id,
      buildingId: active.id,
      unitId: unit.id,
      unitNumber: unit.number,
      amount: amount,
      date: dateIso,
      reference: D.sanitizeText(document.getElementById('fPRef').value, 60),
      notes: D.sanitizeText(document.getElementById('fPNotes').value, 200),
      createdAt: (existing && existing.createdAt) || new Date().toISOString()
    });
    await loadAllData();
    closeModal();
    render();
    showToast(existing ? 'تغییرات پرداخت ذخیره شد.' : 'پرداخت ثبت و بدهی واحد به‌روزرسانی شد.', 'success');
  }

  async function handleSaveExpense() {
    var active = getActiveBuilding();
    if (!active) return;
    var title = D.sanitizeText(document.getElementById('fETitle').value, 80);
    var amount = J.parsePositiveInt(document.getElementById('fEAmount').value);
    var dateIso = J.parseJalaliInputToIso(document.getElementById('fEDate').value);
    if (!title) return setFormError('عنوان هزینه الزامی است.');
    if (amount === null) return setFormError('مبلغ هزینه باید عدد صحیح مثبت باشد.');
    if (!dateIso) return setFormError('تاریخ واردشده معتبر نیست.');

    var editId = state.modal && state.modal.id;
    var existing = editId ? state.expenses.find(function (x) { return x.id === editId; }) : null;
    var id = editId || D.generateId('exp');
    await window.PeykPlugin.storage.set(COLLECTIONS.EXPENSES, id, {
      id: id,
      buildingId: active.id,
      title: title,
      category: document.getElementById('fECat').value || 'other',
      amount: amount,
      date: dateIso,
      notes: D.sanitizeText(document.getElementById('fENotes').value, 300),
      receiptDataUrl: (state.modal && state.modal.receiptDataUrl) || null,
      createdAt: (existing && existing.createdAt) || new Date().toISOString()
    });
    await loadAllData();
    closeModal();
    render();
    showToast('هزینه با موفقیت ذخیره شد.', 'success');
  }

  async function handleSaveMaintenance() {
    var active = getActiveBuilding();
    if (!active) return;
    var loc = D.sanitizeText(document.getElementById('fMLoc').value, 80);
    var desc = D.sanitizeText(document.getElementById('fMDesc').value, 300);
    var dateIso = J.parseJalaliInputToIso(document.getElementById('fMDate').value);
    var costRaw = document.getElementById('fMCost').value.trim();
    var cost = costRaw ? J.parseIntegerMoney(costRaw) : 0;
    if (!loc) return setFormError('محل خرابی الزامی است.');
    if (!desc) return setFormError('شرح مشکل الزامی است.');
    if (!dateIso) return setFormError('تاریخ معتبر نیست.');
    if (cost === null) return setFormError('هزینه باید عدد صحیح بدون اعشار باشد.');

    var editId = state.modal && state.modal.id;
    var existing = editId ? state.maintenance.find(function (x) { return x.id === editId; }) : null;
    var id = editId || D.generateId('mnt');
    await window.PeykPlugin.storage.set(COLLECTIONS.MAINTENANCE, id, {
      id: id,
      buildingId: active.id,
      location: loc,
      description: desc,
      date: dateIso,
      status: document.getElementById('fMStatus').value || 'registered',
      cost: cost,
      createdAt: (existing && existing.createdAt) || new Date().toISOString()
    });
    await loadAllData();
    closeModal();
    render();
    showToast('درخواست تعمیر ذخیره شد.', 'success');
  }

  async function handleCopyNotice() {
    var textarea = document.getElementById('noticeTextarea');
    var text = textarea ? textarea.value : ((state.modal && state.modal.text) || '');
    if (!text) return;
    try {
      if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
        await navigator.clipboard.writeText(text);
        showToast('متن اعلان کپی شد.', 'success');
        return;
      }
    } catch (_) {
      // Fallback below
    }
    if (textarea) {
      textarea.focus();
      textarea.select();
      try {
        var ok = document.execCommand && document.execCommand('copy');
        if (ok) {
          showToast('متن اعلان کپی شد.', 'success');
          return;
        }
      } catch (_) {
        // Manual copy message below
      }
    }
    showToast('متن انتخاب شد؛ می‌توانید به‌صورت دستی کپی کنید.', '');
  }

  async function handleExportCsv() {
    var active = getActiveBuilding();
    if (!active) return;
    var summary = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    var csv = D.buildFinancialCsv(active, summary, state.expenses, state.payments);
    var res = await window.PeykPlugin.files.exportText(
      'building_report_' + J.todayIso() + '.csv',
      csv,
      'text/csv'
    );
    if (res && res.saved) {
      showToast('گزارش CSV ذخیره شد.', 'success');
    } else if (!res || !res.cancelled) {
      showToast('ذخیره فایل ناموفق بود.', 'error');
    }
  }

  async function handleExportBackup() {
    var backup = await window.PeykPlugin.storage.exportBackup();
    var res = await window.PeykPlugin.files.exportText(
      'peyk_building_backup_' + J.todayIso() + '.json',
      backup.json,
      'application/json'
    );
    if (res && res.saved) {
      showToast('فایل پشتیبان با موفقیت ذخیره شد.', 'success');
    } else if (!res || !res.cancelled) {
      showToast('ذخیره فایل ناموفق بود.', 'error');
    }
  }

  async function handleImportBackup() {
    var picked = await window.PeykPlugin.files.importText(['application/json', 'text/plain']);
    if (!picked || !picked.selected || !picked.content) return;
    var previewCount = null;
    try {
      var parsed = JSON.parse(String(picked.content).replace(/^\uFEFF/, ''));
      if (!parsed || parsed.format !== 'peyk-plugin-backup' || !Array.isArray(parsed.records)) {
        throw new Error('فرمت فایل پشتیبان نامعتبر است.');
      }
      if (parsed.pluginId !== 'ir.peyk.building') {
        throw new Error('این فایل پشتیبان متعلق به افزونه دیگری است.');
      }
      for (var ri = 0; ri < parsed.records.length; ri++) {
        var rec = parsed.records[ri];
        if (!rec || typeof rec !== 'object' || typeof rec.collection !== 'string' || !rec.collection.trim() || typeof rec.recordId !== 'string' || !rec.recordId.trim()) {
          throw new Error('ساختار یکی از رکوردهای پشتیبان نامعتبر است.');
        }
      }
      previewCount = parsed.records.length;
    } catch (err) {
      showToast((err && err.message) || 'فایل پشتیبان نامعتبر است.', 'error');
      return;
    }
    openConfirmModal(
      'بازیابی فایل پشتیبان',
      'این فایل شامل ' + J.toPersianDigits(previewCount) + ' رکورد است. با تأیید، تمام اطلاعات فعلی مدیریت ساختمان جایگزین خواهند شد.',
      async function () {
        var res = await window.PeykPlugin.storage.importBackup(picked.content);
        state.unitSearch = '';
        state.expenseSearch = '';
        state.expenseCategoryFilter = 'all';
        state.chargeFilter = 'all';
        state.maintenanceFilter = 'all';
        await loadAllData();
        render();
        showToast('بازیابی کامل شد (' + J.toPersianDigits(res.count) + ' رکورد).', 'success');
      },
      'بله، جایگزین شود'
    );
  }

  async function handleAction(action, el) {
    var asyncActions = {
      'confirm-modal-ok': true,
      'select-building-modal': true,
      'save-building': true,
      'save-unit': true,
      'save-charge': true,
      'save-charge-title': true,
      'save-payment': true,
      'save-expense': true,
      'save-maintenance': true,
      'pick-receipt': true,
      'export-csv': true,
      'export-backup': true,
      'import-backup': true,
      'export-notice-txt': true,
      'copy-notice-text': true
    };
    if (asyncActions[action] && state.isBusy) return;
    if (asyncActions[action]) state.isBusy = true;
    try {
      if (action === 'close-lightbox') return closeLightbox();
      if (action === 'close-modal') return closeModal();
      if (action === 'confirm-modal-ok' && state.modal && state.modal.onConfirm) {
        var fn = state.modal.onConfirm;
        closeModal();
        await fn();
        return;
      }

      if (action === 'go-tab') {
        state.tab = el.getAttribute('data-tab') || 'dashboard';
        render();
        try { window.scrollTo(0, 0); } catch (_) {}
        return;
      }
      if (action === 'go-debtors') {
        state.tab = 'charges';
        state.chargeFilter = 'debtors';
        render();
        try { window.scrollTo(0, 0); } catch (_) {}
        return;
      }
      if (action === 'go-maintenance') {
        state.tab = 'expenses';
        state.expensesSubTab = 'maintenance';
        render();
        try { window.scrollTo(0, 0); } catch (_) {}
        return;
      }

      if (action === 'open-building-modal') return openBuildingModal(null);
      if (action === 'open-buildings-manager') return openBuildingsManagerModal();
      if (action === 'edit-building') {
        var bId = el.getAttribute('data-id');
        var foundB = state.buildings.find(function (b) { return b.id === bId; });
        if (!foundB) return;
        return openBuildingModal(foundB);
      }
      if (action === 'select-building-modal') {
        await saveSelectedBuilding(el.getAttribute('data-id'));
        closeModal();
        render();
        return;
      }
      if (action === 'confirm-delete-building') {
        var delBId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف ساختمان',
          'آیا مطمئن هستید؟ تمام واحدها، شارژها، پرداخت‌ها، هزینه‌ها و تعمیرات این ساختمان حذف می‌شوند.',
          async function () {
            var deletes = [{ collection: COLLECTIONS.BUILDINGS, recordId: delBId }];
            state.units.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.UNITS, recordId: x.id }); });
            state.chargePeriods.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.CHARGE_PERIODS, recordId: x.id }); });
            state.chargeItems.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.CHARGE_ITEMS, recordId: x.id }); });
            state.payments.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.PAYMENTS, recordId: x.id }); });
            state.expenses.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.EXPENSES, recordId: x.id }); });
            state.maintenance.filter(function (x) { return x.buildingId === delBId; }).forEach(function (x) { deletes.push({ collection: COLLECTIONS.MAINTENANCE, recordId: x.id }); });
            await batchChunked([], deletes);
            await loadAllData();
            if (state.selectedBuildingId !== delBId) {
              await saveSelectedBuilding(state.selectedBuildingId);
            } else {
              await saveSelectedBuilding(null);
            }
            render();
            showToast('ساختمان حذف شد.', 'success');
          }
        );
      }
      if (action === 'save-building') return await handleSaveBuilding();

      if (action === 'open-unit-modal') return openUnitModal(null);
      if (action === 'edit-unit') {
        var uId = el.getAttribute('data-id');
        var foundU = getUnitById(uId);
        if (!foundU) return;
        return openUnitModal(foundU);
      }
      if (action === 'save-unit') return await handleSaveUnit();
      if (action === 'confirm-delete-unit') {
        var delUId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف واحد',
          'با حذف واحد، شارژها و پرداخت‌های مرتبط با این واحد نیز حذف خواهند شد.',
          async function () {
            var dels = [{ collection: COLLECTIONS.UNITS, recordId: delUId }];
            state.chargeItems.filter(function (c) { return c.unitId === delUId; }).forEach(function (c) { dels.push({ collection: COLLECTIONS.CHARGE_ITEMS, recordId: c.id }); });
            state.payments.filter(function (p) { return p.unitId === delUId; }).forEach(function (p) { dels.push({ collection: COLLECTIONS.PAYMENTS, recordId: p.id }); });
            await batchChunked([], dels);
            await loadAllData();
            render();
            showToast('واحد حذف شد.', 'success');
          }
        );
      }

      if (action === 'open-charge-modal') return openChargeModal();
      if (action === 'open-charge-detail') return openChargeDetailModal(el.getAttribute('data-id'));
      if (action === 'save-charge') return await handleSaveCharge();
      if (action === 'save-charge-title') return await handleSaveChargeTitle();
      if (action === 'confirm-delete-charge') {
        var delPId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف دوره شارژ',
          'تمام بدهی‌های صادرشده برای واحدها در این دوره به‌صورت اتمیک حذف می‌شوند.',
          async function () {
            var dels = [{ collection: COLLECTIONS.CHARGE_PERIODS, recordId: delPId }];
            state.chargeItems.filter(function (c) { return c.periodId === delPId; }).forEach(function (c) { dels.push({ collection: COLLECTIONS.CHARGE_ITEMS, recordId: c.id }); });
            await batchChunked([], dels);
            await loadAllData();
            render();
            showToast('دوره شارژ حذف شد.', 'success');
          }
        );
      }
      if (action === 'filter-charge') {
        state.chargeFilter = el.getAttribute('data-val') || 'all';
        return render();
      }

      if (action === 'open-payment-modal') return openPaymentModal(el.getAttribute('data-unit-id'), null);
      if (action === 'edit-payment') {
        var pId = el.getAttribute('data-id');
        var foundP = state.payments.find(function (x) { return x.id === pId; });
        if (!foundP) return;
        return openPaymentModal(foundP.unitId, foundP);
      }
      if (action === 'fill-full-debt') {
        var amtEl = document.getElementById('fPAmount');
        if (amtEl) amtEl.value = el.getAttribute('data-debt') || '';
        return;
      }
      if (action === 'save-payment') return await handleSavePayment();
      if (action === 'open-unit-ledger') return openUnitLedgerModal(el.getAttribute('data-unit-id'));
      if (action === 'confirm-delete-payment') {
        var delPayId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف رکورد پرداخت',
          'با حذف این پرداخت، بدهی واحد دوباره محاسبه می‌شود.',
          async function () {
            await window.PeykPlugin.storage.delete(COLLECTIONS.PAYMENTS, delPayId);
            await loadAllData();
            render();
            showToast('پرداخت حذف شد.', 'success');
          }
        );
      }

      if (action === 'open-unit-notice') {
        var activeB = getActiveBuilding();
        var nUnitId = el.getAttribute('data-unit-id');
        if (!activeB || !nUnitId) return;
        var nSummary = D.computeBuildingSummary(activeB.id, state.units, state.chargeItems, state.payments, state.expenses);
        var nRow = nSummary.perUnit.find(function (r) { return r.unit.id === nUnitId; });
        if (!nRow) return;
        var noticeTxt = D.buildUnitDebtNoticeText(activeB, nRow, J.formatMoney, J.toPersianDigits);
        var safeUnitSuffix = J.toEnglishDigits(nRow.unit.number).replace(/[^a-zA-Z0-9._-]/g, '_');
        return openNoticeModal('اعلان بدهی واحد ' + nRow.unit.number, noticeTxt, 'debt_notice_unit_' + (safeUnitSuffix || 'unit'));
      }
      if (action === 'open-all-debtors-notice') {
        var actB = getActiveBuilding();
        if (!actB) return;
        var allSum = D.computeBuildingSummary(actB.id, state.units, state.chargeItems, state.payments, state.expenses);
        var allTxt = D.buildAllDebtorsNoticeText(actB, allSum, J.formatMoney, J.toPersianDigits);
        return openNoticeModal('گزارش گروهی بدهکاران شارژ', allTxt, 'debtors_report_' + J.todayIso());
      }
      if (action === 'copy-notice-text') return await handleCopyNotice();
      if (action === 'export-notice-txt' && state.modal && state.modal.type === 'notice') {
        var rawPrefix = String(state.modal.fileNamePrefix || 'peyk_notice').replace(/[^a-zA-Z0-9._-]/g, '_');
        var saved = await window.PeykPlugin.files.exportText(
          (rawPrefix || 'peyk_notice') + '.txt',
          state.modal.text,
          'text/plain'
        );
        if (saved && saved.saved) {
          showToast('فایل متنی اعلان ذخیره شد.', 'success');
        } else if (!saved || !saved.cancelled) {
          showToast('ذخیره فایل ناموفق بود.', 'error');
        }
        return;
      }

      if (action === 'subtab-expenses') {
        state.expensesSubTab = el.getAttribute('data-val') || 'expenses';
        return render();
      }
      if (action === 'filter-expense-cat') {
        state.expenseCategoryFilter = el.getAttribute('data-val') || 'all';
        return render();
      }
      if (action === 'filter-maintenance') {
        state.maintenanceFilter = el.getAttribute('data-val') || 'all';
        return render();
      }
      if (action === 'open-expense-modal') return openExpenseModal(null);
      if (action === 'edit-expense') {
        var eId = el.getAttribute('data-id');
        var foundE = state.expenses.find(function (x) { return x.id === eId; });
        if (!foundE) return;
        return openExpenseModal(foundE);
      }
      if (action === 'open-lightbox') {
        var lbId = el.getAttribute('data-id');
        var lbExp = state.expenses.find(function (x) { return x.id === lbId; });
        if (lbExp && isSafeImageDataUrl(lbExp.receiptDataUrl)) {
          return openLightbox(lbExp.receiptDataUrl, lbExp.title + ' • ' + J.formatMoney(lbExp.amount, activeCurrency()));
        }
        return;
      }
      if (action === 'save-expense') return await handleSaveExpense();
      if (action === 'confirm-delete-expense') {
        var delEId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف هزینه',
          'آیا از حذف این رکورد هزینه مطمئن هستید؟',
          async function () {
            await window.PeykPlugin.storage.delete(COLLECTIONS.EXPENSES, delEId);
            await loadAllData();
            render();
            showToast('هزینه حذف شد.', 'success');
          }
        );
      }
      if (action === 'pick-receipt') {
        var picked = await window.PeykPlugin.media.pickImage();
        if (picked && picked.selected && isSafeImageDataUrl(picked.dataUrl) && state.modal && state.modal.type === 'expense') {
          state.modal.receiptDataUrl = picked.dataUrl;
          var prev = document.getElementById('receiptPreview');
          var rm = document.getElementById('btnRemoveReceipt');
          if (prev) { prev.setAttribute('src', picked.dataUrl); prev.classList.remove('hidden'); }
          if (rm) rm.classList.remove('hidden');
          showToast('تصویر رسید پیوست شد.', 'success');
        } else if (picked && picked.selected && !isSafeImageDataUrl(picked.dataUrl)) {
          showToast('فرمت تصویر انتخاب‌شده معتبر نیست.', 'error');
        }
        return;
      }
      if (action === 'remove-receipt' && state.modal && state.modal.type === 'expense') {
        state.modal.receiptDataUrl = null;
        var pEl = document.getElementById('receiptPreview');
        var rmBtn = document.getElementById('btnRemoveReceipt');
        if (pEl) { pEl.removeAttribute('src'); pEl.classList.add('hidden'); }
        if (rmBtn) rmBtn.classList.add('hidden');
        return;
      }

      if (action === 'open-maintenance-modal') return openMaintenanceModal(null);
      if (action === 'edit-maintenance') {
        var mId = el.getAttribute('data-id');
        var foundM = state.maintenance.find(function (x) { return x.id === mId; });
        if (!foundM) return;
        return openMaintenanceModal(foundM);
      }
      if (action === 'save-maintenance') return await handleSaveMaintenance();
      if (action === 'confirm-delete-maintenance') {
        var delMId = el.getAttribute('data-id');
        return openConfirmModal(
          'حذف درخواست تعمیر',
          'آیا از حذف این درخواست تعمیر مطمئن هستید؟',
          async function () {
            await window.PeykPlugin.storage.delete(COLLECTIONS.MAINTENANCE, delMId);
            await loadAllData();
            render();
            showToast('درخواست تعمیر حذف شد.', 'success');
          }
        );
      }

      if (action === 'export-csv') return await handleExportCsv();
      if (action === 'export-backup') return await handleExportBackup();
      if (action === 'import-backup') return await handleImportBackup();
    } catch (err) {
      showToast((err && err.message) ? err.message : 'خطا در انجام عملیات', 'error');
    } finally {
      if (asyncActions[action]) state.isBusy = false;
    }
  }

  function updateUnitsListOnly() {
    var active = getActiveBuilding();
    var container = document.getElementById('unitsList');
    if (!active || !container) return;
    var summary = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    container.innerHTML = buildFilteredUnitsHtml(active, summary);
  }

  function updateExpensesListOnly() {
    var active = getActiveBuilding();
    var container = document.getElementById('expensesList');
    if (!active || !container) return;
    container.innerHTML = buildFilteredExpensesHtml(active);
  }

  function updatePaymentDebtHint(unitId) {
    var active = getActiveBuilding();
    var amtInput = document.getElementById('fPAmount');
    var hintEl = document.getElementById('pDebtHint');
    if (!active || !amtInput) return;
    var sum = D.computeBuildingSummary(active.id, state.units, state.chargeItems, state.payments, state.expenses);
    var row = sum.perUnit.find(function (r) { return r.unit.id === unitId; });
    var isEditing = Boolean(state.modal && state.modal.id);
    if (!isEditing) {
      amtInput.value = (row && row.debt > 0) ? String(row.debt) : '';
    }
    if (hintEl) {
      if (!isEditing && row && row.debt > 0) {
        hintEl.classList.remove('hidden');
        hintEl.innerHTML =
          '<span>بدهی فعلی این واحد: ' + esc(J.formatMoney(row.debt, active.currency || 'تومان')) + '</span>' +
          '<button type="button" class="btn btn-sm btn-soft" data-action="fill-full-debt" data-debt="' + row.debt + '">تسویه کامل</button>';
      } else {
        hintEl.classList.add('hidden');
        hintEl.innerHTML = '';
      }
    }
  }

  function bindGlobalEvents() {
    document.addEventListener('click', function (ev) {
      var navBtn = ev.target.closest('.nav-btn');
      if (navBtn) {
        state.tab = navBtn.getAttribute('data-nav') || 'dashboard';
        render();
        try { window.scrollTo(0, 0); } catch (_) {}
        return;
      }
      var actionEl = ev.target.closest('[data-action]');
      if (actionEl) {
        handleAction(actionEl.getAttribute('data-action'), actionEl);
        return;
      }
      if (ev.target && ev.target.id === 'lightboxRoot') {
        closeLightbox();
      } else if (ev.target && ev.target.id === 'modalRoot') {
        closeModal();
      }
    });

    document.addEventListener('input', function (ev) {
      if (!ev.target) return;
      if (ev.target.id === 'unitSearchInput') {
        state.unitSearch = ev.target.value;
        updateUnitsListOnly();
      } else if (ev.target.id === 'expenseSearchInput') {
        state.expenseSearch = ev.target.value;
        updateExpensesListOnly();
      } else if (ev.target.classList && ev.target.classList.contains('fChargeCustom')) {
        updateCustomChargeTotal();
      }
    });

    document.addEventListener('change', async function (ev) {
      if (!ev.target) return;
      if (ev.target.id === 'buildingSelect') {
        await saveSelectedBuilding(ev.target.value);
        render();
      } else if (ev.target.id === 'unitSortSelect') {
        state.unitSort = ev.target.value || 'number';
        updateUnitsListOnly();
      } else if (ev.target.id === 'fCMode') {
        var isCustom = ev.target.value === 'custom';
        var totalWrap = document.getElementById('fCTotalWrap');
        var customWrap = document.getElementById('fCCustomWrap');
        if (totalWrap) totalWrap.classList.toggle('hidden', isCustom);
        if (customWrap) customWrap.classList.toggle('hidden', !isCustom);
      } else if (ev.target.id === 'fPUnit') {
        updatePaymentDebtHint(ev.target.value);
      }
    });

    document.addEventListener('keydown', function (ev) {
      if (ev.key === 'Escape') {
        if (state.lightboxOpen) closeLightbox();
        else if (state.modalView || state.modal) closeModal();
      } else if ((ev.key === 'Enter' || ev.key === ' ') && ev.target && ev.target.getAttribute && ev.target.getAttribute('role') === 'button') {
        var act = ev.target.getAttribute('data-action');
        if (act) {
          ev.preventDefault();
          handleAction(act, ev.target);
        }
      }
    });
  }

  async function bootstrap() {
    bindGlobalEvents();
    try {
      if (!window.PeykPlugin) {
        throw new Error('API امن افزونه‌های پیک در دسترس نیست.');
      }
      var env = await window.PeykPlugin.getEnvironment();
      if (env && env.isDarkTheme) {
        document.body.classList.add('theme-dark');
      }
      await loadAllData();
      render();
    } catch (err) {
      var root = document.getElementById('appRoot');
      root.innerHTML =
        '<div class="card"><div class="empty-state">' +
        '<div class="empty-title">خطا در راه‌اندازی افزونه</div>' +
        '<div class="muted">' + esc(err && err.message ? err.message : 'خطای نامشخص') + '</div>' +
        '</div></div>';
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', bootstrap);
  } else {
    bootstrap();
  }
})();
