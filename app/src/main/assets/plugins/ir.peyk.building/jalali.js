/* Pure integer Gregorian <-> Jalali (Shamsi) conversion and Persian formatting.
 * Storage always uses standard ISO YYYY-MM-DD strings; UI displays Jalali dates.
 */
(function (root) {
  'use strict';

  var PERSIAN_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];
  var JALALI_MONTHS = [
    '',
    'فروردین', 'اردیبهشت', 'خرداد',
    'تیر', 'مرداد', 'شهریور',
    'مهر', 'آبان', 'آذر',
    'دی', 'بهمن', 'اسفند'
  ];

  function toPersianDigits(input) {
    return String(input === null || input === undefined ? '' : input)
      .replace(/[0-9]/g, function (d) { return PERSIAN_DIGITS[parseInt(d, 10)]; });
  }

  function toEnglishDigits(input) {
    return String(input === null || input === undefined ? '' : input)
      .replace(/[۰-۹]/g, function (d) { return String(d.charCodeAt(0) - 1776); })
      .replace(/[٠-٩]/g, function (d) { return String(d.charCodeAt(0) - 1632); });
  }

  function div(a, b) {
    return Math.trunc(a / b);
  }

  function mod(a, b) {
    return a - Math.trunc(a / b) * b;
  }

  function gregorianToJalali(gy, gm, gd) {
    var g_d_m = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334];
    var gy2 = (gm > 2) ? (gy + 1) : gy;
    var days = 355666 + (365 * gy) + div(gy2 + 3, 4) - div(gy2 + 99, 100) + div(gy2 + 399, 400) + gd + g_d_m[gm - 1];
    var jy = -1595 + (33 * div(days, 12053));
    days = mod(days, 12053);
    jy += 4 * div(days, 1461);
    days = mod(days, 1461);
    if (days > 365) {
      jy += div(days - 1, 365);
      days = mod(days - 1, 365);
    }
    var jm, jd;
    if (days < 186) {
      jm = 1 + div(days, 31);
      jd = 1 + mod(days, 31);
    } else {
      jm = 7 + div(days - 186, 30);
      jd = 1 + mod(days - 186, 30);
    }
    return { jy: jy, jm: jm, jd: jd };
  }

  function jalaliToGregorian(jy, jm, jd) {
    var jy2 = jy + 1595;
    var days = -355668 + (365 * jy2) + (div(jy2, 33) * 8) + div(mod(jy2, 33) + 3, 4) + jd + ((jm < 7) ? (jm - 1) * 31 : ((jm - 7) * 30) + 186);
    var gy = 400 * div(days, 146097);
    days = mod(days, 146097);
    if (days > 36524) {
      gy += 100 * div(--days, 36524);
      days = mod(days, 36524);
      if (days >= 365) days++;
    }
    gy += 4 * div(days, 1461);
    days = mod(days, 1461);
    if (days > 365) {
      gy += div(days - 1, 365);
      days = mod(days - 1, 365);
    }
    var gd = days + 1;
    var sal_a = [0, 31, ((gy % 4 === 0 && gy % 100 !== 0) || (gy % 400 === 0)) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];
    var gm = 0;
    for (gm = 1; gm <= 12 && gd > sal_a[gm]; gm++) {
      gd -= sal_a[gm];
    }
    return { gy: gy, gm: gm, gd: gd };
  }

  function pad2(n) {
    return n < 10 ? ('0' + n) : String(n);
  }

  function todayIso() {
    var d = new Date();
    return d.getFullYear() + '-' + pad2(d.getMonth() + 1) + '-' + pad2(d.getDate());
  }

  function currentJalaliYearMonth() {
    var d = new Date();
    var j = gregorianToJalali(d.getFullYear(), d.getMonth() + 1, d.getDate());
    return j.jy + '-' + pad2(j.jm);
  }

  function parseIsoDate(iso) {
    if (!iso || typeof iso !== 'string') return null;
    var m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso.trim());
    if (!m) return null;
    var gy = parseInt(m[1], 10);
    var gm = parseInt(m[2], 10);
    var gd = parseInt(m[3], 10);
    if (gm < 1 || gm > 12 || gd < 1 || gd > 31) return null;
    var dt = new Date(Date.UTC(gy, gm - 1, gd));
    if (dt.getUTCFullYear() !== gy || dt.getUTCMonth() !== gm - 1 || dt.getUTCDate() !== gd) {
      return null;
    }
    return { gy: gy, gm: gm, gd: gd };
  }

  function isoToJalaliString(iso, withMonthName) {
    var p = parseIsoDate(iso);
    if (!p) return '—';
    var j = gregorianToJalali(p.gy, p.gm, p.gd);
    if (withMonthName) {
      return toPersianDigits(j.jd) + ' ' + JALALI_MONTHS[j.jm] + ' ' + toPersianDigits(j.jy);
    }
    return toPersianDigits(j.jy + '/' + pad2(j.jm) + '/' + pad2(j.jd));
  }

  function isoToJalaliYearMonth(iso) {
    var p = parseIsoDate(iso);
    if (!p) return '';
    var j = gregorianToJalali(p.gy, p.gm, p.gd);
    return j.jy + '-' + pad2(j.jm);
  }

  function jalaliPeriodLabel(ym) {
    if (!ym || typeof ym !== 'string') return '—';
    var m = /^(\d{4})-(\d{2})$/.exec(ym.trim());
    if (!m) return toPersianDigits(ym);
    var jy = parseInt(m[1], 10);
    var jm = parseInt(m[2], 10);
    var name = JALALI_MONTHS[jm] || m[2];
    return name + ' ' + toPersianDigits(jy);
  }

  function parseJalaliInputToIso(raw) {
    var clean = toEnglishDigits(raw || '').trim().replace(/\//g, '-');
    var m = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(clean);
    if (!m) return null;
    var y = parseInt(m[1], 10);
    var mo = parseInt(m[2], 10);
    var d = parseInt(m[3], 10);
    if (mo < 1 || mo > 12 || d < 1 || d > 31) return null;
    if (y >= 1300 && y <= 1500) {
      var g = jalaliToGregorian(y, mo, d);
      var rt = gregorianToJalali(g.gy, g.gm, g.gd);
      if (rt.jy !== y || rt.jm !== mo || rt.jd !== d) return null;
      return g.gy + '-' + pad2(g.gm) + '-' + pad2(g.gd);
    }
    if (y >= 1970 && y <= 2100) {
      var dt = new Date(Date.UTC(y, mo - 1, d));
      if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== mo - 1 || dt.getUTCDate() !== d) return null;
      return y + '-' + pad2(mo) + '-' + pad2(d);
    }
    return null;
  }

  function formatMoney(amountInt, currency) {
    var num = Math.trunc(Number(amountInt) || 0);
    var neg = num < 0;
    var absStr = String(Math.abs(num)).replace(/\B(?=(\d{3})+(?!\d))/g, '٬');
    var out = (neg ? '−' : '') + toPersianDigits(absStr);
    return currency ? (out + ' ' + currency) : out;
  }

  function parseIntegerMoney(raw) {
    var cleaned = toEnglishDigits(raw || '')
      .replace(/[٬,\s_]/g, '')
      .trim();
    if (!cleaned) return null;
    if (!/^\d+$/.test(cleaned)) return null;
    var value = Number(cleaned);
    if (!Number.isSafeInteger(value) || value < 0) return null;
    return value;
  }

  function parsePositiveInt(raw) {
    var cleaned = toEnglishDigits(raw || '').replace(/[٬,\s_]/g, '').trim();
    if (!/^\d+$/.test(cleaned)) return null;
    var v = Number(cleaned);
    if (!Number.isSafeInteger(v) || v <= 0) return null;
    return v;
  }

  function parseSignedInt(raw) {
    var cleaned = toEnglishDigits(raw || '')
      .replace(/[٬,\s_]/g, '')
      .replace(/^−/, '-')
      .trim();
    if (!cleaned || !/^-?\d+$/.test(cleaned)) return null;
    var v = Number(cleaned);
    if (!Number.isSafeInteger(v)) return null;
    return v;
  }

  var api = {
    JALALI_MONTHS: JALALI_MONTHS,
    toPersianDigits: toPersianDigits,
    toEnglishDigits: toEnglishDigits,
    gregorianToJalali: gregorianToJalali,
    jalaliToGregorian: jalaliToGregorian,
    todayIso: todayIso,
    currentJalaliYearMonth: currentJalaliYearMonth,
    isoToJalaliString: isoToJalaliString,
    isoToJalaliYearMonth: isoToJalaliYearMonth,
    jalaliPeriodLabel: jalaliPeriodLabel,
    parseJalaliInputToIso: parseJalaliInputToIso,
    formatMoney: formatMoney,
    parseIntegerMoney: parseIntegerMoney,
    parsePositiveInt: parsePositiveInt,
    parseSignedInt: parseSignedInt
  };

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = api;
  } else {
    root.PeykJalali = api;
  }
})(typeof window !== 'undefined' ? window : this);
