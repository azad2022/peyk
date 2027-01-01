/* PEYK AUTO | خودرویار پیک — Offline Vehicle & Oil-Change Logbook (v1.1.0) */
/* Strictly uses window.PeykPlugin SDK v2 — Zero network, zero localStorage, zero inline handlers */

(function () {
  'use strict';

  const PLUGIN_ID = 'ir.peyk.auto';
  const MAX_PENDING_TASKS = 20;
  const COL = {
    VEHICLES: 'vehicles',
    OIL: 'oil_changes',
    REMINDERS: 'reminders',
    SETTINGS: 'settings'
  };
  const SETTINGS_ID = 'app_prefs';

  const STATUS_META = {
    normal: { label: 'عادی', rank: 1, cls: 'status-normal' },
    soon: { label: 'نزدیک سرویس', rank: 2, cls: 'status-soon' },
    due: { label: 'سررسید سرویس', rank: 3, cls: 'status-due' },
    overdue: { label: 'سرویس عقب‌افتاده', rank: 4, cls: 'status-overdue' },
    none: { label: 'بدون سابقه', rank: 0, cls: 'status-none' },
    no_interval: { label: 'بازه نامشخص', rank: 0, cls: 'status-none' }
  };

  // ==================== STATE ====================
  const state = {
    vehicles: [],
    oilChanges: [],
    reminders: [],
    nativeTasks: [],
    prefs: {
      themePref: 'auto', // 'auto' | 'light' | 'dark'
      selectedVehicleId: '',
      lastBackupAt: null
    },
    hostIsDark: true,
    activeTab: 'dashboard',
    historyFilterVehicleId: 'all',
    historySort: 'date_desc',
    pendingConfirm: null,
    odomTargetVehicleId: '',
    busy: {
      vehicle: false,
      oil: false,
      odom: false,
      backup: false,
      sync: false,
      confirm: false
    },
    toastTimer: null
  };

  // ==================== FORMATTING & VALIDATION HELPERS ====================
  const FA_DIGITS = '۰۱۲۳۴۵۶۷۸۹';
  const AR_DIGITS = '٠١٢٣٤٥٦٧٨٩';

  function toEnDigits(str) {
    if (str == null) return '';
    return String(str)
      .replace(/[۰-۹]/g, function (d) { return String(FA_DIGITS.indexOf(d)); })
      .replace(/[٠-٩]/g, function (d) { return String(AR_DIGITS.indexOf(d)); });
  }

  function toFaDigits(str) {
    if (str == null) return '';
    return String(str).replace(/\d/g, function (d) { return FA_DIGITS[Number(d)]; });
  }

  function formatIntFa(n) {
    const num = Math.trunc(Number(n) || 0);
    const absStr = Math.abs(num).toString().replace(/\B(?=(\d{3})+(?!\d))/g, '٬');
    return (num < 0 ? '−' : '') + toFaDigits(absStr);
  }

  function formatToman(n) {
    return formatIntFa(n) + ' تومان';
  }

  function escHtml(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function genId(prefix) {
    const rand = Math.random().toString(36).slice(2, 8);
    return prefix + '_' + Date.now() + '_' + rand;
  }

  function sanitizeKeyPart(raw) {
    return String(raw || '').replace(/[^a-zA-Z0-9._:-]/g, '_').slice(0, 64);
  }

  function parseCleanInt(raw) {
    const cleaned = toEnDigits(raw).replace(/[,\s٬،_]/g, '').trim();
    if (cleaned === '') return null;
    if (!/^\d+$/.test(cleaned)) return NaN;
    const val = Number(cleaned);
    if (!Number.isSafeInteger(val) || val < 0) return NaN;
    return val;
  }

  function parseOptionalFloat(raw) {
    const cleaned = toEnDigits(raw)
      .replace(/[٬،,]/g, '.')
      .replace(/\s+/g, '')
      .trim();
    if (cleaned === '') return null;
    if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) return NaN;
    const val = Number(cleaned);
    if (!Number.isFinite(val) || val <= 0 || val > 500) return NaN;
    return val;
  }

  function isValidIsoDate(iso) {
    if (typeof iso !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return false;
    const parts = iso.split('-').map(Number);
    const d = new Date(Date.UTC(parts[0], parts[1] - 1, parts[2]));
    return (
      d.getUTCFullYear() === parts[0] &&
      d.getUTCMonth() === parts[1] - 1 &&
      d.getUTCDate() === parts[2]
    );
  }

  function todayIso() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, '0');
    const d = String(now.getDate()).padStart(2, '0');
    return y + '-' + m + '-' + d;
  }

  function isoToUtcMs(iso) {
    const parts = iso.split('-').map(Number);
    return Date.UTC(parts[0], parts[1] - 1, parts[2]);
  }

  function utcMsToIso(ms) {
    const d = new Date(ms);
    const y = d.getUTCFullYear();
    const m = String(d.getUTCMonth() + 1).padStart(2, '0');
    const day = String(d.getUTCDate()).padStart(2, '0');
    return y + '-' + m + '-' + day;
  }

  function addDaysIso(iso, days) {
    return utcMsToIso(isoToUtcMs(iso) + Math.trunc(days) * 86400000);
  }

  function addMonthsIso(iso, months) {
    const parts = iso.split('-').map(Number);
    const targetMonthIndex = parts[1] - 1 + Math.trunc(months);
    const targetYear = parts[0] + Math.floor(targetMonthIndex / 12);
    const normMonth = ((targetMonthIndex % 12) + 12) % 12;
    const lastDay = new Date(Date.UTC(targetYear, normMonth + 1, 0)).getUTCDate();
    const targetDay = Math.min(parts[2], lastDay);
    return utcMsToIso(Date.UTC(targetYear, normMonth, targetDay));
  }

  function diffDaysIso(fromIso, toIso) {
    return Math.round((isoToUtcMs(toIso) - isoToUtcMs(fromIso)) / 86400000);
  }

  function localReminderTimestampMs(iso) {
    const parts = iso.split('-').map(Number);
    return new Date(parts[0], parts[1] - 1, parts[2], 9, 0, 0, 0).getTime();
  }

  let jalaliFormatter = null;
  let jalaliLongFormatter = null;
  try {
    jalaliFormatter = new Intl.DateTimeFormat('fa-IR-u-ca-persian', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit'
    });
    jalaliLongFormatter = new Intl.DateTimeFormat('fa-IR-u-ca-persian', {
      year: 'numeric',
      month: 'long',
      day: 'numeric'
    });
  } catch (_) {
    jalaliFormatter = null;
    jalaliLongFormatter = null;
  }

  function formatJalali(iso, longFormat) {
    if (!isValidIsoDate(iso)) return '—';
    const d = new Date(isoToUtcMs(iso) + 12 * 3600000); // noon UTC avoids TZ edge shift
    try {
      const fmt = longFormat ? jalaliLongFormatter : jalaliFormatter;
      if (fmt) return fmt.format(d);
    } catch (_) {
      // Fallback below
    }
    return toFaDigits(iso);
  }

  function formatTimestampJalali(ms) {
    if (!ms || !Number.isFinite(ms)) return '—';
    const d = new Date(ms);
    try {
      if (jalaliLongFormatter) return jalaliLongFormatter.format(d);
    } catch (_) {
      // Fallback
    }
    return toFaDigits(d.toISOString().slice(0, 10));
  }

  // ==================== SDK BRIDGE WRAPPER ====================
  function sdk() {
    return (typeof window !== 'undefined' && window.PeykPlugin) ? window.PeykPlugin : null;
  }

  function requireSdk() {
    const api = sdk();
    if (!api) {
      throw new Error('پل ارتباطی امن پیک در دسترس نیست.');
    }
    return api;
  }

  async function safeLoadCollection(collectionName) {
    const api = requireSdk();
    const list = await api.storage.list(collectionName);
    if (!Array.isArray(list)) return [];
    return list
      .map(function (rec) {
        if (!rec || !rec.payload || typeof rec.payload !== 'object') return null;
        return Object.assign({}, rec.payload, {
          id: rec.payload.id || rec.recordId,
          _updatedAt: rec.updatedAt || 0
        });
      })
      .filter(Boolean);
  }

  // ==================== SERVICE EVALUATION ENGINE ====================
  function getOilChangesForVehicle(vehicleId) {
    return state.oilChanges
      .filter(function (o) { return o.vehicleId === vehicleId; })
      .sort(function (a, b) {
        if (a.date !== b.date) return a.date < b.date ? 1 : -1;
        if ((a.odometer || 0) !== (b.odometer || 0)) return (b.odometer || 0) - (a.odometer || 0);
        return (b.updatedAt || 0) - (a.updatedAt || 0);
      });
  }

  function getVehicleIntervalInfo(vehicle) {
    const intervalKm = Number(vehicle.serviceIntervalKm) > 0 ? Math.trunc(Number(vehicle.serviceIntervalKm)) : null;
    const intervalDays = Number(vehicle.serviceIntervalDays) > 0 ? Math.trunc(Number(vehicle.serviceIntervalDays)) : null;
    const intervalMonths = !intervalDays && Number(vehicle.serviceIntervalMonths) > 0
      ? Math.trunc(Number(vehicle.serviceIntervalMonths))
      : null;
    return { intervalKm, intervalDays, intervalMonths };
  }

  function evaluateVehicleService(vehicle, referenceIso) {
    const refDate = isValidIsoDate(referenceIso) ? referenceIso : todayIso();
    const history = getOilChangesForVehicle(vehicle.id);
    const totalCost = history.reduce(function (sum, item) {
      return sum + Math.trunc(Number(item.totalCost) || 0);
    }, 0);
    const lastOil = history.length > 0 ? history[0] : null;
    const interval = getVehicleIntervalInfo(vehicle);

    const base = {
      vehicleId: vehicle.id,
      oilCount: history.length,
      totalCost: totalCost,
      lastOil: lastOil,
      intervalKm: interval.intervalKm,
      intervalDays: interval.intervalDays,
      intervalMonths: interval.intervalMonths,
      nextKm: null,
      remainingKm: null,
      nextDateIso: null,
      remainingDays: null,
      kmStatus: null,
      dateStatus: null,
      kmMessage: '',
      dateMessage: '',
      driver: null, // 'km' | 'date' | null
      status: 'none',
      progressPct: null
    };

    if (!lastOil) {
      base.status = 'none';
      base.kmMessage = 'هنوز تعویض روغنی برای این خودرو ثبت نشده است.';
      return base;
    }

    const hasAnyInterval = !!(interval.intervalKm || interval.intervalDays || interval.intervalMonths);
    if (!hasAnyInterval) {
      base.status = 'no_interval';
      base.kmMessage = 'بازه تعویض روغن پیشنهادی این خودرو هنوز تنظیم نشده است.';
      return base;
    }

    let kmProgress = null;
    let dateProgress = null;

    if (interval.intervalKm) {
      base.nextKm = Math.trunc(lastOil.odometer) + interval.intervalKm;
      base.remainingKm = base.nextKm - Math.trunc(Number(vehicle.currentKm) || 0);
      const soonKm = Math.min(750, Math.max(300, Math.round(interval.intervalKm * 0.15)));
      if (base.remainingKm < 0) {
        base.kmStatus = 'overdue';
        base.kmMessage = 'تعویض روغن ' + formatIntFa(Math.abs(base.remainingKm)) + ' کیلومتر عقب افتاده است.';
      } else if (base.remainingKm === 0) {
        base.kmStatus = 'due';
        base.kmMessage = 'سررسید تعویض روغن بر اساس کیلومتر رسیده است.';
      } else if (base.remainingKm <= soonKm) {
        base.kmStatus = 'soon';
        base.kmMessage = 'تا تعویض روغن بعدی ' + formatIntFa(base.remainingKm) + ' کیلومتر باقی مانده است.';
      } else {
        base.kmStatus = 'normal';
        base.kmMessage = 'تا تعویض روغن بعدی ' + formatIntFa(base.remainingKm) + ' کیلومتر باقی مانده است.';
      }
      const driven = Math.trunc(Number(vehicle.currentKm) || 0) - Math.trunc(lastOil.odometer);
      kmProgress = Math.max(0, Math.min(100, Math.round((driven / interval.intervalKm) * 100)));
    }

    if (interval.intervalDays || interval.intervalMonths) {
      base.nextDateIso = interval.intervalDays
        ? addDaysIso(lastOil.date, interval.intervalDays)
        : addMonthsIso(lastOil.date, interval.intervalMonths);
      base.remainingDays = diffDaysIso(refDate, base.nextDateIso);
      const totalSpanDays = Math.max(1, diffDaysIso(lastOil.date, base.nextDateIso));
      const soonDays = Math.min(14, Math.max(3, Math.round(totalSpanDays * 0.15)));
      if (base.remainingDays < 0) {
        base.dateStatus = 'overdue';
        base.dateMessage = 'سررسید زمانی ' + formatIntFa(Math.abs(base.remainingDays)) + ' روز گذشته است (' + formatJalali(base.nextDateIso) + ').';
      } else if (base.remainingDays === 0) {
        base.dateStatus = 'due';
        base.dateMessage = 'امروز (' + formatJalali(base.nextDateIso) + ') سررسید زمانی تعویض روغن است.';
      } else if (base.remainingDays <= soonDays) {
        base.dateStatus = 'soon';
        base.dateMessage = formatIntFa(base.remainingDays) + ' روز تا سررسید زمانی (' + formatJalali(base.nextDateIso) + ') باقی مانده است.';
      } else {
        base.dateStatus = 'normal';
        base.dateMessage = formatIntFa(base.remainingDays) + ' روز تا سررسید زمانی (' + formatJalali(base.nextDateIso) + ') باقی مانده است.';
      }
      const elapsed = diffDaysIso(lastOil.date, refDate);
      dateProgress = Math.max(0, Math.min(100, Math.round((elapsed / totalSpanDays) * 100)));
    }

    // Choose the criterion that arrives first (worst severity wins; tie prefers km if closer to 100%)
    const kmRank = base.kmStatus ? STATUS_META[base.kmStatus].rank : -1;
    const dateRank = base.dateStatus ? STATUS_META[base.dateStatus].rank : -1;
    if (kmRank > dateRank) {
      base.status = base.kmStatus;
      base.driver = 'km';
    } else if (dateRank > kmRank) {
      base.status = base.dateStatus;
      base.driver = 'date';
    } else if (kmRank >= 0) {
      base.status = base.kmStatus;
      base.driver = (dateProgress !== null && (kmProgress === null || dateProgress > kmProgress)) ? 'date' : 'km';
    }

    if (kmProgress !== null && dateProgress !== null) {
      base.progressPct = Math.max(kmProgress, dateProgress);
    } else {
      base.progressPct = kmProgress !== null ? kmProgress : dateProgress;
    }

    return base;
  }

  function formatIntervalTimeLabel(info) {
    if (info.intervalDays) return 'هر ' + formatIntFa(info.intervalDays) + ' روز';
    if (info.intervalMonths) return 'هر ' + formatIntFa(info.intervalMonths) + ' ماه';
    return 'بازه زمانی ثبت نشده';
  }

  // ==================== NATIVE TASK REMINDERS ====================
  function dedupKeyForVehicle(vehicleId) {
    return 'peyk_auto_oil_' + sanitizeKeyPart(vehicleId);
  }

  function reminderRecordId(vehicleId) {
    return 'rem_' + sanitizeKeyPart(vehicleId);
  }

  function getActiveNativeTasks() {
    return state.nativeTasks.filter(function (t) {
      const st = String(t.status || '').toUpperCase();
      return st === 'PENDING' || st === 'SCHEDULED' || st === '';
    });
  }

  async function refreshNativeTasks() {
    const api = sdk();
    if (!api || !api.tasks) return;
    try {
      const tasks = await api.tasks.list();
      state.nativeTasks = Array.isArray(tasks) ? tasks : [];
    } catch (_) {
      state.nativeTasks = [];
    }
  }

  async function cancelTasksForVehicle(vehicleId) {
    const api = sdk();
    if (!api || !api.tasks) return;
    const dedup = dedupKeyForVehicle(vehicleId);
    const localRem = state.reminders.find(function (r) { return r.vehicleId === vehicleId; });
    const idsToCancel = new Set();
    if (localRem && localRem.taskId) idsToCancel.add(localRem.taskId);
    state.nativeTasks.forEach(function (t) {
      if (t && t.taskId && t.dedupKey === dedup) {
        idsToCancel.add(t.taskId);
      }
    });
    for (const tid of idsToCancel) {
      try {
        await api.tasks.cancel(tid);
      } catch (_) {
        // Ignore already-cancelled or missing task
      }
    }
  }

  async function syncReminderForVehicle(vehicle, options) {
    const opts = options || {};
    const api = requireSdk();
    if (!opts.skipListRefresh) {
      await refreshNativeTasks();
    }
    const evalInfo = evaluateVehicleService(vehicle);
    const remId = reminderRecordId(vehicle.id);
    const dedup = dedupKeyForVehicle(vehicle.id);

    // Always cancel prior task before rescheduling because host dedupKey returns existing task without updating scheduledAt
    await cancelTasksForVehicle(vehicle.id);
    await refreshNativeTasks();

    const shouldSchedule =
      vehicle.reminderEnabled !== false &&
      evalInfo.nextDateIso !== null;

    if (!shouldSchedule) {
      state.reminders = state.reminders.filter(function (r) { return r.vehicleId !== vehicle.id; });
      try { await api.storage.delete(COL.REMINDERS, remId); } catch (_) {}
      return { scheduled: false, reason: 'disabled_or_no_date' };
    }

    const scheduledAt = localReminderTimestampMs(evalInfo.nextDateIso);
    if (scheduledAt <= Date.now() + 60000) {
      const dueRecord = {
        id: remId,
        vehicleId: vehicle.id,
        dedupKey: dedup,
        taskId: null,
        scheduledAt: scheduledAt,
        nextDateIso: evalInfo.nextDateIso,
        nextKm: evalInfo.nextKm,
        status: 'past_due_local',
        updatedAt: Date.now()
      };
      await api.storage.set(COL.REMINDERS, remId, dueRecord);
      upsertLocalReminder(dueRecord);
      return { scheduled: false, reason: 'past_due' };
    }

    const activeTasks = getActiveNativeTasks();
    if (activeTasks.length >= MAX_PENDING_TASKS) {
      return { scheduled: false, reason: 'quota_full' };
    }

    const payload = {
      type: 'oil_change_reminder',
      vehicleId: vehicle.id,
      vehicleName: vehicle.name,
      nextDateIso: evalInfo.nextDateIso,
      nextKm: evalInfo.nextKm,
      title: 'یادآور تعویض روغن: ' + vehicle.name,
      body: 'سررسید زمانی تعویض روغن خودروی ' + vehicle.name + ' در تاریخ ' + formatJalali(evalInfo.nextDateIso) + ' است.'
    };

    try {
      const task = await api.tasks.schedule({
        kind: 'reminder',
        dedupKey: dedup,
        scheduledAt: scheduledAt,
        payload: payload
      });
      const rec = {
        id: remId,
        vehicleId: vehicle.id,
        dedupKey: dedup,
        taskId: task && task.taskId ? task.taskId : null,
        scheduledAt: scheduledAt,
        nextDateIso: evalInfo.nextDateIso,
        nextKm: evalInfo.nextKm,
        status: 'scheduled',
        updatedAt: Date.now()
      };
      await api.storage.set(COL.REMINDERS, remId, rec);
      upsertLocalReminder(rec);
      await refreshNativeTasks();
      return { scheduled: true, task: task };
    } catch (err) {
      const failRec = {
        id: remId,
        vehicleId: vehicle.id,
        dedupKey: dedup,
        taskId: null,
        scheduledAt: scheduledAt,
        nextDateIso: evalInfo.nextDateIso,
        nextKm: evalInfo.nextKm,
        status: 'local_only',
        error: err && err.message ? err.message : 'خطا در زمان‌بندی',
        updatedAt: Date.now()
      };
      await api.storage.set(COL.REMINDERS, remId, failRec);
      upsertLocalReminder(failRec);
      return { scheduled: false, reason: 'error', error: err };
    }
  }

  function upsertLocalReminder(rec) {
    const idx = state.reminders.findIndex(function (r) { return r.vehicleId === rec.vehicleId; });
    if (idx >= 0) state.reminders[idx] = rec;
    else state.reminders.push(rec);
  }

  async function syncAllReminders() {
    if (state.busy.sync) return;
    state.busy.sync = true;
    try {
      await refreshNativeTasks();
      // Remove orphan native tasks for deleted vehicles
      const vehIds = new Set(state.vehicles.map(function (v) { return dedupKeyForVehicle(v.id); }));
      for (const task of state.nativeTasks) {
        if (task && task.taskId && task.dedupKey && task.dedupKey.indexOf('peyk_auto_oil_') === 0 && !vehIds.has(task.dedupKey)) {
          try { await requireSdk().tasks.cancel(task.taskId); } catch (_) {}
        }
      }
      let scheduledCount = 0;
      let quotaHit = false;
      for (const v of state.vehicles) {
        const res = await syncReminderForVehicle(v, { skipListRefresh: true });
        if (res.scheduled) scheduledCount += 1;
        if (res.reason === 'quota_full') quotaHit = true;
      }
      await refreshNativeTasks();
      renderAll();
      if (quotaHit) {
        showToast('سقف ۲۰ یادآور فعال پیک پر شده است.', 'error');
      } else {
        showToast('یادآورها بررسی شد (' + toFaDigits(scheduledCount) + ' یادآور زمان‌بندی‌شده).', 'success');
      }
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در همگام‌سازی یادآورها.', 'error');
    } finally {
      state.busy.sync = false;
    }
  }

  // ==================== PERSISTENCE ====================
  async function loadAllData() {
    const results = await Promise.all([
      safeLoadCollection(COL.VEHICLES),
      safeLoadCollection(COL.OIL),
      safeLoadCollection(COL.REMINDERS),
      requireSdk().storage.get(COL.SETTINGS, SETTINGS_ID)
    ]);

    state.vehicles = results[0].sort(function (a, b) {
      return (a.createdAt || 0) - (b.createdAt || 0);
    });
    state.oilChanges = results[1];
    state.reminders = results[2];

    const prefRec = results[3];
    if (prefRec && prefRec.payload && typeof prefRec.payload === 'object') {
      state.prefs = Object.assign({
        themePref: 'auto',
        selectedVehicleId: '',
        lastBackupAt: null
      }, prefRec.payload);
    }

    ensureSelectedVehicle();
    await refreshNativeTasks();
  }

  async function savePrefs() {
    await requireSdk().storage.set(COL.SETTINGS, SETTINGS_ID, state.prefs);
  }

  function ensureSelectedVehicle() {
    if (state.vehicles.length === 0) {
      state.prefs.selectedVehicleId = '';
      if (state.historyFilterVehicleId !== 'all') {
        state.historyFilterVehicleId = 'all';
      }
      return;
    }
    const exists = state.vehicles.some(function (v) { return v.id === state.prefs.selectedVehicleId; });
    if (!exists) {
      state.prefs.selectedVehicleId = state.vehicles[0].id;
    }
    if (
      state.historyFilterVehicleId !== 'all' &&
      !state.vehicles.some(function (v) { return v.id === state.historyFilterVehicleId; })
    ) {
      state.historyFilterVehicleId = 'all';
    }
  }

  function getSelectedVehicle() {
    return state.vehicles.find(function (v) { return v.id === state.prefs.selectedVehicleId; }) || state.vehicles[0] || null;
  }

  // ==================== THEME ====================
  function applyTheme() {
    let mode = state.prefs.themePref;
    if (mode !== 'light' && mode !== 'dark') {
      mode = state.hostIsDark ? 'dark' : 'light';
    }
    document.documentElement.setAttribute('data-theme', mode);
    const sun = byId('icon-theme-sun');
    const moon = byId('icon-theme-moon');
    if (sun && moon) {
      sun.classList.toggle('hidden', mode === 'light');
      moon.classList.toggle('hidden', mode === 'dark');
    }
    document.querySelectorAll('#theme-segmented .seg-btn').forEach(function (btn) {
      const isActive = btn.getAttribute('data-theme-pref') === state.prefs.themePref;
      btn.classList.toggle('active', isActive);
      btn.setAttribute('aria-checked', isActive ? 'true' : 'false');
    });
  }

  async function setThemePref(pref) {
    state.prefs.themePref = pref;
    applyTheme();
    try { await savePrefs(); } catch (_) {}
  }

  // ==================== DOM HELPERS ====================
  function byId(id) {
    return document.getElementById(id);
  }

  function showToast(message, kind) {
    const el = byId('toast');
    if (!el) return;
    el.textContent = message;
    el.className = 'toast';
    if (kind === 'error') el.classList.add('toast-error');
    else if (kind === 'success') el.classList.add('toast-success');
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(function () {
      el.classList.add('hidden');
    }, 3200);
  }

  function openConfirm(opts) {
    state.pendingConfirm = opts.onConfirm;
    byId('confirm-title').textContent = opts.title || 'تأیید عملیات';
    byId('confirm-message').textContent = opts.message || '';
    const detailEl = byId('confirm-detail');
    if (opts.detail) {
      detailEl.textContent = opts.detail;
      detailEl.classList.remove('hidden');
    } else {
      detailEl.textContent = '';
      detailEl.classList.add('hidden');
    }
    const okBtn = byId('btn-confirm-ok');
    okBtn.textContent = opts.confirmText || 'تأیید';
    okBtn.className = opts.danger === false ? 'btn btn-primary' : 'btn btn-danger';
    byId('modal-confirm').classList.remove('hidden');
  }

  function closeConfirm() {
    state.pendingConfirm = null;
    byId('modal-confirm').classList.add('hidden');
  }

  function switchTab(tabName) {
    state.activeTab = tabName;
    document.querySelectorAll('.view').forEach(function (sec) {
      sec.classList.toggle('active', sec.id === 'view-' + tabName);
    });
    document.querySelectorAll('.nav-item').forEach(function (btn) {
      const isActive = btn.getAttribute('data-tab') === tabName;
      btn.classList.toggle('active', isActive);
      btn.setAttribute('aria-current', isActive ? 'page' : 'false');
    });
    const main = byId('main-content');
    if (main) main.scrollTop = 0;
    if (tabName === 'oil') {
      syncOilFormAvailability();
      updateOilCostPreview();
      updateDateJalaliPreview('oil-date', 'oil-date-jalali');
    }
    if (tabName === 'settings') {
      refreshNativeTasks().then(renderSettings);
    }
  }

  // ==================== RENDERING ====================
  function renderAll() {
    ensureSelectedVehicle();
    applyTheme();
    renderDashboard();
    renderVehicles();
    syncOilFormAvailability();
    renderHistory();
    renderSettings();
  }

  function renderDashboard() {
    const emptyEl = byId('dashboard-empty');
    const bodyEl = byId('dashboard-body');

    if (state.vehicles.length === 0) {
      emptyEl.classList.remove('hidden');
      bodyEl.classList.add('hidden');
      return;
    }

    emptyEl.classList.add('hidden');
    bodyEl.classList.remove('hidden');

    const evals = state.vehicles.map(function (v) { return { vehicle: v, info: evaluateVehicleService(v) }; });
    const attentionCount = evals.filter(function (e) {
      return e.info.status === 'soon' || e.info.status === 'due' || e.info.status === 'overdue';
    }).length;
    const activeReminderCount = getActiveNativeTasks().length;

    byId('stat-vehicle-count').textContent = toFaDigits(state.vehicles.length);
    byId('stat-attention-count').textContent = toFaDigits(attentionCount);
    byId('stat-reminder-count').textContent = toFaDigits(activeReminderCount);

    // Populate active vehicle selector
    const sel = byId('dashboard-vehicle-select');
    sel.innerHTML = state.vehicles.map(function (v) {
      const label = v.name + (v.model ? ' — ' + v.model : '');
      return '<option value="' + escHtml(v.id) + '">' + escHtml(label) + '</option>';
    }).join('');
    sel.value = state.prefs.selectedVehicleId;

    const vehicle = getSelectedVehicle();
    if (!vehicle) return;
    const info = evaluateVehicleService(vehicle);
    const meta = STATUS_META[info.status] || STATUS_META.none;

    byId('hero-vehicle-name').textContent = vehicle.name;
    const subParts = [];
    if (vehicle.model) subParts.push(vehicle.model);
    if (vehicle.year) subParts.push('مدل ' + toFaDigits(vehicle.year));
    if (vehicle.engine) subParts.push(vehicle.engine);
    byId('hero-vehicle-sub').textContent = subParts.join(' • ') || '—';

    const statusPill = byId('hero-status-pill');
    statusPill.textContent = meta.label;
    statusPill.className = 'status-pill ' + meta.cls;

    const plateChip = byId('hero-plate-chip');
    if (vehicle.plate) {
      plateChip.textContent = vehicle.plate;
      plateChip.classList.remove('hidden');
    } else {
      plateChip.classList.add('hidden');
    }

    byId('hero-current-km').textContent = formatIntFa(vehicle.currentKm);
    byId('hero-km-updated').textContent = vehicle.odometerUpdatedAt
      ? 'آخرین ثبت کیلومتر: ' + formatJalali(vehicle.odometerUpdatedAt, true)
      : 'تاریخ ثبت کیلومتر مشخص نیست';

    const msgBox = byId('hero-status-message-box');
    msgBox.className = 'status-message-box ' + (meta.cls !== 'status-none' ? meta.cls : '');
    const mainMsgEl = byId('hero-status-message');
    const subMsgEl = byId('hero-date-message');

    if (info.status === 'none' || info.status === 'no_interval') {
      mainMsgEl.textContent = info.kmMessage;
      subMsgEl.textContent = '';
    } else if (info.driver === 'date' && info.dateMessage) {
      mainMsgEl.textContent = info.dateMessage;
      subMsgEl.textContent = info.kmMessage || '';
    } else {
      mainMsgEl.textContent = info.kmMessage || info.dateMessage;
      subMsgEl.textContent = (info.kmMessage && info.dateMessage) ? info.dateMessage : '';
    }

    const gaugeWrap = byId('hero-gauge-wrap');
    if (info.progressPct !== null) {
      gaugeWrap.classList.remove('hidden');
      const fill = byId('hero-gauge-fill');
      fill.style.width = info.progressPct + '%';
      fill.className = 'gauge-fill ' + (meta.cls !== 'status-none' ? meta.cls : '');
      byId('hero-gauge-percent').textContent = toFaDigits(info.progressPct) + '٪';
      byId('hero-gauge-label').textContent = info.driver === 'date'
        ? 'پیشرفت بر اساس زمان'
        : 'پیشرفت بر اساس کیلومتر';
    } else {
      gaugeWrap.classList.add('hidden');
    }

    // Metrics
    if (info.lastOil) {
      byId('hero-last-oil-date').textContent = formatJalali(info.lastOil.date);
      byId('hero-last-oil-km').textContent = formatIntFa(info.lastOil.odometer) + ' کم • \u2066' + info.lastOil.viscosity + '\u2069';
    } else {
      byId('hero-last-oil-date').textContent = 'ثبت نشده';
      byId('hero-last-oil-km').textContent = '—';
    }

    byId('hero-next-km').textContent = info.nextKm !== null ? formatIntFa(info.nextKm) + ' کم' : '—';
    byId('hero-interval-km-hint').textContent = info.intervalKm
      ? 'هر ' + formatIntFa(info.intervalKm) + ' کیلومتر'
      : 'بازه کیلومتری ثبت نشده';

    byId('hero-next-date').textContent = info.nextDateIso ? formatJalali(info.nextDateIso) : '—';
    byId('hero-interval-time-hint').textContent = formatIntervalTimeLabel(info);

    byId('hero-total-cost').textContent = formatToman(info.totalCost);
    byId('hero-oil-count').textContent = formatIntFa(info.oilCount) + ' سرویس ثبت‌شده';

    byId('btn-hero-set-interval').classList.toggle('hidden', info.status !== 'no_interval');

    // Fleet quick overview when multiple vehicles exist
    const fleetWrap = byId('dashboard-fleet-overview');
    const fleetList = byId('dashboard-fleet-list');
    if (state.vehicles.length > 1) {
      fleetWrap.classList.remove('hidden');
      fleetList.innerHTML = evals.map(function (entry) {
        const v = entry.vehicle;
        const inf = entry.info;
        const m = STATUS_META[inf.status] || STATUS_META.none;
        const selectedCls = v.id === vehicle.id ? ' selected' : '';
        let hint = formatIntFa(v.currentKm) + ' کیلومتر';
        if (inf.remainingKm !== null) {
          hint += inf.remainingKm >= 0
            ? ' • ' + formatIntFa(inf.remainingKm) + ' کم مانده'
            : ' • ' + formatIntFa(Math.abs(inf.remainingKm)) + ' کم عقب‌افتاده';
        }
        return (
          '<button type="button" class="fleet-mini-item' + selectedCls + '" data-action="select-vehicle" data-id="' + escHtml(v.id) + '">' +
            '<div>' +
              '<div class="fleet-mini-title">' + escHtml(v.name) + (v.model ? ' ' + escHtml(v.model) : '') + '</div>' +
              '<div class="fleet-mini-sub">' + escHtml(hint) + '</div>' +
            '</div>' +
            '<span class="status-pill ' + m.cls + '">' + escHtml(m.label) + '</span>' +
          '</button>'
        );
      }).join('');
    } else {
      fleetWrap.classList.add('hidden');
    }
  }

  function renderVehicles() {
    const emptyEl = byId('vehicles-empty');
    const listEl = byId('vehicles-list');

    if (state.vehicles.length === 0) {
      emptyEl.classList.remove('hidden');
      listEl.innerHTML = '';
      return;
    }

    emptyEl.classList.add('hidden');
    listEl.innerHTML = state.vehicles.map(function (v) {
      const info = evaluateVehicleService(v);
      const m = STATUS_META[info.status] || STATUS_META.none;
      const isSelected = v.id === state.prefs.selectedVehicleId;
      const subParts = [];
      if (v.model) subParts.push(v.model);
      if (v.year) subParts.push('مدل ' + toFaDigits(v.year));
      if (v.engine) subParts.push(v.engine);

      const metaPills = [
        '<span class="meta-pill">کیلومتر: <strong>' + formatIntFa(v.currentKm) + '</strong></span>'
      ];
      if (v.plate) {
        metaPills.push('<span class="meta-pill">پلاک: ' + escHtml(v.plate) + '</span>');
      }
      if (info.intervalKm) {
        metaPills.push('<span class="meta-pill">بازه: ' + formatIntFa(info.intervalKm) + ' کم</span>');
      }
      if (info.intervalDays || info.intervalMonths) {
        metaPills.push('<span class="meta-pill">' + escHtml(formatIntervalTimeLabel(info)) + '</span>');
      }
      metaPills.push('<span class="meta-pill">هزینه کل: ' + formatToman(info.totalCost) + '</span>');

      const statusText = info.driver === 'date' ? info.dateMessage : info.kmMessage;

      return (
        '<article class="vehicle-card' + (isSelected ? ' active-vehicle' : '') + '">' +
          '<div class="vehicle-card-top">' +
            '<div>' +
              '<h3 class="vehicle-card-name">' + escHtml(v.name) + '</h3>' +
              '<div class="vehicle-card-sub">' + escHtml(subParts.join(' • ') || '—') + '</div>' +
            '</div>' +
            '<span class="status-pill ' + m.cls + '">' + escHtml(m.label) + '</span>' +
          '</div>' +
          '<div class="vehicle-meta-row">' + metaPills.join('') + '</div>' +
          '<div class="vehicle-status-line">' + escHtml(statusText || '') + '</div>' +
          '<div class="card-actions-row">' +
            '<button type="button" class="btn btn-primary btn-sm" data-action="veh-oil" data-id="' + escHtml(v.id) + '">ثبت روغن</button>' +
            '<button type="button" class="btn btn-secondary btn-sm" data-action="veh-odom" data-id="' + escHtml(v.id) + '">کیلومتر</button>' +
            '<button type="button" class="btn btn-secondary btn-sm" data-action="veh-edit" data-id="' + escHtml(v.id) + '">ویرایش</button>' +
            '<button type="button" class="btn btn-danger-outline btn-sm" data-action="veh-delete" data-id="' + escHtml(v.id) + '">حذف</button>' +
          '</div>' +
        '</article>'
      );
    }).join('');
  }

  function syncOilFormAvailability() {
    const noVeh = byId('oil-no-vehicle');
    const form = byId('oil-form');
    const sel = byId('oil-vehicle');

    if (state.vehicles.length === 0) {
      noVeh.classList.remove('hidden');
      form.classList.add('hidden');
      return;
    }
    noVeh.classList.add('hidden');
    form.classList.remove('hidden');

    const prevVal = sel.value;
    sel.innerHTML = state.vehicles.map(function (v) {
      return '<option value="' + escHtml(v.id) + '">' + escHtml(v.name + (v.model ? ' — ' + v.model : '')) + '</option>';
    }).join('');

    const editId = byId('oil-edit-id').value;
    if (!editId) {
      if (state.vehicles.some(function (v) { return v.id === prevVal; })) {
        sel.value = prevVal;
      } else if (state.prefs.selectedVehicleId) {
        sel.value = state.prefs.selectedVehicleId;
      }
      if (!byId('oil-date').value) {
        byId('oil-date').value = todayIso();
      }
    } else if (state.vehicles.some(function (v) { return v.id === prevVal; })) {
      sel.value = prevVal;
    }
  }

  function updateOilCostPreview() {
    const c1 = parseCleanInt(byId('oil-cost').value) || 0;
    const c2 = parseCleanInt(byId('oil-filter-cost').value) || 0;
    const c3 = parseCleanInt(byId('oil-labor-cost').value) || 0;
    const safeSum = (Number.isNaN(c1) ? 0 : c1) + (Number.isNaN(c2) ? 0 : c2) + (Number.isNaN(c3) ? 0 : c3);
    byId('oil-total-preview').textContent = formatToman(safeSum);
  }

  function updateDateJalaliPreview(inputId, hintId) {
    const val = byId(inputId).value;
    const hint = byId(hintId);
    if (!hint) return;
    hint.textContent = isValidIsoDate(val) ? 'معادل شمسی: ' + formatJalali(val, true) : '—';
  }

  function renderHistory() {
    const filterSel = byId('history-vehicle-filter');
    filterSel.innerHTML =
      '<option value="all">همه خودروها</option>' +
      state.vehicles.map(function (v) {
        return '<option value="' + escHtml(v.id) + '">' + escHtml(v.name + (v.model ? ' — ' + v.model : '')) + '</option>';
      }).join('');
    filterSel.value = state.historyFilterVehicleId;
    byId('history-sort').value = state.historySort;

    let items = state.oilChanges.slice();
    if (state.historyFilterVehicleId !== 'all') {
      items = items.filter(function (o) { return o.vehicleId === state.historyFilterVehicleId; });
    }

    items.sort(function (a, b) {
      if (state.historySort === 'date_asc') {
        return a.date < b.date ? -1 : a.date > b.date ? 1 : (a.odometer || 0) - (b.odometer || 0);
      }
      if (state.historySort === 'km_desc') {
        return (b.odometer || 0) - (a.odometer || 0);
      }
      if (state.historySort === 'cost_desc') {
        return (b.totalCost || 0) - (a.totalCost || 0);
      }
      // default date_desc
      if (a.date !== b.date) return a.date < b.date ? 1 : -1;
      return (b.odometer || 0) - (a.odometer || 0);
    });

    const totalCost = items.reduce(function (s, x) { return s + Math.trunc(Number(x.totalCost) || 0); }, 0);
    byId('history-count').textContent = formatIntFa(items.length) + ' مورد';
    byId('history-total-cost').textContent = formatToman(totalCost);

    const emptyEl = byId('history-empty');
    const listEl = byId('history-list');

    if (items.length === 0) {
      emptyEl.classList.remove('hidden');
      listEl.innerHTML = '';
      return;
    }

    emptyEl.classList.add('hidden');
    const vehMap = {};
    state.vehicles.forEach(function (v) { vehMap[v.id] = v; });

    listEl.innerHTML = items.map(function (o) {
      const v = vehMap[o.vehicleId];
      const vehName = v ? v.name : 'خودروی حذف‌شده';
      const detailPills = [
        '<span class="meta-pill">' + formatIntFa(o.odometer) + ' کیلومتر</span>',
        '<span class="meta-pill">' + escHtml(o.oilType || 'نامشخص') + '</span>',
        '<span class="meta-pill" dir="ltr">' + escHtml(o.viscosity || '—') + '</span>'
      ];
      if (o.liters) {
        detailPills.push('<span class="meta-pill">' + toFaDigits(o.liters) + ' لیتر</span>');
      }
      detailPills.push(
        '<span class="meta-pill">فیلتر: ' + (o.filterChanged ? ('تعویض شد' + (o.filterBrand ? ' (' + escHtml(o.filterBrand) + ')' : '')) : 'خیر') + '</span>'
      );

      const costParts = [];
      if (o.oilCost) costParts.push('روغن: ' + formatToman(o.oilCost));
      if (o.filterCost) costParts.push('فیلتر: ' + formatToman(o.filterCost));
      if (o.laborCost) costParts.push('اجرت: ' + formatToman(o.laborCost));

      return (
        '<article class="history-card">' +
          '<div class="history-card-top">' +
            '<div>' +
              '<h3 class="history-title">' + escHtml(vehName) + ' — ' + escHtml(o.oilBrand || 'روغن موتور') + '</h3>' +
              '<div class="history-date">' + escHtml(formatJalali(o.date, true)) + '</div>' +
            '</div>' +
            '<span class="history-cost-badge">' + formatToman(o.totalCost || 0) + '</span>' +
          '</div>' +
          '<div class="history-details-grid">' + detailPills.join('') + '</div>' +
          (costParts.length > 0 ? '<div class="history-cost-breakdown">' + escHtml(costParts.join(' • ')) + '</div>' : '') +
          (o.notes ? '<div class="history-notes">' + escHtml(o.notes) + '</div>' : '') +
          '<div class="card-actions-row">' +
            '<button type="button" class="btn btn-secondary btn-sm" data-action="oil-edit" data-id="' + escHtml(o.id) + '">ویرایش</button>' +
            '<button type="button" class="btn btn-danger-outline btn-sm" data-action="oil-delete" data-id="' + escHtml(o.id) + '">حذف</button>' +
          '</div>' +
        '</article>'
      );
    }).join('');
  }

  function renderSettings() {
    applyTheme();
    const activeTasks = getActiveNativeTasks();
    byId('tasks-quota-badge').textContent = toFaDigits(activeTasks.length) + ' / ' + toFaDigits(MAX_PENDING_TASKS);

    const remListEl = byId('reminders-list');
    if (state.vehicles.length === 0) {
      remListEl.innerHTML = '<div class="muted-text">هنوز خودرویی برای زمان‌بندی یادآور ثبت نشده است.</div>';
    } else {
      remListEl.innerHTML = state.vehicles.map(function (v) {
        const evalInfo = evaluateVehicleService(v);
        const localRem = state.reminders.find(function (r) { return r.vehicleId === v.id; });
        const hasPendingTask = localRem && localRem.taskId && activeTasks.some(function (t) { return t.taskId === localRem.taskId; });
        let statusLbl = 'غیرفعال';
        let statusCls = 'status-none';
        let subText = 'یادآور زمانی خاموش است.';
        if (v.reminderEnabled !== false) {
          if (!evalInfo.nextDateIso) {
            statusLbl = 'نیاز به بازه/سابقه';
            subText = 'برای زمان‌بندی یادآور، یک تعویض روغن و بازه زمانی ثبت کنید.';
          } else if (hasPendingTask) {
            statusLbl = 'زمان‌بندی‌شده';
            statusCls = 'status-normal';
            subText = 'سررسید بعدی: ' + formatJalali(evalInfo.nextDateIso, true);
          } else if (localRem && localRem.status === 'past_due_local') {
            statusLbl = 'سررسید گذشته';
            statusCls = 'status-overdue';
            subText = 'سررسید: ' + formatJalali(evalInfo.nextDateIso, true) + ' — سرویس جدید ثبت کنید.';
          } else if (localRem && localRem.status === 'local_only') {
            statusLbl = 'فقط داخل افزونه';
            statusCls = 'status-soon';
            subText = 'سررسید: ' + formatJalali(evalInfo.nextDateIso, true) + (localRem.error ? (' — ' + localRem.error) : '');
          } else {
            statusLbl = 'در انتظار همگام‌سازی';
            statusCls = 'status-soon';
            subText = 'سررسید بعدی: ' + formatJalali(evalInfo.nextDateIso, true);
          }
        }
        return (
          '<div class="reminder-item">' +
            '<div>' +
              '<div class="reminder-item-title">' + escHtml(v.name) + '</div>' +
              '<div class="reminder-item-sub">' + escHtml(subText) + '</div>' +
            '</div>' +
            '<span class="status-pill ' + statusCls + '">' + escHtml(statusLbl) + '</span>' +
          '</div>'
        );
      }).join('');
    }

    const backupMeta = byId('backup-status-meta');
    if (state.prefs.lastBackupAt) {
      backupMeta.textContent = 'آخرین پشتیبان‌گیری: ' + formatTimestampJalali(state.prefs.lastBackupAt);
    } else {
      backupMeta.textContent = 'هنوز فایل پشتیبانی تهیه نشده است.';
    }

    const totalAllCost = state.oilChanges.reduce(function (s, o) { return s + Math.trunc(Number(o.totalCost) || 0); }, 0);
    byId('storage-stats-footer').textContent =
      toFaDigits(state.vehicles.length) + ' خودرو • ' +
      toFaDigits(state.oilChanges.length) + ' سابقه تعویض روغن • مجموع هزینه‌ها: ' +
      formatToman(totalAllCost);
  }

  // ==================== VEHICLE MODAL & CRUD ====================
  function openVehicleModal(vehicleId) {
    const errEl = byId('veh-form-error');
    errEl.classList.add('hidden');
    errEl.textContent = '';

    const veh = vehicleId ? state.vehicles.find(function (v) { return v.id === vehicleId; }) : null;
    if (veh) {
      byId('modal-vehicle-title').textContent = 'ویرایش خودرو';
      byId('veh-edit-id').value = veh.id;
      byId('veh-name').value = veh.name || '';
      byId('veh-model').value = veh.model || '';
      byId('veh-year').value = veh.year ? String(veh.year) : '';
      byId('veh-plate').value = veh.plate || '';
      byId('veh-engine').value = veh.engine || '';
      byId('veh-km').value = String(veh.currentKm || 0);
      byId('veh-km-date').value = veh.odometerUpdatedAt || todayIso();
      byId('veh-interval-km').value = veh.serviceIntervalKm ? String(veh.serviceIntervalKm) : '';
      byId('veh-interval-months').value = veh.serviceIntervalMonths ? String(veh.serviceIntervalMonths) : '';
      byId('veh-interval-days').value = veh.serviceIntervalDays ? String(veh.serviceIntervalDays) : '';
      byId('veh-reminder-enabled').checked = veh.reminderEnabled !== false;
      byId('veh-notes').value = veh.notes || '';
    } else {
      byId('modal-vehicle-title').textContent = 'افزودن خودروی جدید';
      byId('veh-edit-id').value = '';
      byId('veh-name').value = '';
      byId('veh-model').value = '';
      byId('veh-year').value = '';
      byId('veh-plate').value = '';
      byId('veh-engine').value = '';
      byId('veh-km').value = '';
      byId('veh-km-date').value = todayIso();
      byId('veh-interval-km').value = '';
      byId('veh-interval-months').value = '';
      byId('veh-interval-days').value = '';
      byId('veh-reminder-enabled').checked = true;
      byId('veh-notes').value = '';
    }
    byId('modal-vehicle').classList.remove('hidden');
  }

  function closeVehicleModal() {
    byId('modal-vehicle').classList.add('hidden');
  }

  function showFormError(elId, msg) {
    const el = byId(elId);
    el.textContent = msg;
    el.classList.remove('hidden');
  }

  async function handleSaveVehicle(e) {
    e.preventDefault();
    if (state.busy.vehicle) return;

    const editId = byId('veh-edit-id').value.trim();
    const name = byId('veh-name').value.trim();
    const model = byId('veh-model').value.trim();
    const yearRaw = byId('veh-year').value.trim();
    const plate = byId('veh-plate').value.trim();
    const engine = byId('veh-engine').value.trim();
    const kmRaw = byId('veh-km').value.trim();
    const kmDateRaw = byId('veh-km-date').value.trim() || todayIso();
    const intKmRaw = byId('veh-interval-km').value.trim();
    const intMonthsRaw = byId('veh-interval-months').value.trim();
    const intDaysRaw = byId('veh-interval-days').value.trim();
    const reminderEnabled = byId('veh-reminder-enabled').checked;
    const notes = byId('veh-notes').value.trim();

    if (!name) return showFormError('veh-form-error', 'لطفاً نام خودرو را وارد کنید.');
    const year = parseCleanInt(yearRaw);
    if (year === null || Number.isNaN(year) || year < 1300 || year > 2100) {
      return showFormError('veh-form-error', 'سال ساخت باید عدد معتبری باشد (مثلاً ۱۴۰۲ یا 2023).');
    }
    const km = parseCleanInt(kmRaw);
    if (km === null || Number.isNaN(km) || km > 5000000) {
      return showFormError('veh-form-error', 'کیلومتر فعلی خودرو معتبر نیست.');
    }
    if (!isValidIsoDate(kmDateRaw)) {
      return showFormError('veh-form-error', 'تاریخ ثبت کیلومتر معتبر نیست.');
    }

    const intKm = intKmRaw ? parseCleanInt(intKmRaw) : null;
    if (intKm !== null && (Number.isNaN(intKm) || intKm < 500 || intKm > 100000)) {
      return showFormError('veh-form-error', 'بازه کیلومتری باید بین ۵۰۰ تا ۱۰۰٬۰۰۰ کیلومتر باشد.');
    }
    const intMonths = intMonthsRaw ? parseCleanInt(intMonthsRaw) : null;
    if (intMonths !== null && (Number.isNaN(intMonths) || intMonths < 1 || intMonths > 60)) {
      return showFormError('veh-form-error', 'بازه زمانی بر حسب ماه باید بین ۱ تا ۶۰ باشد.');
    }
    const intDays = intDaysRaw ? parseCleanInt(intDaysRaw) : null;
    if (intDays !== null && (Number.isNaN(intDays) || intDays < 7 || intDays > 1825)) {
      return showFormError('veh-form-error', 'بازه زمانی بر حسب روز باید بین ۷ تا ۱۸۲۵ باشد.');
    }

    state.busy.vehicle = true;
    const saveBtn = byId('btn-save-vehicle');
    saveBtn.disabled = true;
    try {
      const existing = editId ? state.vehicles.find(function (v) { return v.id === editId; }) : null;
      const now = Date.now();
      const record = {
        id: existing ? existing.id : genId('veh'),
        name: name,
        model: model,
        year: year,
        plate: plate,
        engine: engine,
        currentKm: km,
        odometerUpdatedAt: kmDateRaw,
        serviceIntervalKm: intKm,
        serviceIntervalMonths: intDays ? null : intMonths,
        serviceIntervalDays: intDays,
        reminderEnabled: reminderEnabled,
        notes: notes,
        createdAt: existing ? (existing.createdAt || now) : now,
        updatedAt: now
      };

      await requireSdk().storage.set(COL.VEHICLES, record.id, record);
      if (existing) {
        const idx = state.vehicles.findIndex(function (v) { return v.id === record.id; });
        if (idx >= 0) state.vehicles[idx] = record;
      } else {
        state.vehicles.push(record);
        state.prefs.selectedVehicleId = record.id;
        await savePrefs();
      }

      // Reschedule native reminder cleanly if vehicle has history / interval
      if (getOilChangesForVehicle(record.id).length > 0 || !reminderEnabled) {
        await syncReminderForVehicle(record);
      }

      closeVehicleModal();
      renderAll();
      showToast(existing ? 'مشخصات خودرو به‌روزرسانی شد.' : 'خودرو با موفقیت اضافه شد.', 'success');
    } catch (err) {
      showFormError('veh-form-error', err && err.message ? err.message : 'خطا در ذخیره خودرو.');
    } finally {
      state.busy.vehicle = false;
      saveBtn.disabled = false;
    }
  }

  function promptDeleteVehicle(vehicleId) {
    const veh = state.vehicles.find(function (v) { return v.id === vehicleId; });
    if (!veh) return;
    const oilCount = getOilChangesForVehicle(vehicleId).length;
    openConfirm({
      title: 'حذف خودرو',
      message: 'آیا از حذف خودروی «' + veh.name + '» مطمئن هستید؟',
      detail: oilCount > 0
        ? 'توجه: ' + formatIntFa(oilCount) + ' سابقه تعویض روغن و یادآورهای مربوط به این خودرو نیز به صورت کامل حذف می‌شوند.'
        : 'یادآورهای مربوط به این خودرو (در صورت وجود) نیز لغو خواهند شد.',
      confirmText: 'بله، حذف شود',
      danger: true,
      onConfirm: async function () {
        await executeDeleteVehicle(vehicleId);
      }
    });
  }

  async function executeDeleteVehicle(vehicleId) {
    try {
      await cancelTasksForVehicle(vehicleId);
      const relatedOils = state.oilChanges.filter(function (o) { return o.vehicleId === vehicleId; });
      const relatedRems = state.reminders.filter(function (r) { return r.vehicleId === vehicleId; });

      const deletes = [{ collection: COL.VEHICLES, recordId: vehicleId }];
      relatedOils.forEach(function (o) {
        deletes.push({ collection: COL.OIL, recordId: o.id });
      });
      relatedRems.forEach(function (r) {
        deletes.push({ collection: COL.REMINDERS, recordId: r.id });
      });

      const api = requireSdk();
      if (api.storage.batch && deletes.length <= 490) {
        await api.storage.batch({ upserts: [], deletes: deletes, clearCollections: [] });
      } else {
        for (const d of deletes) {
          await api.storage.delete(d.collection, d.recordId);
        }
      }

      state.vehicles = state.vehicles.filter(function (v) { return v.id !== vehicleId; });
      state.oilChanges = state.oilChanges.filter(function (o) { return o.vehicleId !== vehicleId; });
      state.reminders = state.reminders.filter(function (r) { return r.vehicleId !== vehicleId; });
      const editingOilId = byId('oil-edit-id').value;
      if (editingOilId && !state.oilChanges.some(function (o) { return o.id === editingOilId; })) {
        resetOilForm('');
      }
      ensureSelectedVehicle();
      await savePrefs();
      await refreshNativeTasks();
      renderAll();
      showToast('خودرو و تاریخچه مرتبط با آن حذف شد.', 'success');
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در حذف خودرو.', 'error');
    }
  }

  // ==================== ODOMETER QUICK UPDATE ====================
  function openOdometerModal(vehicleId) {
    const veh = state.vehicles.find(function (v) { return v.id === vehicleId; });
    if (!veh) return;
    state.odomTargetVehicleId = veh.id;
    byId('odom-vehicle-label').textContent = veh.name + ' (کیلومتر فعلی: ' + formatIntFa(veh.currentKm) + ')';
    byId('odom-input').value = String(veh.currentKm || 0);
    byId('odom-date').value = todayIso();
    updateDateJalaliPreview('odom-date', 'odom-date-jalali');
    byId('odom-form-error').classList.add('hidden');
    byId('modal-odometer').classList.remove('hidden');
  }

  function closeOdometerModal() {
    byId('modal-odometer').classList.add('hidden');
    state.odomTargetVehicleId = '';
  }

  async function handleSaveOdometer(e) {
    e.preventDefault();
    if (state.busy.odom) return;
    const veh = state.vehicles.find(function (v) { return v.id === state.odomTargetVehicleId; });
    if (!veh) return;

    const km = parseCleanInt(byId('odom-input').value);
    const dateIso = byId('odom-date').value.trim() || todayIso();
    if (km === null || Number.isNaN(km) || km > 5000000) {
      return showFormError('odom-form-error', 'مقدار کیلومتر معتبر نیست.');
    }
    if (!isValidIsoDate(dateIso)) {
      return showFormError('odom-form-error', 'تاریخ معتبر نیست.');
    }

    state.busy.odom = true;
    const btn = byId('btn-save-odom');
    btn.disabled = true;
    try {
      const updated = Object.assign({}, veh, {
        currentKm: km,
        odometerUpdatedAt: dateIso,
        updatedAt: Date.now()
      });
      await requireSdk().storage.set(COL.VEHICLES, updated.id, updated);
      const idx = state.vehicles.findIndex(function (v) { return v.id === updated.id; });
      if (idx >= 0) state.vehicles[idx] = updated;
      closeOdometerModal();
      renderAll();
      showToast('کیلومتر خودرو به‌روزرسانی و وضعیت سرویس بازبینی شد.', 'success');
    } catch (err) {
      showFormError('odom-form-error', err && err.message ? err.message : 'خطا در ذخیره کیلومتر.');
    } finally {
      state.busy.odom = false;
      btn.disabled = false;
    }
  }

  // ==================== OIL CHANGE CRUD ====================
  function resetOilForm(targetVehicleId) {
    byId('oil-edit-id').value = '';
    byId('oil-form-title').textContent = 'ثبت تعویض روغن جدید';
    byId('oil-form-subtitle').textContent = 'اطلاعات سرویس و هزینه‌ها را با دقت ثبت کنید';
    byId('btn-save-oil-text').textContent = 'ذخیره تعویض روغن';
    byId('btn-oil-cancel-edit').classList.add('hidden');
    byId('oil-form-error').classList.add('hidden');

    syncOilFormAvailability();
    const vid = targetVehicleId || state.prefs.selectedVehicleId || (state.vehicles[0] && state.vehicles[0].id) || '';
    if (vid) byId('oil-vehicle').value = vid;
    const veh = state.vehicles.find(function (v) { return v.id === vid; });
    byId('oil-date').value = todayIso();
    byId('oil-odometer').value = veh ? String(veh.currentKm || '') : '';
    byId('oil-brand').value = '';
    byId('oil-type').value = 'تمام سینتتیک';
    byId('oil-viscosity').value = '';
    syncViscosityChips('');
    byId('oil-liters').value = '';
    byId('oil-filter-changed').checked = true;
    byId('oil-filter-label').textContent = 'بله، تعویض شد';
    byId('oil-filter-brand-group').classList.remove('hidden');
    byId('oil-filter-brand').value = '';
    byId('oil-cost').value = '';
    byId('oil-filter-cost').value = '';
    byId('oil-labor-cost').value = '';
    byId('oil-notes').value = '';
    updateDateJalaliPreview('oil-date', 'oil-date-jalali');
    updateOilCostPreview();
  }

  function syncViscosityChips(val) {
    const clean = String(val || '').trim().toUpperCase();
    document.querySelectorAll('#viscosity-chips .chip-btn').forEach(function (c) {
      c.classList.toggle('active', String(c.getAttribute('data-viscosity') || '').toUpperCase() === clean);
    });
  }

  function startEditOil(oilId) {
    const rec = state.oilChanges.find(function (o) { return o.id === oilId; });
    if (!rec) return;
    switchTab('oil');
    byId('oil-edit-id').value = rec.id;
    byId('oil-form-title').textContent = 'ویرایش تعویض روغن';
    byId('oil-form-subtitle').textContent = 'تغییرات را اعمال و ذخیره کنید';
    byId('btn-save-oil-text').textContent = 'ذخیره تغییرات';
    byId('btn-oil-cancel-edit').classList.remove('hidden');
    byId('oil-form-error').classList.add('hidden');

    syncOilFormAvailability();
    byId('oil-vehicle').value = rec.vehicleId;
    byId('oil-date').value = rec.date || todayIso();
    byId('oil-odometer').value = String(rec.odometer || 0);
    byId('oil-brand').value = rec.oilBrand || '';
    byId('oil-type').value = rec.oilType || 'تمام سینتتیک';
    byId('oil-viscosity').value = rec.viscosity || '';
    syncViscosityChips(rec.viscosity || '');
    byId('oil-liters').value = rec.liters ? String(rec.liters) : '';
    const fc = rec.filterChanged !== false;
    byId('oil-filter-changed').checked = fc;
    byId('oil-filter-label').textContent = fc ? 'بله، تعویض شد' : 'خیر';
    byId('oil-filter-brand-group').classList.toggle('hidden', !fc);
    byId('oil-filter-brand').value = rec.filterBrand || '';
    byId('oil-cost').value = rec.oilCost ? String(rec.oilCost) : '';
    byId('oil-filter-cost').value = rec.filterCost ? String(rec.filterCost) : '';
    byId('oil-labor-cost').value = rec.laborCost ? String(rec.laborCost) : '';
    byId('oil-notes').value = rec.notes || '';
    updateDateJalaliPreview('oil-date', 'oil-date-jalali');
    updateOilCostPreview();
  }

  async function handleSaveOil(e) {
    e.preventDefault();
    if (state.busy.oil) return;

    const editId = byId('oil-edit-id').value.trim();
    const vehicleId = byId('oil-vehicle').value;
    const veh = state.vehicles.find(function (v) { return v.id === vehicleId; });
    if (!veh) return showFormError('oil-form-error', 'لطفاً یک خودرو انتخاب کنید.');

    const dateIso = byId('oil-date').value.trim();
    if (!isValidIsoDate(dateIso)) {
      return showFormError('oil-form-error', 'تاریخ تعویض روغن معتبر نیست.');
    }
    const odometer = parseCleanInt(byId('oil-odometer').value);
    if (odometer === null || Number.isNaN(odometer) || odometer > 5000000) {
      return showFormError('oil-form-error', 'کیلومتر هنگام تعویض معتبر نیست.');
    }
    const oilBrand = byId('oil-brand').value.trim();
    if (!oilBrand) return showFormError('oil-form-error', 'لطفاً برند روغن را وارد کنید.');

    const oilType = byId('oil-type').value;
    const viscosity = byId('oil-viscosity').value.trim();
    if (!viscosity) return showFormError('oil-form-error', 'لطفاً گرانروی روغن را وارد کنید (مثلاً 10W-40).');

    const litersRaw = byId('oil-liters').value.trim();
    const liters = parseOptionalFloat(litersRaw);
    if (litersRaw && Number.isNaN(liters)) {
      return showFormError('oil-form-error', 'مقدار لیتر معتبر نیست.');
    }

    const filterChanged = byId('oil-filter-changed').checked;
    const filterBrand = filterChanged ? byId('oil-filter-brand').value.trim() : '';

    const oilCost = parseCleanInt(byId('oil-cost').value);
    const filterCost = parseCleanInt(byId('oil-filter-cost').value);
    const laborCost = parseCleanInt(byId('oil-labor-cost').value);
    if (Number.isNaN(oilCost) || Number.isNaN(filterCost) || Number.isNaN(laborCost)) {
      return showFormError('oil-form-error', 'مبالغ هزینه باید به صورت عدد صحیح تومان وارد شوند.');
    }
    const safeOilCost = oilCost || 0;
    const safeFilterCost = filterCost || 0;
    const safeLaborCost = laborCost || 0;
    const totalCost = safeOilCost + safeFilterCost + safeLaborCost;
    const notes = byId('oil-notes').value.trim();

    state.busy.oil = true;
    const btn = byId('btn-save-oil');
    btn.disabled = true;
    try {
      const existing = editId ? state.oilChanges.find(function (o) { return o.id === editId; }) : null;
      const now = Date.now();
      const record = {
        id: existing ? existing.id : genId('oil'),
        vehicleId: vehicleId,
        date: dateIso,
        odometer: odometer,
        oilBrand: oilBrand,
        oilType: oilType,
        viscosity: viscosity,
        liters: liters,
        filterChanged: filterChanged,
        filterBrand: filterBrand,
        oilCost: safeOilCost,
        filterCost: safeFilterCost,
        laborCost: safeLaborCost,
        totalCost: totalCost,
        notes: notes,
        createdAt: existing ? (existing.createdAt || now) : now,
        updatedAt: now
      };

      await requireSdk().storage.set(COL.OIL, record.id, record);
      if (existing) {
        const idx = state.oilChanges.findIndex(function (o) { return o.id === record.id; });
        if (idx >= 0) state.oilChanges[idx] = record;
      } else {
        state.oilChanges.push(record);
      }

      // Keep vehicle odometer up-to-date if oil change reading is higher without regressing a newer reading date
      let activeVeh = veh;
      if (odometer > (veh.currentKm || 0)) {
        const nextOdomDate = (!veh.odometerUpdatedAt || dateIso >= veh.odometerUpdatedAt)
          ? dateIso
          : veh.odometerUpdatedAt;
        activeVeh = Object.assign({}, veh, {
          currentKm: odometer,
          odometerUpdatedAt: nextOdomDate,
          updatedAt: now
        });
        await requireSdk().storage.set(COL.VEHICLES, activeVeh.id, activeVeh);
        const vIdx = state.vehicles.findIndex(function (v) { return v.id === activeVeh.id; });
        if (vIdx >= 0) state.vehicles[vIdx] = activeVeh;
      }

      state.prefs.selectedVehicleId = activeVeh.id;
      await savePrefs();

      // If oil change moved to another vehicle during edit, re-sync the previous vehicle's reminder too
      if (existing && existing.vehicleId && existing.vehicleId !== activeVeh.id) {
        const prevVeh = state.vehicles.find(function (v) { return v.id === existing.vehicleId; });
        if (prevVeh) {
          await syncReminderForVehicle(prevVeh);
        }
      }

      // Re-evaluate and reschedule native reminder (cancel old first)
      await syncReminderForVehicle(activeVeh);

      resetOilForm(activeVeh.id);
      renderAll();
      switchTab('dashboard');
      showToast(existing ? 'سابقه تعویض روغن ویرایش شد.' : 'تعویض روغن جدید ثبت شد.', 'success');
    } catch (err) {
      showFormError('oil-form-error', err && err.message ? err.message : 'خطا در ثبت تعویض روغن.');
    } finally {
      state.busy.oil = false;
      btn.disabled = false;
    }
  }

  function promptDeleteOil(oilId) {
    const rec = state.oilChanges.find(function (o) { return o.id === oilId; });
    if (!rec) return;
    openConfirm({
      title: 'حذف سابقه تعویض روغن',
      message: 'آیا از حذف سابقه «' + (rec.oilBrand || 'تعویض روغن') + '» در تاریخ ' + formatJalali(rec.date) + ' مطمئن هستید؟',
      detail: 'پس از حذف، وضعیت سرویس بعدی و یادآور این خودرو دوباره محاسبه می‌شود.',
      confirmText: 'بله، حذف شود',
      danger: true,
      onConfirm: async function () {
        await executeDeleteOil(oilId);
      }
    });
  }

  async function executeDeleteOil(oilId) {
    try {
      const rec = state.oilChanges.find(function (o) { return o.id === oilId; });
      if (!rec) return;
      await requireSdk().storage.delete(COL.OIL, oilId);
      state.oilChanges = state.oilChanges.filter(function (o) { return o.id !== oilId; });
      if (byId('oil-edit-id').value === oilId) {
        resetOilForm(rec.vehicleId);
      }
      const veh = state.vehicles.find(function (v) { return v.id === rec.vehicleId; });
      if (veh) {
        await syncReminderForVehicle(veh);
      }
      renderAll();
      showToast('سابقه تعویض روغن حذف شد.', 'success');
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در حذف رکورد.', 'error');
    }
  }

  // ==================== BACKUP & RESTORE ====================
  async function handleExportBackup() {
    if (state.busy.backup) return;
    state.busy.backup = true;
    const btn = byId('btn-export-backup');
    btn.disabled = true;
    try {
      const api = requireSdk();
      const backup = await api.storage.exportBackup();
      const jsonText = backup && typeof backup.json === 'string' ? backup.json : JSON.stringify(backup);
      const exportRes = await api.files.exportText('peyk_auto_backup.json', jsonText, 'application/json');
      if (exportRes && exportRes.saved) {
        state.prefs.lastBackupAt = Date.now();
        await savePrefs();
        renderSettings();
        showToast('فایل پشتیبان با موفقیت خروجی گرفته شد.', 'success');
      } else if (!exportRes || !exportRes.cancelled) {
        showToast('ذخیره فایل پشتیبان انجام نشد.', 'error');
      }
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در تهیه فایل پشتیبان.', 'error');
    } finally {
      state.busy.backup = false;
      btn.disabled = false;
    }
  }

  function validateBackupPayload(rawText) {
    const clean = String(rawText || '').replace(/^\uFEFF/, '').trim();
    if (!clean) throw new Error('فایل انتخاب‌شده خالی است.');
    let parsed;
    try {
      parsed = JSON.parse(clean);
    } catch (_) {
      throw new Error('ساختار فایل پشتیبان JSON معتبر نیست.');
    }
    if (!parsed || parsed.format !== 'peyk-plugin-backup') {
      throw new Error('این فایل یک پشتیبان معتبر پیک نیست.');
    }
    if (parsed.pluginId !== PLUGIN_ID) {
      throw new Error('این فایل پشتیبان متعلق به افزونه دیگری است و با خودرویار پیک مطابقت ندارد.');
    }
    if (!Array.isArray(parsed.records)) {
      throw new Error('فهرست رکوردها در فایل پشتیبان یافت نشد.');
    }
    let vehCount = 0;
    let oilCount = 0;
    parsed.records.forEach(function (r) {
      if (!r || typeof r !== 'object' || typeof r.collection !== 'string' || typeof r.recordId !== 'string') {
        throw new Error('ساختار یکی از رکوردهای فایل پشتیبان نامعتبر است.');
      }
      if (r.collection === COL.VEHICLES) vehCount += 1;
      if (r.collection === COL.OIL) oilCount += 1;
    });
    return { cleanJson: clean, vehCount: vehCount, oilCount: oilCount, recordCount: parsed.records.length };
  }

  async function handleImportBackup() {
    if (state.busy.backup) return;
    state.busy.backup = true;
    const btn = byId('btn-import-backup');
    btn.disabled = true;
    try {
      const api = requireSdk();
      const picked = await api.files.importText(['application/json', 'text/plain']);
      if (!picked || !picked.selected) return;
      const check = validateBackupPayload(picked.content);

      openConfirm({
        title: 'تأیید بازیابی اطلاعات',
        message: 'اطلاعات فعلی افزونه با داده‌های این فایل پشتیبان جایگزین خواهد شد. آیا ادامه می‌دهید؟',
        detail: 'محتوای فایل: ' + formatIntFa(check.vehCount) + ' خودرو و ' + formatIntFa(check.oilCount) + ' سابقه تعویض روغن (' + formatIntFa(check.recordCount) + ' رکورد).',
        confirmText: 'بله، بازیابی شود',
        danger: true,
        onConfirm: async function () {
          try {
            await api.storage.importBackup(check.cleanJson);
            await loadAllData();
            await syncAllReminders();
            renderAll();
            showToast('بازیابی اطلاعات با موفقیت انجام شد.', 'success');
          } catch (err) {
            showToast(err && err.message ? err.message : 'خطا در بازیابی فایل پشتیبان.', 'error');
          }
        }
      });
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در خواندن فایل پشتیبان.', 'error');
    } finally {
      state.busy.backup = false;
      btn.disabled = false;
    }
  }

  // ==================== EVENT BINDING ====================
  function bindEvents() {
    // Bottom nav
    document.querySelectorAll('.nav-item').forEach(function (btn) {
      btn.addEventListener('click', function () {
        const tab = btn.getAttribute('data-tab');
        if (tab === 'oil' && !byId('oil-edit-id').value) {
          resetOilForm(state.prefs.selectedVehicleId);
        }
        switchTab(tab);
      });
    });

    // Header theme toggle
    byId('btn-theme-toggle').addEventListener('click', function () {
      const cur = document.documentElement.getAttribute('data-theme');
      setThemePref(cur === 'dark' ? 'light' : 'dark');
    });

    // Dashboard controls
    byId('btn-empty-add-vehicle').addEventListener('click', function () { openVehicleModal(null); });
    byId('btn-add-vehicle').addEventListener('click', function () { openVehicleModal(null); });
    byId('btn-oil-add-vehicle').addEventListener('click', function () { openVehicleModal(null); });
    byId('btn-go-vehicles').addEventListener('click', function () { switchTab('vehicles'); });

    byId('dashboard-vehicle-select').addEventListener('change', async function (e) {
      state.prefs.selectedVehicleId = e.target.value;
      renderDashboard();
      renderVehicles();
      try { await savePrefs(); } catch (_) {}
    });

    byId('btn-quick-odometer').addEventListener('click', function () {
      const v = getSelectedVehicle();
      if (v) openOdometerModal(v.id);
    });

    byId('btn-hero-new-oil').addEventListener('click', function () {
      const v = getSelectedVehicle();
      resetOilForm(v ? v.id : '');
      switchTab('oil');
    });

    byId('btn-hero-set-interval').addEventListener('click', function () {
      const v = getSelectedVehicle();
      if (v) openVehicleModal(v.id);
    });

    // Delegated fleet mini list clicks
    byId('dashboard-fleet-list').addEventListener('click', async function (e) {
      const target = e.target.closest('[data-action="select-vehicle"]');
      if (!target) return;
      state.prefs.selectedVehicleId = target.getAttribute('data-id');
      renderDashboard();
      renderVehicles();
      try { await savePrefs(); } catch (_) {}
    });

    // Delegated vehicle card actions
    byId('vehicles-list').addEventListener('click', function (e) {
      const btn = e.target.closest('[data-action]');
      if (!btn) return;
      const action = btn.getAttribute('data-action');
      const id = btn.getAttribute('data-id');
      if (action === 'veh-oil') {
        resetOilForm(id);
        switchTab('oil');
      } else if (action === 'veh-odom') {
        openOdometerModal(id);
      } else if (action === 'veh-edit') {
        openVehicleModal(id);
      } else if (action === 'veh-delete') {
        promptDeleteVehicle(id);
      }
    });

    // Vehicle modal
    byId('btn-close-vehicle-modal').addEventListener('click', closeVehicleModal);
    byId('btn-cancel-vehicle-modal').addEventListener('click', closeVehicleModal);
    byId('vehicle-form').addEventListener('submit', handleSaveVehicle);
    byId('modal-vehicle').addEventListener('click', function (e) {
      if (e.target === byId('modal-vehicle')) closeVehicleModal();
    });

    // Preset chips in vehicle modal (explicit optional examples)
    document.querySelectorAll('[data-preset-km]').forEach(function (chip) {
      chip.addEventListener('click', function () {
        byId('veh-interval-km').value = chip.getAttribute('data-preset-km');
        byId('veh-interval-months').value = chip.getAttribute('data-preset-months');
        byId('veh-interval-days').value = '';
      });
    });

    // Odometer modal
    byId('btn-close-odom-modal').addEventListener('click', closeOdometerModal);
    byId('btn-cancel-odom-modal').addEventListener('click', closeOdometerModal);
    byId('odometer-form').addEventListener('submit', handleSaveOdometer);
    byId('odom-date').addEventListener('change', function () {
      updateDateJalaliPreview('odom-date', 'odom-date-jalali');
    });
    byId('odom-date').addEventListener('input', function () {
      updateDateJalaliPreview('odom-date', 'odom-date-jalali');
    });
    byId('modal-odometer').addEventListener('click', function (e) {
      if (e.target === byId('modal-odometer')) closeOdometerModal();
    });

    // Oil change form
    byId('oil-form').addEventListener('submit', handleSaveOil);
    byId('btn-oil-cancel-edit').addEventListener('click', function () {
      resetOilForm(state.prefs.selectedVehicleId);
      switchTab('history');
    });
    byId('oil-date').addEventListener('change', function () {
      updateDateJalaliPreview('oil-date', 'oil-date-jalali');
    });
    byId('oil-date').addEventListener('input', function () {
      updateDateJalaliPreview('oil-date', 'oil-date-jalali');
    });
    byId('oil-vehicle').addEventListener('change', function () {
      if (!byId('oil-edit-id').value) {
        const veh = state.vehicles.find(function (v) { return v.id === byId('oil-vehicle').value; });
        if (veh) byId('oil-odometer').value = String(veh.currentKm || '');
      }
    });
    byId('oil-filter-changed').addEventListener('change', function () {
      const checked = byId('oil-filter-changed').checked;
      byId('oil-filter-label').textContent = checked ? 'بله، تعویض شد' : 'خیر';
      byId('oil-filter-brand-group').classList.toggle('hidden', !checked);
    });
    byId('oil-viscosity').addEventListener('input', function (e) {
      syncViscosityChips(e.target.value);
    });
    document.querySelectorAll('#viscosity-chips .chip-btn').forEach(function (chip) {
      chip.addEventListener('click', function () {
        const v = chip.getAttribute('data-viscosity');
        byId('oil-viscosity').value = v;
        syncViscosityChips(v);
      });
    });
    ['oil-cost', 'oil-filter-cost', 'oil-labor-cost'].forEach(function (id) {
      byId(id).addEventListener('input', updateOilCostPreview);
    });

    // History filters & delegated actions
    byId('history-vehicle-filter').addEventListener('change', function (e) {
      state.historyFilterVehicleId = e.target.value;
      renderHistory();
    });
    byId('history-sort').addEventListener('change', function (e) {
      state.historySort = e.target.value;
      renderHistory();
    });
    byId('history-list').addEventListener('click', function (e) {
      const btn = e.target.closest('[data-action]');
      if (!btn) return;
      const action = btn.getAttribute('data-action');
      const id = btn.getAttribute('data-id');
      if (action === 'oil-edit') startEditOil(id);
      else if (action === 'oil-delete') promptDeleteOil(id);
    });

    // Settings
    document.querySelectorAll('#theme-segmented .seg-btn').forEach(function (btn) {
      btn.addEventListener('click', function () {
        setThemePref(btn.getAttribute('data-theme-pref'));
      });
    });
    byId('btn-sync-reminders').addEventListener('click', syncAllReminders);
    byId('btn-export-backup').addEventListener('click', handleExportBackup);
    byId('btn-import-backup').addEventListener('click', handleImportBackup);

    // Confirm dialog
    byId('btn-confirm-cancel').addEventListener('click', closeConfirm);
    byId('modal-confirm').addEventListener('click', function (e) {
      if (e.target === byId('modal-confirm')) closeConfirm();
    });
    byId('btn-confirm-ok').addEventListener('click', async function () {
      if (state.busy.confirm) return;
      const fn = state.pendingConfirm;
      closeConfirm();
      if (typeof fn === 'function') {
        state.busy.confirm = true;
        try {
          await fn();
        } finally {
          state.busy.confirm = false;
        }
      }
    });

    // Escape closes active modal overlay
    document.addEventListener('keydown', function (e) {
      if (e.key !== 'Escape') return;
      if (!byId('modal-confirm').classList.contains('hidden')) closeConfirm();
      else if (!byId('modal-odometer').classList.contains('hidden')) closeOdometerModal();
      else if (!byId('modal-vehicle').classList.contains('hidden')) closeVehicleModal();
    });
  }

  // ==================== BOOTSTRAP ====================
  async function init() {
    bindEvents();

    // Match system prefers-color-scheme as initial guess before host env arrives
    if (window.matchMedia && window.matchMedia('(prefers-color-scheme: light)').matches) {
      state.hostIsDark = false;
    }
    applyTheme();

    const api = sdk();
    if (!api) {
      renderAll();
      showToast('در حال اجرا خارج از محیط امن پیام‌رسان پیک.', 'error');
      return;
    }

    try {
      const env = await api.getEnvironment();
      if (env && typeof env.isDarkTheme === 'boolean') {
        state.hostIsDark = env.isDarkTheme;
      }
    } catch (_) {
      // Non-fatal
    }

    try {
      await loadAllData();
    } catch (err) {
      showToast(err && err.message ? err.message : 'خطا در بارگذاری اطلاعات افزونه.', 'error');
    }

    renderAll();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
