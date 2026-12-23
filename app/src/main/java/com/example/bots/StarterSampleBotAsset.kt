package com.example.bots

internal const val SAMPLE_GROUP_BOT_MANIFEST_JSON = """{
  "schemaVersion": 1,
  "botId": "$SAMPLE_GROUP_BOT_ID",
  "name": "دستیار هوشمند گروه",
  "description": "ربات نمونه رسمی پیک (نسخه ۲): مدیریت گروه، خوش‌آمدگویی و خداحافظی، یادداشت‌ها، آمار فعال‌ترین اعضا، نظرسنجی چندگزینه‌ای، تاس پیشرفته، قرعه‌کشی، مرتب‌سازی تصادفی و ماشین‌حساب امن",
  "author": "تیم پیک",
  "version": "$SAMPLE_GROUP_BOT_VERSION",
  "category": "utility",
  "entryPoint": "bot.js",
  "permissions": [
    "SEND_MESSAGE",
    "SEND_POLL",
    "READ_MEMBERS",
    "BOT_STORAGE"
  ],
  "commands": [
    { "name": "help", "description": "راهنمای دسته‌بندی‌شده تمام دستورات" },
    { "name": "rules", "description": "نمایش قوانین ثبت‌شده گروه" },
    { "name": "setrules", "description": "تغییر قوانین گروه (فقط ادمین)" },
    { "name": "welcome", "description": "مشاهده یا تنظیم پیام خوش‌آمدگویی (ادمین)" },
    { "name": "goodbye", "description": "فعال یا غیرفعال کردن پیام خداحافظی (ادمین)" },
    { "name": "admins", "description": "نمایش مالک و ادمین‌های گروه" },
    { "name": "tagall", "description": "فراخوانی اعضای گروه همراه پیام (ادمین)" },
    { "name": "stats", "description": "آمار کامل پیام‌ها، اعضا و نظرسنجی‌ها" },
    { "name": "top", "description": "نمایش ۵ عضو فعال‌تر گروه" },
    { "name": "id", "description": "نمایش مشخصات و تعداد پیام‌های شما" },
    { "name": "note", "description": "خواندن، ذخیره یا حذف یادداشت گروهی" },
    { "name": "notes", "description": "فهرست یادداشت‌های ذخیره‌شده گروه" },
    { "name": "dice", "description": "پرتاب تاس: /dice یا /dice 20 یا /dice 3d6" },
    { "name": "coin", "description": "شیر یا خط سریع" },
    { "name": "pick", "description": "انتخاب تصادفی: /pick الف | ب | ج" },
    { "name": "shuffle", "description": "بر زدن تصادفی لیست یا نوبت بازی" },
    { "name": "calc", "description": "ماشین‌حساب امن با پشتیبانی اعداد فارسی" },
    { "name": "poll", "description": "نظرسنجی: /poll سوال | گزینه۱ | گزینه۲" }
  ],
  "triggers": {
    "onMessage": true,
    "onCommand": true,
    "onMemberJoin": true,
    "onMemberLeave": true,
    "onPollVote": true
  }
}"""

internal const val SAMPLE_GROUP_BOT_JS = """
PeykBot.onEvent(function (event, api) {
  var DEFAULT_RULES = "۱. احترام به تمام اعضا\n۲. پرهیز از ارسال هرزنامه\n۳. همکاری و گفتگوی سازنده";
  var DEFAULT_WELCOME = "خوش آمدی {name}! برای دیدن امکانات ربات دستور /help را بفرست.";
  var MAX_TRACKED_USERS = 30;
  var MAX_NOTES = 15;
  var MAX_NOTE_KEY_LEN = 24;
  var MAX_NOTE_VAL_LEN = 300;

  function toEnDigits(str) {
    var out = String(str == null ? "" : str);
    var fa = "۰۱۲۳۴۵۶۷۸۹";
    var ar = "٠١٢٣٤٥٦٧٨٩";
    var res = "";
    for (var i = 0; i < out.length; i++) {
      var ch = out.charAt(i);
      var fi = fa.indexOf(ch);
      if (fi >= 0) {
        res += String(fi);
      } else {
        var ai = ar.indexOf(ch);
        res += ai >= 0 ? String(ai) : ch;
      }
    }
    return res;
  }

  function hasStorage() {
    return api.hasPermission("BOT_STORAGE");
  }

  function readObj(key) {
    var v = api.getStorage(key, null);
    return v && typeof v === "object" && !Array.isArray(v) ? v : {};
  }

  function safeUserKey(raw) {
    var k = String(raw || "").trim();
    if (!k || k === "__proto__" || k === "constructor" || k === "prototype") return "";
    return k.slice(0, 64);
  }

  function isReservedKey(k) {
    return !k || k === "__proto__" || k === "constructor" || k === "prototype";
  }

  function recordUserActivity() {
    if (!hasStorage()) return;
    var count = Number(api.getStorage("msgCount", 0)) || 0;
    api.setStorage("msgCount", count + 1);

    var uid = safeUserKey(event.senderId);
    if (!uid) return;
    var stats = readObj("userStats");
    var existing = stats[uid];
    var displayName = String(event.senderName || "عضو").trim().slice(0, 32) || "عضو";
    if (existing && typeof existing === "object") {
      stats[uid] = { n: displayName, c: (Number(existing.c) || 0) + 1 };
    } else {
      stats[uid] = { n: displayName, c: 1 };
    }

    var keys = Object.keys(stats);
    if (keys.length > MAX_TRACKED_USERS + 5) {
      keys.sort(function (a, b) {
        return (Number(stats[b] && stats[b].c) || 0) - (Number(stats[a] && stats[a].c) || 0);
      });
      var pruned = {};
      for (var i = 0; i < MAX_TRACKED_USERS; i++) {
        pruned[keys[i]] = stats[keys[i]];
      }
      api.setStorage("userStats", pruned);
    } else {
      api.setStorage("userStats", stats);
    }
  }

  function splitItems(raw) {
    var text = String(raw || "").trim();
    if (!text) return [];
    var sep = text.indexOf("|") >= 0 ? "|" : (text.indexOf("،") >= 0 ? "،" : ",");
    return text.split(sep)
      .map(function (p) { return p.trim(); })
      .filter(function (p) { return p.length > 0; });
  }

  function safeCalc(rawExpr) {
    var expr = toEnDigits(rawExpr)
      .replace(/×/g, "*")
      .replace(/÷/g, "/")
      .replace(/−/g, "-")
      .replace(/٫/g, ".")
      .replace(/\s+/g, "");
    if (!expr) return { error: "عبارت ریاضی را وارد کنید. مثال: /calc (۱۲+۸)*۳" };
    if (expr.length > 100) return { error: "طول عبارت ریاضی نباید بیشتر از ۱۰۰ کاراکتر باشد." };
    if (!/^[0-9+\-*/%.()]+$/.test(expr)) {
      return { error: "فقط اعداد و عملگرهای + - * / % و پرانتز مجاز هستند." };
    }

    var pos = 0;
    var depth = 0;
    var steps = 0;

    function parseNumber() {
      var start = pos;
      var dotSeen = false;
      while (pos < expr.length) {
        var c = expr.charAt(pos);
        if (c >= "0" && c <= "9") {
          pos++;
        } else if (c === "." && !dotSeen) {
          dotSeen = true;
          pos++;
        } else {
          break;
        }
      }
      if (pos === start || (pos === start + 1 && dotSeen)) {
        throw new Error("invalid_number");
      }
      return parseFloat(expr.slice(start, pos));
    }

    function parseFactor() {
      steps++;
      if (steps > 120) throw new Error("too_complex");
      depth++;
      if (depth > 20) throw new Error("too_deep");
      var val;
      var c = expr.charAt(pos);
      if (c === "+") {
        pos++;
        val = parseFactor();
      } else if (c === "-") {
        pos++;
        val = -parseFactor();
      } else if (c === "(") {
        pos++;
        val = parseExpr();
        if (expr.charAt(pos) !== ")") throw new Error("missing_paren");
        pos++;
      } else {
        val = parseNumber();
      }
      depth--;
      return val;
    }

    function parseTerm() {
      var val = parseFactor();
      while (pos < expr.length) {
        var op = expr.charAt(pos);
        if (op !== "*" && op !== "/" && op !== "%") break;
        pos++;
        var rhs = parseFactor();
        if (op === "*") {
          val = val * rhs;
        } else if (op === "/") {
          if (rhs === 0) throw new Error("div_zero");
          val = val / rhs;
        } else {
          if (rhs === 0) throw new Error("div_zero");
          val = val % rhs;
        }
      }
      return val;
    }

    function parseExpr() {
      var val = parseTerm();
      while (pos < expr.length) {
        var op = expr.charAt(pos);
        if (op !== "+" && op !== "-") break;
        pos++;
        var rhs = parseTerm();
        val = op === "+" ? (val + rhs) : (val - rhs);
      }
      return val;
    }

    try {
      var result = parseExpr();
      if (pos !== expr.length || !isFinite(result)) {
        return { error: "عبارت ریاضی معتبر نیست." };
      }
      var rounded = Math.round(result * 1000000) / 1000000;
      return { value: rounded };
    } catch (e) {
      if (e && e.message === "div_zero") {
        return { error: "تقسیم بر صفر امکان‌پذیر نیست." };
      }
      return { error: "ساختار عبارت ریاضی معتبر نیست." };
    }
  }

  function formatHelp(section) {
    var s = String(section || "").trim().toLowerCase();
    if (s === "admin" || s === "مدیریت") {
      return (
        "دستورات مدیریت گروه:\n" +
        "/rules — نمایش قوانین گروه\n" +
        "/setrules متن — تغییر قوانین (ادمین)\n" +
        "/welcome [متن|off|reset] — پیام خوش‌آمدگویی با {name} (ادمین)\n" +
        "/goodbye on|off — پیام خداحافظی (ادمین)\n" +
        "/admins — لیست مالک و ادمین‌ها\n" +
        "/tagall [پیام] — فراخوانی اعضا (ادمین)\n" +
        "/note کلید [متن] — خواندن/ثبت یادداشت (ثبت برای ادمین)\n" +
        "/notes — لیست یادداشت‌های گروه"
      );
    }
    if (s === "fun" || s === "بازی" || s === "ابزار") {
      return (
        "دستورات ابزار و سرگرمی:\n" +
        "/dice [وجه یا NdM] — پرتاب تاس (مثال: /dice 3d6)\n" +
        "/coin — شیر یا خط\n" +
        "/pick الف | ب | ج — انتخاب تصادفی\n" +
        "/shuffle الف | ب | ج — بر زدن تصادفی لیست\n" +
        "/calc عبارت — ماشین‌حساب امن (مثال: /calc (12+8)*3)\n" +
        "/poll سوال | گزینه۱ | گزینه۲ — ساخت نظرسنجی (+ برای چندگزینه‌ای)"
      );
    }
    return (
      "راهنمای دستیار هوشمند گروه (نسخه ۲):\n" +
      "مدیریت: /rules • /setrules • /welcome • /goodbye • /admins • /tagall • /note • /notes\n" +
      "آمار: /stats • /top • /id\n" +
      "ابزار و بازی: /dice • /coin • /pick • /shuffle • /calc • /poll\n" +
      "برای جزئیات بیشتر: /help مدیریت یا /help ابزار"
    );
  }

  // ===== Event: Member Join =====
  if (event.type === "MEMBER_JOIN") {
    if (hasStorage()) {
      var wc = Number(api.getStorage("welcomeCount", 0)) || 0;
      api.setStorage("welcomeCount", wc + 1);
    }
    var welcomeCfg = api.getStorage("welcome", "");
    if (welcomeCfg === "__OFF__") return;
    var who = event.targetMemberName || "دوست عزیز";
    var tpl = welcomeCfg || DEFAULT_WELCOME;
    api.sendMessage(String(tpl).replace(/\{name\}/g, who));
    return;
  }

  // ===== Event: Member Leave =====
  if (event.type === "MEMBER_LEAVE") {
    if (!api.getStorage("goodbyeEnabled", false)) return;
    var leftWho = event.targetMemberName || "یکی از اعضا";
    api.sendMessage("خداحافظ " + leftWho + "، امیدواریم دوباره شما را ببینیم.");
    return;
  }

  // ===== Event: Poll Vote (lightweight stats tracking) =====
  if (event.type === "POLL_VOTE") {
    if (hasStorage()) {
      var pv = Number(api.getStorage("pollVotes", 0)) || 0;
      api.setStorage("pollVotes", pv + 1);
    }
    return;
  }

  // ===== Event: Regular Message =====
  if (event.type === "MESSAGE") {
    recordUserActivity();
    return;
  }

  if (event.type !== "COMMAND") {
    return;
  }

  var cmd = (event.command || "").toLowerCase();
  var argsText = (event.argsText || "").trim();
  var args = Array.isArray(event.args) ? event.args : [];

  if (cmd === "help") {
    api.reply(formatHelp(argsText));
    return;
  }

  if (cmd === "rules") {
    var rules = api.getStorage("rules", DEFAULT_RULES);
    api.reply("قوانین گروه:\n" + rules);
    return;
  }

  if (cmd === "setrules") {
    if (!event.senderIsAdmin) {
      api.reply("فقط مالک یا ادمین گروه می‌تواند قوانین را تغییر دهد.");
      return;
    }
    if (!argsText) {
      api.reply("مثال استفاده:\n/setrules احترام به اعضا و پرهیز از تبلیغات");
      return;
    }
    if (!api.setStorage("rules", argsText.slice(0, 1200))) {
      api.reply("دسترسی حافظه ربات برای ذخیره قوانین فعال نیست.");
      return;
    }
    api.reply("قوانین جدید گروه با موفقیت ذخیره شد.");
    return;
  }

  if (cmd === "welcome") {
    if (!argsText) {
      var cur = api.getStorage("welcome", "");
      if (cur === "__OFF__") {
        api.reply("پیام خوش‌آمدگویی فعلاً غیرفعال است. برای فعال‌سازی از /welcome reset یا /welcome متن استفاده کنید.");
      } else {
        api.reply("پیام خوش‌آمدگویی فعلی:\n" + (cur || DEFAULT_WELCOME) + "\n\nبرای تغییر (ادمین): /welcome سلام {name}!\nبرای خاموش کردن: /welcome off");
      }
      return;
    }
    if (!event.senderIsAdmin) {
      api.reply("فقط مالک یا ادمین گروه می‌تواند پیام خوش‌آمدگویی را تغییر دهد.");
      return;
    }
    var low = argsText.toLowerCase();
    if (low === "off" || low === "خاموش") {
      if (!api.setStorage("welcome", "__OFF__")) {
        api.reply("دسترسی حافظه ربات فعال نیست.");
        return;
      }
      api.reply("پیام خوش‌آمدگویی غیرفعال شد.");
      return;
    }
    if (low === "reset" || low === "پیشفرض") {
      if (!api.removeStorage("welcome")) {
        api.reply("دسترسی حافظه ربات فعال نیست.");
        return;
      }
      api.reply("پیام خوش‌آمدگویی به حالت پیش‌فرض بازگشت.");
      return;
    }
    if (!api.setStorage("welcome", argsText.slice(0, 300))) {
      api.reply("دسترسی حافظه ربات فعال نیست.");
      return;
    }
    api.reply("پیام خوش‌آمدگویی جدید ذخیره شد. (متغیر {name} با نام عضو جدید جایگزین می‌شود)");
    return;
  }

  if (cmd === "goodbye") {
    if (!event.senderIsAdmin) {
      api.reply("فقط مالک یا ادمین گروه می‌تواند پیام خداحافظی را تنظیم کند.");
      return;
    }
    var mode = (args[0] || "").toLowerCase();
    if (mode === "on" || mode === "روشن" || mode === "فعال") {
      if (!api.setStorage("goodbyeEnabled", true)) {
        api.reply("دسترسی حافظه ربات فعال نیست.");
        return;
      }
      api.reply("پیام خداحافظی هنگام خروج اعضا فعال شد.");
      return;
    }
    if (mode === "off" || mode === "خاموش" || mode === "غیرفعال") {
      if (!api.setStorage("goodbyeEnabled", false)) {
        api.reply("دسترسی حافظه ربات فعال نیست.");
        return;
      }
      api.reply("پیام خداحافظی غیرفعال شد.");
      return;
    }
    var enabledNow = !!api.getStorage("goodbyeEnabled", false);
    api.reply("وضعیت پیام خداحافظی: " + (enabledNow ? "فعال" : "غیرفعال") + "\nتغییر: /goodbye on یا /goodbye off");
    return;
  }

  if (cmd === "admins") {
    if (!api.hasPermission("READ_MEMBERS")) {
      api.reply("دسترسی خواندن لیست اعضا برای این ربات فعال نیست.");
      return;
    }
    var list = api.getMembers();
    var admins = list.filter(function (m) {
      return m && (m.role === "OWNER" || m.role === "ADMIN");
    });
    if (admins.length === 0) {
      api.reply("فهرست ادمین‌های گروه در دسترس نیست.");
      return;
    }
    var lines = admins.map(function (m) {
      var roleFa = m.role === "OWNER" ? "مالک" : "ادمین";
      return "• " + (m.displayName || "کاربر") + " (" + roleFa + ")";
    });
    api.reply("مدیران گروه «" + (event.chatTitle || "گروه") + "»:\n" + lines.join("\n"));
    return;
  }

  if (cmd === "tagall") {
    if (!event.senderIsAdmin) {
      api.reply("فقط مالک یا ادمین گروه می‌تواند از دستور /tagall استفاده کند.");
      return;
    }
    if (!api.hasPermission("READ_MEMBERS")) {
      api.reply("دسترسی خواندن لیست اعضا برای این ربات فعال نیست.");
      return;
    }
    var groupMembers = api.getMembers();
    if (!groupMembers || groupMembers.length === 0) {
      api.reply("لیست اعضای گروه در دسترس نیست.");
      return;
    }
    var names = groupMembers.slice(0, 25).map(function (m) {
      return "@" + (m.displayName || "عضو").replace(/\s+/g, "_");
    });
    var header = argsText ? (argsText + "\n\n") : "فراخوانی اعضای گروه:\n";
    api.reply(header + names.join(" "));
    return;
  }

  if (cmd === "stats") {
    var totalMsgs = Number(api.getStorage("msgCount", 0)) || 0;
    var welcomeCount = Number(api.getStorage("welcomeCount", 0)) || 0;
    var pollVotes = Number(api.getStorage("pollVotes", 0)) || 0;
    var memberCount = event.memberCount || 0;
    var members = api.getMembers();
    if (members && members.length > 0) memberCount = members.length;

    var statsObj = readObj("userStats");
    var statKeys = Object.keys(statsObj);
    var topLine = "";
    if (statKeys.length > 0) {
      statKeys.sort(function (a, b) {
        return (Number(statsObj[b] && statsObj[b].c) || 0) - (Number(statsObj[a] && statsObj[a].c) || 0);
      });
      var topUser = statsObj[statKeys[0]];
      if (topUser && topUser.n) {
        topLine = "\nفعال‌ترین عضو: " + topUser.n + " (" + (Number(topUser.c) || 0) + " پیام)";
      }
    }

    var notesObj = readObj("notes");
    api.reply(
      "آمار گروه «" + (event.chatTitle || "گروه") + "»:\n" +
      "تعداد اعضا: " + memberCount + "\n" +
      "پیام‌های ثبت‌شده: " + totalMsgs + "\n" +
      "خوش‌آمدگویی‌های انجام‌شده: " + welcomeCount + "\n" +
      "آرای نظرسنجی ثبت‌شده: " + pollVotes + "\n" +
      "تعداد یادداشت‌ها: " + Object.keys(notesObj).length +
      topLine
    );
    return;
  }

  if (cmd === "top") {
    var uStats = readObj("userStats");
    var uKeys = Object.keys(uStats);
    if (uKeys.length === 0) {
      api.reply("هنوز آمار فعالی برای اعضا ثبت نشده است. با ارسال پیام در گروه آمار به‌روز می‌شود.");
      return;
    }
    uKeys.sort(function (a, b) {
      return (Number(uStats[b] && uStats[b].c) || 0) - (Number(uStats[a] && uStats[a].c) || 0);
    });
    var topRows = uKeys.slice(0, 5).map(function (k, idx) {
      var u = uStats[k] || {};
      return (idx + 1) + ". " + (u.n || "عضو") + " — " + (Number(u.c) || 0) + " پیام";
    });
    api.reply("فعال‌ترین اعضای گروه:\n" + topRows.join("\n"));
    return;
  }

  if (cmd === "id") {
    var myStats = readObj("userStats")[safeUserKey(event.senderId)];
    var myCount = myStats && myStats.c ? Number(myStats.c) : 0;
    var roleText = event.senderIsAdmin ? "مالک / ادمین" : "عضو گروه";
    api.reply(
      "مشخصات شما در «" + (event.chatTitle || "گروه") + "»:\n" +
      "نام: " + (event.senderName || "کاربر") + "\n" +
      "نقش: " + roleText + "\n" +
      "پیام‌های ثبت‌شده: " + myCount
    );
    return;
  }

  if (cmd === "notes") {
    var allNotes = readObj("notes");
    var nKeys = Object.keys(allNotes);
    if (nKeys.length === 0) {
      api.reply("هنوز یادداشتی ثبت نشده است.\nادمین می‌تواند با /note نام متن یک یادداشت ذخیره کند.");
      return;
    }
    api.reply("یادداشت‌های گروه:\n• " + nKeys.join("\n• ") + "\n\nبرای مشاهده: /note نام");
    return;
  }

  if (cmd === "note") {
    if (!argsText) {
      api.reply("مثال:\n/note آدرس — خواندن یادداشت\n/note آدرس خیابان آزادی (ادمین)\n/note del آدرس — حذف یادداشت (ادمین)");
      return;
    }
    var notes = readObj("notes");
    var firstWord = String(args[0] || "").trim().toLowerCase();
    if (firstWord === "del" || firstWord === "remove" || firstWord === "حذف") {
      if (!event.senderIsAdmin) {
        api.reply("فقط مالک یا ادمین گروه می‌تواند یادداشت حذف کند.");
        return;
      }
      var delKey = String(args[1] || "").trim().toLowerCase().slice(0, MAX_NOTE_KEY_LEN);
      if (isReservedKey(delKey) || !Object.prototype.hasOwnProperty.call(notes, delKey)) {
        api.reply("یادداشتی با این نام پیدا نشد.");
        return;
      }
      delete notes[delKey];
      if (!api.setStorage("notes", notes)) {
        api.reply("دسترسی حافظه ربات فعال نیست.");
        return;
      }
      api.reply("یادداشت «" + delKey + "» حذف شد.");
      return;
    }

    var noteKey = firstWord.slice(0, MAX_NOTE_KEY_LEN);
    if (isReservedKey(noteKey)) {
      api.reply("نام یادداشت معتبر نیست.");
      return;
    }
    var afterKey = argsText.slice(String(args[0] || "").length).trim();
    if (!afterKey) {
      if (!Object.prototype.hasOwnProperty.call(notes, noteKey)) {
        api.reply("یادداشت «" + noteKey + "» ثبت نشده است. برای لیست یادداشت‌ها: /notes");
        return;
      }
      api.reply("یادداشت «" + noteKey + "»:\n" + notes[noteKey]);
      return;
    }

    if (!event.senderIsAdmin) {
      api.reply("فقط مالک یا ادمین گروه می‌تواند یادداشت ثبت یا ویرایش کند.");
      return;
    }
    if (!Object.prototype.hasOwnProperty.call(notes, noteKey) && Object.keys(notes).length >= MAX_NOTES) {
      api.reply("حداکثر " + MAX_NOTES + " یادداشت قابل ذخیره است. ابتدا یکی را با /note del نام حذف کنید.");
      return;
    }
    notes[noteKey] = afterKey.slice(0, MAX_NOTE_VAL_LEN);
    if (!api.setStorage("notes", notes)) {
      api.reply("دسترسی حافظه ربات فعال نیست.");
      return;
    }
    api.reply("یادداشت «" + noteKey + "» با موفقیت ذخیره شد.");
    return;
  }

  if (cmd === "dice") {
    var spec = toEnDigits(argsText).trim().toLowerCase();
    var count = 1;
    var sides = 6;
    if (spec) {
      var mNdM = /^(\d{1,2})d(\d{1,3})$/.exec(spec);
      var mSides = /^(\d{1,3})$/.exec(spec);
      if (mNdM) {
        count = parseInt(mNdM[1], 10);
        sides = parseInt(mNdM[2], 10);
      } else if (mSides) {
        sides = parseInt(mSides[1], 10);
      } else {
        api.reply("مثال پرتاب تاس:\n/dice (۱ تا ۶)\n/dice 20 (تاس ۲۰ وجهی)\n/dice 3d6 (۳ تاس ۶ وجهی)");
        return;
      }
    }
    if (count < 1 || count > 6 || sides < 2 || sides > 100) {
      api.reply("تعداد تاس باید بین ۱ تا ۶ و تعداد وجه‌ها بین ۲ تا ۱۰۰ باشد.");
      return;
    }
    var rolls = [];
    var sum = 0;
    for (var r = 0; r < count; r++) {
      var v = Math.floor(Math.random() * sides) + 1;
      rolls.push(v);
      sum += v;
    }
    if (count === 1) {
      api.reply("نتیجه تاس (" + sides + " وجهی) برای " + (event.senderName || "شما") + ": " + sum);
    } else {
      api.reply("نتیجه " + count + " تاس " + sides + " وجهی: " + rolls.join("، ") + "  |  مجموع: " + sum);
    }
    return;
  }

  if (cmd === "coin") {
    var side = Math.random() < 0.5 ? "شیر" : "خط";
    api.reply("نتیجه سکه برای " + (event.senderName || "شما") + ": " + side);
    return;
  }

  if (cmd === "pick") {
    var choices = splitItems(argsText);
    if (choices.length < 2) {
      api.reply("مثال انتخاب تصادفی:\n/pick پیتزا | کباب | برگر");
      return;
    }
    var picked = choices[Math.floor(Math.random() * choices.length)];
    api.reply("انتخاب تصادفی: «" + picked + "»");
    return;
  }

  if (cmd === "shuffle") {
    var items = splitItems(argsText).slice(0, 20);
    if (items.length < 2) {
      api.reply("مثال بر زدن لیست:\n/shuffle علی | سارا | رضا | مینا");
      return;
    }
    for (var si = items.length - 1; si > 0; si--) {
      var sj = Math.floor(Math.random() * (si + 1));
      var tmp = items[si];
      items[si] = items[sj];
      items[sj] = tmp;
    }
    var numbered = items.map(function (item, idx) { return (idx + 1) + ". " + item; });
    api.reply("ترتیب تصادفی:\n" + numbered.join("\n"));
    return;
  }

  if (cmd === "calc") {
    var calcRes = safeCalc(argsText);
    if (calcRes.error) {
      api.reply(calcRes.error);
      return;
    }
    api.reply("نتیجه: " + calcRes.value);
    return;
  }

  if (cmd === "poll") {
    if (!api.hasPermission("SEND_POLL")) {
      api.reply("دسترسی ساخت نظرسنجی برای این ربات فعال نیست.");
      return;
    }
    var pollRaw = argsText;
    var allowMulti = false;
    if (pollRaw.indexOf("--multi") === 0) {
      allowMulti = true;
      pollRaw = pollRaw.slice(7).trim();
    } else if (pollRaw.indexOf("+") === 0) {
      allowMulti = true;
      pollRaw = pollRaw.slice(1).trim();
    }
    var parts = pollRaw.split("|").map(function (p) { return p.trim(); }).filter(function (p) { return p.length > 0; });
    if (parts.length < 3) {
      api.reply("الگوی ساخت نظرسنجی:\n/poll ناهار چی بخوریم؟ | پیتزا | کباب | برگر\n(برای چندگزینه‌ای یک + ابتدای سوال بگذارید)");
      return;
    }
    var uniqOpts = [];
    for (var oi = 1; oi < parts.length && uniqOpts.length < 10; oi++) {
      if (uniqOpts.indexOf(parts[oi]) < 0) uniqOpts.push(parts[oi]);
    }
    if (uniqOpts.length < 2) {
      api.reply("برای نظرسنجی حداقل ۲ گزینه متفاوت لازم است.");
      return;
    }
    api.sendPoll(parts[0], uniqOpts, allowMulti);
    return;
  }
});
"""
