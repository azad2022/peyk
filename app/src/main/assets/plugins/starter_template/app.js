(function () {
  'use strict';

  var COLLECTION = 'notes';
  var isBusy = false;

  function setBusy(busy) {
    isBusy = Boolean(busy);
    var saveBtn = document.getElementById('saveBtn');
    var exportBtn = document.getElementById('exportBtn');
    if (saveBtn) saveBtn.disabled = isBusy;
    if (exportBtn) exportBtn.disabled = isBusy;
  }

  function setStatus(text, isError) {
    var el = document.getElementById('statusText');
    if (!el) return;
    el.textContent = text || '';
    el.style.color = isError ? '#d13442' : '';
  }

  async function renderNotes() {
    var listEl = document.getElementById('noteList');
    var records = await window.PeykPlugin.storage.list(COLLECTION);
    listEl.innerHTML = '';
    if (!records || records.length === 0) {
      var empty = document.createElement('li');
      empty.textContent = 'هنوز یادداشتی ثبت نشده است.';
      listEl.appendChild(empty);
      return;
    }
    records.forEach(function (rec) {
      var li = document.createElement('li');
      var span = document.createElement('span');
      span.textContent = rec.payload && rec.payload.text ? rec.payload.text : '';
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'del';
      btn.textContent = 'حذف';
      btn.addEventListener('click', async function () {
        if (isBusy) return;
        setBusy(true);
        try {
          await window.PeykPlugin.storage.delete(COLLECTION, rec.recordId);
          await renderNotes();
          setStatus('یادداشت حذف شد.', false);
        } catch (err) {
          setStatus((err && err.message) || 'خطا در حذف یادداشت.', true);
        } finally {
          setBusy(false);
        }
      });
      li.appendChild(span);
      li.appendChild(btn);
      listEl.appendChild(li);
    });
  }

  async function init() {
    try {
      if (!window.PeykPlugin) {
        setStatus('خطا: window.PeykPlugin در دسترس نیست.', true);
        return;
      }
      var info = await window.PeykPlugin.getInfo();
      var env = await window.PeykPlugin.getEnvironment();
      if (env && env.isDarkTheme) {
        document.body.classList.add('dark');
        document.body.classList.add('theme-dark');
      }
      document.getElementById('pluginTitle').textContent = info.name;
      document.getElementById('pluginMeta').textContent =
        'نسخه ' + info.version + ' • API v' + info.apiVersion + ' • نویسنده: ' + info.author;

      document.getElementById('saveBtn').addEventListener('click', async function () {
        if (isBusy) return;
        var input = document.getElementById('noteInput');
        var text = input.value.trim().slice(0, 500);
        if (!text) return;
        setBusy(true);
        try {
          var id = 'n_' + Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 6);
          await window.PeykPlugin.storage.set(COLLECTION, id, {
            text: text,
            createdAt: new Date().toISOString()
          });
          input.value = '';
          await renderNotes();
          setStatus('یادداشت در فضای اختصاصی ذخیره شد.', false);
        } catch (err) {
          setStatus((err && err.message) || 'خطا در ذخیره یادداشت.', true);
        } finally {
          setBusy(false);
        }
      });

      document.getElementById('exportBtn').addEventListener('click', async function () {
        if (isBusy) return;
        setBusy(true);
        try {
          var backup = await window.PeykPlugin.storage.exportBackup();
          var res = await window.PeykPlugin.files.exportText(
            'starter_backup.json',
            backup.json,
            'application/json'
          );
          if (res && res.saved) {
            setStatus('فایل پشتیبان با موفقیت ذخیره شد.', false);
          } else if (!res || !res.cancelled) {
            setStatus('ذخیره فایل پشتیبان ناموفق بود.', true);
          }
        } catch (err) {
          setStatus((err && err.message) || 'خطا در خروجی گرفتن از فایل پشتیبان.', true);
        } finally {
          setBusy(false);
        }
      });

      await renderNotes();
    } catch (err) {
      setStatus((err && err.message) || 'خطا در راه‌اندازی افزونه نمونه.', true);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
