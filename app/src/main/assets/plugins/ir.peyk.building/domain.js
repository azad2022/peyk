/* Pure integer financial & domain logic for Peyk Building Manager.
 * ZERO floating-point money math: all amounts are safe integers (Toman by default).
 * Shared cleanly between the WebView app and Node.js unit verification.
 */
(function (root) {
  'use strict';

  var EXPENSE_CATEGORIES = [
    { id: 'repairs', label: 'تعمیرات' },
    { id: 'cleaning', label: 'نظافت' },
    { id: 'security', label: 'نگهبانی' },
    { id: 'water', label: 'آب' },
    { id: 'electricity', label: 'برق' },
    { id: 'other', label: 'سایر' }
  ];

  var MAINTENANCE_STATUSES = [
    { id: 'registered', label: 'ثبت‌شده' },
    { id: 'in_progress', label: 'در حال رسیدگی' },
    { id: 'done', label: 'انجام‌شده' }
  ];

  var OCCUPANCY_STATUSES = [
    { id: 'owner', label: 'مالک ساکن' },
    { id: 'tenant', label: 'مستأجر' },
    { id: 'vacant', label: 'خالی' }
  ];

  function assertSafeInt(n, label) {
    if (typeof n !== 'number' || !Number.isSafeInteger(n)) {
      throw new Error((label || 'مبلغ') + ' باید عدد صحیح معتبر باشد.');
    }
    return n;
  }

  function categoryLabel(id) {
    for (var i = 0; i < EXPENSE_CATEGORIES.length; i++) {
      if (EXPENSE_CATEGORIES[i].id === id) return EXPENSE_CATEGORIES[i].label;
    }
    return 'سایر';
  }

  function maintenanceStatusLabel(id) {
    for (var i = 0; i < MAINTENANCE_STATUSES.length; i++) {
      if (MAINTENANCE_STATUSES[i].id === id) return MAINTENANCE_STATUSES[i].label;
    }
    return 'ثبت‌شده';
  }

  function occupancyLabel(id) {
    for (var i = 0; i < OCCUPANCY_STATUSES.length; i++) {
      if (OCCUPANCY_STATUSES[i].id === id) return OCCUPANCY_STATUSES[i].label;
    }
    return 'نامشخص';
  }

  /**
   * Computes exact integer charge allocations per unit.
   * For equal and area-based splits, integer division remainder is distributed
   * deterministically (+1 Toman to the first `remainder` units) so sum === totalAmount.
   */
  function calculateChargeAllocations(units, splitMode, totalAmount, customMap) {
    if (!Array.isArray(units) || units.length === 0) {
      throw new Error('هیچ واحدی برای محاسبه شارژ وجود ندارد.');
    }
    var allocations = [];
    var i;

    if (splitMode === 'equal') {
      assertSafeInt(totalAmount, 'مبلغ کل شارژ');
      if (totalAmount <= 0) throw new Error('مبلغ کل شارژ باید بزرگ‌تر از صفر باشد.');
      var base = Math.floor(totalAmount / units.length);
      var rem = totalAmount - (base * units.length);
      for (i = 0; i < units.length; i++) {
        allocations.push({
          unitId: units[i].id,
          amount: base + (i < rem ? 1 : 0)
        });
      }
      return { totalAmount: totalAmount, allocations: allocations };
    }

    if (splitMode === 'area') {
      assertSafeInt(totalAmount, 'مبلغ کل شارژ');
      if (totalAmount <= 0) throw new Error('مبلغ کل شارژ باید بزرگ‌تر از صفر باشد.');
      var totalArea = 0;
      for (i = 0; i < units.length; i++) {
        var area = Math.trunc(Number(units[i].area) || 0);
        if (area <= 0) {
          throw new Error('متراژ همه واحدها برای تقسیم بر اساس متراژ باید مثبت باشد.');
        }
        totalArea += area;
      }
      var distributed = 0;
      var remainders = [];
      var useBig = (typeof BigInt === 'function');
      for (i = 0; i < units.length; i++) {
        var unitArea = Math.trunc(Number(units[i].area));
        var share, modRem;
        if (useBig) {
          var bNum = BigInt(totalAmount) * BigInt(unitArea);
          var bDen = BigInt(totalArea);
          share = Number(bNum / bDen);
          modRem = Number(bNum % bDen);
        } else {
          var num = totalAmount * unitArea;
          share = Math.floor(num / totalArea);
          modRem = num - share * totalArea;
        }
        distributed += share;
        allocations.push({ unitId: units[i].id, amount: share });
        remainders.push({ idx: i, rem: modRem });
      }
      var leftover = totalAmount - distributed;
      remainders.sort(function (a, b) {
        if (b.rem !== a.rem) return b.rem - a.rem;
        return a.idx - b.idx;
      });
      for (i = 0; i < leftover; i++) {
        allocations[remainders[i].idx].amount += 1;
      }
      return { totalAmount: totalAmount, allocations: allocations };
    }

    if (splitMode === 'custom') {
      var sumCustom = 0;
      for (i = 0; i < units.length; i++) {
        var uid = units[i].id;
        var customAmt = customMap && Object.prototype.hasOwnProperty.call(customMap, uid)
          ? customMap[uid]
          : 0;
        assertSafeInt(customAmt, 'مبلغ سفارشی واحد ' + units[i].number);
        if (customAmt < 0) throw new Error('مبلغ سفارشی نمی‌تواند منفی باشد.');
        sumCustom += customAmt;
        allocations.push({ unitId: uid, amount: customAmt });
      }
      if (sumCustom <= 0) throw new Error('جمع مبلغ شارژ سفارشی باید بزرگ‌تر از صفر باشد.');
      return { totalAmount: sumCustom, allocations: allocations };
    }

    throw new Error('روش تقسیم شارژ نامعتبر است.');
  }

  /**
   * Computes exact financial ledger for a single building using pure integer sums.
   */
  function computeBuildingSummary(buildingId, units, chargeItems, payments, expenses) {
    var bUnits = units.filter(function (u) { return u.buildingId === buildingId; });
    var bCharges = chargeItems.filter(function (c) { return c.buildingId === buildingId; });
    var bPayments = payments.filter(function (p) { return p.buildingId === buildingId; });
    var bExpenses = expenses.filter(function (e) { return e.buildingId === buildingId; });

    var unitCharged = Object.create(null);
    var unitPaid = Object.create(null);
    var i;

    for (i = 0; i < bUnits.length; i++) {
      unitCharged[bUnits[i].id] = 0;
      unitPaid[bUnits[i].id] = 0;
    }

    var totalCharged = 0;
    for (i = 0; i < bCharges.length; i++) {
      var cAmt = Math.trunc(Number(bCharges[i].amount) || 0);
      totalCharged += cAmt;
      var cu = bCharges[i].unitId;
      unitCharged[cu] = (unitCharged[cu] || 0) + cAmt;
    }

    var totalCollected = 0;
    for (i = 0; i < bPayments.length; i++) {
      var pAmt = Math.trunc(Number(bPayments[i].amount) || 0);
      totalCollected += pAmt;
      var pu = bPayments[i].unitId;
      unitPaid[pu] = (unitPaid[pu] || 0) + pAmt;
    }

    var totalExpenses = 0;
    for (i = 0; i < bExpenses.length; i++) {
      totalExpenses += Math.trunc(Number(bExpenses[i].amount) || 0);
    }

    var totalDebt = 0;
    var totalCredit = 0;
    var perUnit = [];
    for (i = 0; i < bUnits.length; i++) {
      var u = bUnits[i];
      var charged = unitCharged[u.id] || 0;
      var paid = unitPaid[u.id] || 0;
      var balance = charged - paid; // > 0 means owes debt; < 0 means overpaid/credit
      if (balance > 0) totalDebt += balance;
      if (balance < 0) totalCredit += Math.abs(balance);
      perUnit.push({
        unit: u,
        charged: charged,
        paid: paid,
        debt: balance > 0 ? balance : 0,
        credit: balance < 0 ? Math.abs(balance) : 0,
        isSettled: balance <= 0
      });
    }

    var cashBalance = totalCollected - totalExpenses;
    var settledCount = perUnit.filter(function (row) { return row.isSettled; }).length;
    var debtorCount = perUnit.length - settledCount;
    var collectionRate = 0;
    if (totalCharged > 0) {
      if (typeof BigInt === 'function') {
        collectionRate = Number((BigInt(totalCollected) * BigInt(100)) / BigInt(totalCharged));
      } else {
        collectionRate = Math.floor((totalCollected * 100) / totalCharged);
      }
      if (collectionRate < 0) collectionRate = 0;
      if (collectionRate > 100) collectionRate = 100;
    }

    perUnit.sort(function (a, b) {
      return naturalCompareUnitNumber(a.unit.number, b.unit.number);
    });

    return {
      unitCount: bUnits.length,
      settledCount: settledCount,
      debtorCount: debtorCount,
      totalCharged: totalCharged,
      totalCollected: totalCollected,
      totalExpenses: totalExpenses,
      totalDebt: totalDebt,
      totalCredit: totalCredit,
      cashBalance: cashBalance,
      collectionRate: collectionRate,
      expenseCount: bExpenses.length,
      paymentCount: bPayments.length,
      perUnit: perUnit
    };
  }

  function normalizeDigitsAscii(str) {
    return String(str === null || str === undefined ? '' : str)
      .replace(/[۰-۹]/g, function (d) { return String(d.charCodeAt(0) - 1776); })
      .replace(/[٠-٩]/g, function (d) { return String(d.charCodeAt(0) - 1632); });
  }

  function naturalCompareUnitNumber(a, b) {
    var sa = normalizeDigitsAscii(a).trim();
    var sb = normalizeDigitsAscii(b).trim();
    var re = /(\d+|\D+)/g;
    var pa = sa.match(re) || [sa];
    var pb = sb.match(re) || [sb];
    var len = Math.max(pa.length, pb.length);
    for (var i = 0; i < len; i++) {
      if (i >= pa.length) return -1;
      if (i >= pb.length) return 1;
      var ta = pa[i];
      var tb = pb[i];
      var na = /^\d+$/.test(ta);
      var nb = /^\d+$/.test(tb);
      if (na && nb) {
        var diff = Number(ta) - Number(tb);
        if (diff !== 0) return diff;
      } else {
        var cmp = ta.localeCompare(tb, 'fa');
        if (cmp !== 0) return cmp;
      }
    }
    return 0;
  }

  /**
   * Computes exact integer totals and percentage share per expense category.
   */
  function computeExpenseCategoryBreakdown(buildingId, expenses) {
    var totals = Object.create(null);
    var counts = Object.create(null);
    var grandTotal = 0;
    var i;
    for (i = 0; i < expenses.length; i++) {
      var e = expenses[i];
      if (e.buildingId !== buildingId) continue;
      var cat = e.category || 'other';
      var amt = Math.trunc(Number(e.amount) || 0);
      totals[cat] = (totals[cat] || 0) + amt;
      counts[cat] = (counts[cat] || 0) + 1;
      grandTotal += amt;
    }
    var rows = [];
    var keys = Object.keys(totals);
    for (i = 0; i < keys.length; i++) {
      var k = keys[i];
      var val = totals[k];
      var pct = 0;
      if (grandTotal > 0) {
        if (typeof BigInt === 'function') {
          pct = Number((BigInt(val) * BigInt(100)) / BigInt(grandTotal));
        } else {
          pct = Math.floor((val * 100) / grandTotal);
        }
      }
      rows.push({
        category: k,
        label: categoryLabel(k),
        total: val,
        count: counts[k],
        percent: pct
      });
    }
    rows.sort(function (a, b) {
      if (b.total !== a.total) return b.total - a.total;
      return a.label.localeCompare(b.label, 'fa');
    });
    return { grandTotal: grandTotal, rows: rows };
  }

  function buildUnitDebtNoticeText(building, row, formatMoneyFn, toPersianDigitsFn) {
    var cur = (building && building.currency) || 'تومان';
    var u = row.unit;
    var lines = [];
    lines.push('اعلان وضعیت شارژ — ' + (building ? building.name : 'ساختمان'));
    lines.push('واحد: ' + toPersianDigitsFn(u.number) + (u.residentName ? (' (' + u.residentName + ')') : (u.ownerName ? (' (' + u.ownerName + ')') : '')));
    lines.push('کل شارژ منظور‌شده: ' + formatMoneyFn(row.charged, cur));
    lines.push('مجموع پرداختی: ' + formatMoneyFn(row.paid, cur));
    if (row.debt > 0) {
      lines.push('بدهی باقی‌مانده: ' + formatMoneyFn(row.debt, cur));
      lines.push('لطفاً نسبت به تسویه شارژ اقدام فرمایید. با سپاس.');
    } else if (row.credit > 0) {
      lines.push('وضعیت: تسویه (بستانکار ' + formatMoneyFn(row.credit, cur) + ')');
    } else {
      lines.push('وضعیت: تسویه کامل — سپاس از خوش‌حسابی شما.');
    }
    if (building && building.managerName) {
      lines.push('مدیریت ساختمان: ' + building.managerName);
    }
    return lines.join('\n');
  }

  function buildAllDebtorsNoticeText(building, summary, formatMoneyFn, toPersianDigitsFn) {
    var cur = (building && building.currency) || 'تومان';
    var debtors = summary.perUnit.filter(function (r) { return r.debt > 0; });
    var lines = [];
    lines.push('گزارش بدهکاران شارژ — ' + (building ? building.name : 'ساختمان'));
    lines.push('موجودی صندوق: ' + formatMoneyFn(summary.cashBalance, cur));
    lines.push('مجموع بدهی معوق: ' + formatMoneyFn(summary.totalDebt, cur));
    lines.push('────────────────────');
    if (debtors.length === 0) {
      lines.push('تمام واحدها تسویه هستند. با سپاس از همکاری همه ساکنین.');
    } else {
      debtors.forEach(function (r) {
        var namePart = r.unit.residentName || r.unit.ownerName || '';
        lines.push('• واحد ' + toPersianDigitsFn(r.unit.number) + (namePart ? (' (' + namePart + ')') : '') + ': ' + formatMoneyFn(r.debt, cur));
      });
    }
    if (building && building.managerName) {
      lines.push('────────────────────');
      lines.push('مدیریت: ' + building.managerName);
    }
    return lines.join('\n');
  }

  /**
   * Computes monthly income (payments) vs expenses grouped by Jalali YYYY-MM.
   */
  function computeMonthlyReport(buildingId, payments, expenses, isoToJalaliYM) {
    var map = Object.create(null);
    var i, ym;

    for (i = 0; i < payments.length; i++) {
      var p = payments[i];
      if (p.buildingId !== buildingId) continue;
      ym = isoToJalaliYM(p.date) || 'نامشخص';
      if (!map[ym]) map[ym] = { period: ym, income: 0, expense: 0, balance: 0 };
      map[ym].income += Math.trunc(Number(p.amount) || 0);
    }
    for (i = 0; i < expenses.length; i++) {
      var e = expenses[i];
      if (e.buildingId !== buildingId) continue;
      ym = isoToJalaliYM(e.date) || 'نامشخص';
      if (!map[ym]) map[ym] = { period: ym, income: 0, expense: 0, balance: 0 };
      map[ym].expense += Math.trunc(Number(e.amount) || 0);
    }

    var rows = Object.keys(map).sort().reverse().map(function (k) {
      var r = map[k];
      r.balance = r.income - r.expense;
      return r;
    });
    return rows;
  }

  function escapeCsvCell(value) {
    if (typeof value === 'number') {
      return Number.isFinite(value) ? String(value) : '';
    }
    var str = String(value === null || value === undefined ? '' : value);
    // Guard against spreadsheet formula injection on text cells (including leading whitespace)
    if (/^[=+\-@\t\r]|^\s+[=+\-@]/.test(str)) {
      str = "'" + str;
    }
    if (/[",\n\r]/.test(str)) {
      return '"' + str.replace(/"/g, '""') + '"';
    }
    return str;
  }

  function buildFinancialCsv(building, summary, expenses, payments) {
    var lines = [];
    // UTF-8 BOM so Excel opens Persian characters correctly
    lines.push(['گزارش مالی ساختمان', building.name, 'واحد پول', building.currency || 'تومان'].map(escapeCsvCell).join(','));
    lines.push('');
    lines.push(['بخش', 'شناسه/واحد', 'شرح', 'مبلغ شارژ', 'مبلغ پرداخت', 'بدهی باقی‌مانده', 'وضعیت'].map(escapeCsvCell).join(','));
    var i;
    var unitNumberById = Object.create(null);
    for (i = 0; i < summary.perUnit.length; i++) {
      var row = summary.perUnit[i];
      unitNumberById[row.unit.id] = row.unit.number;
      lines.push([
        'واحد',
        row.unit.number,
        row.unit.ownerName || row.unit.residentName || '',
        row.charged,
        row.paid,
        row.debt,
        row.isSettled ? (row.credit > 0 ? ('تسویه (بستانکار ' + row.credit + ')') : 'تسویه') : 'بدهکار'
      ].map(escapeCsvCell).join(','));
    }
    lines.push('');
    lines.push(['هزینه‌ها', 'تاریخ', 'دسته', 'عنوان', 'مبلغ', 'توضیحات'].map(escapeCsvCell).join(','));
    for (i = 0; i < expenses.length; i++) {
      var e = expenses[i];
      if (e.buildingId !== building.id) continue;
      lines.push([
        'هزینه',
        e.date,
        categoryLabel(e.category),
        e.title,
        e.amount,
        e.notes || ''
      ].map(escapeCsvCell).join(','));
    }
    lines.push('');
    lines.push(['پرداخت‌ها', 'تاریخ', 'واحد', 'مبلغ', 'کد پیگیری', 'توضیحات'].map(escapeCsvCell).join(','));
    for (i = 0; i < payments.length; i++) {
      var p = payments[i];
      if (p.buildingId !== building.id) continue;
      lines.push([
        'پرداخت',
        p.date,
        unitNumberById[p.unitId] || p.unitNumber || p.unitId,
        p.amount,
        p.reference || '',
        p.notes || ''
      ].map(escapeCsvCell).join(','));
    }
    lines.push('');
    lines.push(['خلاصه', 'کل شارژ', summary.totalCharged, 'کل دریافتی', summary.totalCollected, 'کل هزینه', summary.totalExpenses, 'مانده صندوق', summary.cashBalance, 'کل بدهی', summary.totalDebt].map(escapeCsvCell).join(','));
    return '\uFEFF' + lines.join('\r\n');
  }

  function sanitizeText(str, maxLen) {
    var s = String(str === null || str === undefined ? '' : str).trim();
    if (maxLen && s.length > maxLen) s = s.slice(0, maxLen);
    return s;
  }

  function generateId(prefix) {
    var rand = '';
    if (typeof crypto !== 'undefined' && typeof crypto.getRandomValues === 'function') {
      var arr = new Uint32Array(2);
      crypto.getRandomValues(arr);
      rand = arr[0].toString(36) + arr[1].toString(36);
    } else {
      rand = Math.random().toString(36).slice(2, 10);
    }
    return (prefix || 'id') + '_' + Date.now().toString(36) + '_' + rand;
  }

  var api = {
    EXPENSE_CATEGORIES: EXPENSE_CATEGORIES,
    MAINTENANCE_STATUSES: MAINTENANCE_STATUSES,
    OCCUPANCY_STATUSES: OCCUPANCY_STATUSES,
    categoryLabel: categoryLabel,
    maintenanceStatusLabel: maintenanceStatusLabel,
    occupancyLabel: occupancyLabel,
    calculateChargeAllocations: calculateChargeAllocations,
    computeBuildingSummary: computeBuildingSummary,
    computeMonthlyReport: computeMonthlyReport,
    computeExpenseCategoryBreakdown: computeExpenseCategoryBreakdown,
    naturalCompareUnitNumber: naturalCompareUnitNumber,
    buildUnitDebtNoticeText: buildUnitDebtNoticeText,
    buildAllDebtorsNoticeText: buildAllDebtorsNoticeText,
    buildFinancialCsv: buildFinancialCsv,
    sanitizeText: sanitizeText,
    generateId: generateId
  };

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = api;
  } else {
    root.BuildingDomain = api;
  }
})(typeof window !== 'undefined' ? window : this);
