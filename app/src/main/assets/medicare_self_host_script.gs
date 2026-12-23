/**
 * MediCare Pro — Free Self-Hosted Backend (Google Apps Script + Google Sheets)
 * --------------------------------------------------------------------------
 * Owner Account: subhashalase7@gmail.com
 * Cost: ₹0 forever (uses your own Google Drive / Google Sheets, zero external cloud quota)
 *
 * 3-MINUTE SETUP:
 * 1. Open https://script.google.com while signed into subhashalase7@gmail.com
 * 2. Click "New project", delete the default code, paste this ENTIRE file, and Save.
 * 3. Click "Deploy" -> "New deployment" -> Type: "Web app"
 *    - Execute as: Me (subhashalase7@gmail.com)
 *    - Who has access: Anyone
 * 4. Copy the Web App URL (https://script.google.com/macros/s/.../exec)
 * 5. Open MediCare Pro -> Owner Admin Panel -> Config -> Self-Hosted Cloud Server
 *    Paste the Web App URL + choose a strong Admin Key (optional: run setupAdminKey() first)
 *    and tap "Save & Test".
 *
 * Opening the Web App URL directly in Chrome/Safari opens the Web Admin Dashboard.
 */

var ORDERS_SHEET = 'Orders';
var CODES_SHEET = 'ActivationCodes';
var SETTINGS_SHEET = 'Settings';

var ORDER_HEADERS = [
  'orderRef', 'status', 'planCode', 'planName', 'durationDays', 'isLifetime',
  'originalAmountPaise', 'appliedDiscountPaise', 'exactAmountPaise', 'currency',
  'upiIdSnapshot', 'payeeNameSnapshot', 'upiUriSnapshot',
  'customerName', 'customerPhone', 'customerEmail', 'customerAddress',
  'customerDeviceId', 'utrReference', 'autoRenewEnabled', 'notes',
  'createdAt', 'updatedAt'
];

var CODE_HEADERS = [
  'codeHash', 'orderRef', 'planName', 'durationDays', 'isLifetime',
  'amountPaise', 'maskedCode', 'status', 'issuedBy', 'issuedAt',
  'redeemedByDeviceId', 'redeemedByEmail', 'redeemedAt'
];

function getOrCreateSheet_(name, headers) {
  var ss = getSpreadsheet_();
  var sheet = ss.getSheetByName(name);
  if (!sheet) {
    sheet = ss.insertSheet(name);
    if (headers && headers.length > 0) {
      sheet.getRange(1, 1, 1, headers.length).setValues([headers]);
      sheet.setFrozenRows(1);
    }
  }
  return sheet;
}

function getSpreadsheet_() {
  var props = PropertiesService.getScriptProperties();
  var sheetId = props.getProperty('MEDICARE_SHEET_ID');
  if (sheetId) {
    try {
      return SpreadsheetApp.openById(sheetId);
    } catch (e) {
      // Recreate if manually deleted
    }
  }
  var ss = SpreadsheetApp.create('MediCare Pro Database');
  props.setProperty('MEDICARE_SHEET_ID', ss.getId());
  return ss;
}

function getConfiguredAdminKey_() {
  var props = PropertiesService.getScriptProperties();
  return (props.getProperty('MEDICARE_ADMIN_KEY') || '').trim();
}

function setAdminKey(newKey) {
  var clean = String(newKey || '').trim();
  if (clean.length < 8) {
    throw new Error('Admin key must be at least 8 characters.');
  }
  PropertiesService.getScriptProperties().setProperty('MEDICARE_ADMIN_KEY', clean);
  return 'Admin key saved successfully.';
}

function isAdminAuthorized_(providedKey) {
  var expected = getConfiguredAdminKey_();
  if (!expected) return false;
  var actual = String(providedKey || '').trim();
  if (!actual || actual.length !== expected.length) return false;
  var diff = 0;
  for (var i = 0; i < expected.length; i++) {
    diff |= expected.charCodeAt(i) ^ actual.charCodeAt(i);
  }
  return diff === 0;
}

function jsonOut_(obj) {
  return ContentService
    .createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

function doGet(e) {
  var params = (e && e.parameter) ? e.parameter : {};
  var action = String(params.action || '').trim().toLowerCase();

  if (!action) {
    return renderAdminDashboardHtml_();
  }

  try {
    if (action === 'ping') {
      var ss = getSpreadsheet_();
      getOrCreateSheet_(ORDERS_SHEET, ORDER_HEADERS);
      getOrCreateSheet_(CODES_SHEET, CODE_HEADERS);
      return jsonOut_({
        ok: true,
        host: 'MediCare Pro Google Apps Script Host',
        spreadsheetName: ss.getName(),
        adminKeyConfigured: getConfiguredAdminKey_().length >= 8,
        serverTimeMs: Date.now()
      });
    }

    if (action === 'list_orders') {
      if (!isAdminAuthorized_(params.adminKey)) {
        return jsonOut_({ ok: false, error: 'Unauthorized: invalid or unconfigured adminKey' });
      }
      return jsonOut_({ ok: true, orders: readAllObjects_(ORDERS_SHEET, ORDER_HEADERS) });
    }

    if (action === 'list_codes') {
      if (!isAdminAuthorized_(params.adminKey)) {
        return jsonOut_({ ok: false, error: 'Unauthorized: invalid or unconfigured adminKey' });
      }
      return jsonOut_({ ok: true, codes: readAllObjects_(CODES_SHEET, CODE_HEADERS) });
    }

    if (action === 'get_order_status') {
      var ref = String(params.orderRef || '').trim();
      if (!ref) return jsonOut_({ ok: false, error: 'Missing orderRef' });
      var found = findRowByKey_(ORDERS_SHEET, ORDER_HEADERS, 'orderRef', ref);
      if (!found) return jsonOut_({ ok: false, error: 'Order not found' });
      return jsonOut_({
        ok: true,
        order: {
          orderRef: found.obj.orderRef,
          status: found.obj.status,
          notes: found.obj.notes,
          planName: found.obj.planName,
          exactAmountPaise: Number(found.obj.exactAmountPaise || 0),
          updatedAt: Number(found.obj.updatedAt || 0)
        }
      });
    }

    return jsonOut_({ ok: false, error: 'Unknown action: ' + action });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err && err.message ? err.message : err) });
  }
}

function doPost(e) {
  var lock = LockService.getScriptLock();
  try {
    lock.waitLock(15000);
    var body = {};
    if (e && e.postData && e.postData.contents) {
      body = JSON.parse(e.postData.contents);
    }
    var action = String(body.action || '').trim().toLowerCase();

    if (action === 'ping') {
      var ss = getSpreadsheet_();
      getOrCreateSheet_(ORDERS_SHEET, ORDER_HEADERS);
      getOrCreateSheet_(CODES_SHEET, CODE_HEADERS);
      return jsonOut_({
        ok: true,
        host: 'MediCare Pro Google Apps Script Host',
        spreadsheetName: ss.getName(),
        adminKeyConfigured: getConfiguredAdminKey_().length >= 8,
        serverTimeMs: Date.now()
      });
    }

    if (action === 'create_order') {
      var order = body.order || {};
      var orderRef = String(order.orderRef || '').trim();
      if (!orderRef || orderRef.length > 128) {
        return jsonOut_({ ok: false, error: 'Invalid orderRef' });
      }
      var exactPaise = Number(order.exactAmountPaise || 0);
      if (!isFinite(exactPaise) || exactPaise < 100) {
        return jsonOut_({ ok: false, error: 'Invalid exactAmountPaise' });
      }
      var now = Date.now();
      var existing = findRowByKey_(ORDERS_SHEET, ORDER_HEADERS, 'orderRef', orderRef);
      if (existing) {
        return jsonOut_({ ok: true, orderRef: orderRef, duplicate: true });
      }
      var rowObj = {
        orderRef: orderRef,
        status: 'PENDING_PAYMENT',
        planCode: String(order.planCode || ''),
        planName: String(order.planName || ''),
        durationDays: Number(order.durationDays || 30),
        isLifetime: Boolean(order.isLifetime),
        originalAmountPaise: Number(order.originalAmountPaise || exactPaise),
        appliedDiscountPaise: Number(order.appliedDiscountPaise || 0),
        exactAmountPaise: exactPaise,
        currency: 'INR',
        upiIdSnapshot: String(order.upiIdSnapshot || ''),
        payeeNameSnapshot: String(order.payeeNameSnapshot || ''),
        upiUriSnapshot: String(order.upiUriSnapshot || ''),
        customerName: String(order.customerName || ''),
        customerPhone: String(order.customerPhone || ''),
        customerEmail: String(order.customerEmail || ''),
        customerAddress: String(order.customerAddress || ''),
        customerDeviceId: String(order.customerDeviceId || ''),
        utrReference: String(order.utrReference || ''),
        autoRenewEnabled: Boolean(order.autoRenewEnabled),
        notes: String(order.notes || ''),
        createdAt: Number(order.createdAt || now),
        updatedAt: now
      };
      appendObject_(ORDERS_SHEET, ORDER_HEADERS, rowObj);
      return jsonOut_({ ok: true, orderRef: orderRef });
    }

    if (action === 'update_order_status') {
      if (!isAdminAuthorized_(body.adminKey)) {
        return jsonOut_({ ok: false, error: 'Unauthorized: invalid adminKey' });
      }
      var targetRef = String(body.orderRef || '').trim();
      var newStatus = String(body.status || '').trim().toUpperCase();
      var allowed = {
        'PENDING_PAYMENT': true,
        'AWAITING_VERIFICATION': true,
        'CONFIRMED_FOR_PAYMENT': true,
        'APPROVED': true,
        'REJECTED': true,
        'CANCELLED': true
      };
      if (!targetRef || !allowed[newStatus]) {
        return jsonOut_({ ok: false, error: 'Invalid orderRef or status' });
      }
      var found = findRowByKey_(ORDERS_SHEET, ORDER_HEADERS, 'orderRef', targetRef);
      if (!found) return jsonOut_({ ok: false, error: 'Order not found' });
      found.obj.status = newStatus;
      if (typeof body.notes === 'string') found.obj.notes = body.notes;
      found.obj.updatedAt = Date.now();
      updateRowObject_(ORDERS_SHEET, ORDER_HEADERS, found.rowIndex, found.obj);
      return jsonOut_({ ok: true, orderRef: targetRef, status: newStatus });
    }

    if (action === 'issue_code') {
      if (!isAdminAuthorized_(body.adminKey)) {
        return jsonOut_({ ok: false, error: 'Unauthorized: invalid adminKey' });
      }
      var codeHash = String(body.codeHash || '').trim().toLowerCase();
      if (!/^[a-f0-9]{64}$/.test(codeHash)) {
        return jsonOut_({ ok: false, error: 'Invalid SHA-256 codeHash' });
      }
      var existingCode = findRowByKey_(CODES_SHEET, CODE_HEADERS, 'codeHash', codeHash);
      if (existingCode) {
        return jsonOut_({ ok: true, codeHash: codeHash, duplicate: true });
      }
      appendObject_(CODES_SHEET, CODE_HEADERS, {
        codeHash: codeHash,
        orderRef: String(body.orderRef || ''),
        planName: String(body.planName || ''),
        durationDays: Number(body.durationDays || 30),
        isLifetime: Boolean(body.isLifetime),
        amountPaise: Number(body.amountPaise || 0),
        maskedCode: String(body.maskedCode || ''),
        status: 'ISSUED',
        issuedBy: String(body.issuedBy || 'Owner'),
        issuedAt: Date.now(),
        redeemedByDeviceId: '',
        redeemedByEmail: '',
        redeemedAt: 0
      });
      return jsonOut_({ ok: true, codeHash: codeHash });
    }

    if (action === 'verify_and_consume_code') {
      var hash = String(body.codeHash || '').trim().toLowerCase();
      if (!/^[a-f0-9]{64}$/.test(hash)) {
        return jsonOut_({ ok: false, error: 'Invalid activation code format' });
      }
      var foundCode = findRowByKey_(CODES_SHEET, CODE_HEADERS, 'codeHash', hash);
      if (!foundCode) return jsonOut_({ ok: false, error: 'Code not found' });
      if (String(foundCode.obj.status || '').toUpperCase() !== 'ISSUED') {
        return jsonOut_({ ok: false, error: 'Code already used or revoked' });
      }
      foundCode.obj.status = 'REDEEMED';
      foundCode.obj.redeemedByDeviceId = String(body.deviceId || '');
      foundCode.obj.redeemedByEmail = String(body.email || '');
      foundCode.obj.redeemedAt = Date.now();
      updateRowObject_(CODES_SHEET, CODE_HEADERS, foundCode.rowIndex, foundCode.obj);
      return jsonOut_({ ok: true, code: foundCode.obj });
    }

    return jsonOut_({ ok: false, error: 'Unknown action: ' + action });
  } catch (err) {
    return jsonOut_({ ok: false, error: String(err && err.message ? err.message : err) });
  } finally {
    try { lock.releaseLock(); } catch (e) {}
  }
}

function readAllObjects_(sheetName, headers) {
  var sheet = getOrCreateSheet_(sheetName, headers);
  var lastRow = sheet.getLastRow();
  if (lastRow <= 1) return [];
  var values = sheet.getRange(2, 1, lastRow - 1, headers.length).getValues();
  return values.map(function(row) {
    var obj = {};
    for (var i = 0; i < headers.length; i++) obj[headers[i]] = row[i];
    return obj;
  });
}

function findRowByKey_(sheetName, headers, keyName, keyValue) {
  var sheet = getOrCreateSheet_(sheetName, headers);
  var lastRow = sheet.getLastRow();
  if (lastRow <= 1) return null;
  var colIdx = headers.indexOf(keyName);
  if (colIdx < 0) return null;
  var values = sheet.getRange(2, 1, lastRow - 1, headers.length).getValues();
  for (var r = 0; r < values.length; r++) {
    if (String(values[r][colIdx] || '') === String(keyValue)) {
      var obj = {};
      for (var c = 0; c < headers.length; c++) obj[headers[c]] = values[r][c];
      return { rowIndex: r + 2, obj: obj };
    }
  }
  return null;
}

function appendObject_(sheetName, headers, obj) {
  var sheet = getOrCreateSheet_(sheetName, headers);
  var row = headers.map(function(h) { return obj[h] !== undefined ? obj[h] : ''; });
  sheet.appendRow(row);
}

function updateRowObject_(sheetName, headers, rowIndex, obj) {
  var sheet = getOrCreateSheet_(sheetName, headers);
  var row = headers.map(function(h) { return obj[h] !== undefined ? obj[h] : ''; });
  sheet.getRange(rowIndex, 1, 1, headers.length).setValues([row]);
}

function renderAdminDashboardHtml_() {
  var html = '<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
    + '<title>MediCare Pro — Self-Hosted Admin</title>'
    + '<style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#f8fafc;margin:0;padding:16px}'
    + '.card{background:#1e293b;border-radius:12px;padding:16px;margin-bottom:12px;border:1px solid #334155}'
    + 'input,button{padding:10px;border-radius:8px;border:1px solid #475569;font-size:14px}'
    + 'input{background:#0f172a;color:#fff;width:100%;box-sizing:border-box;margin-bottom:8px}'
    + 'button{background:#0284c7;color:#fff;border:none;cursor:pointer;margin-right:8px}'
    + 'button.reject{background:#dc2626}button.ok{background:#16a34a}'
    + '.badge{display:inline-block;padding:2px 8px;border-radius:99px;font-size:12px;background:#334155}</style></head><body>'
    + '<h2>MediCare Pro — Free Self-Hosted Admin</h2>'
    + '<div class="card"><input id="k" type="password" placeholder="Enter your Admin Key"><button onclick="loadOrders()">Load Orders</button><span id="msg"></span></div>'
    + '<div id="list"></div>'
    + '<script>'
    + 'async function loadOrders(){const k=document.getElementById("k").value;const m=document.getElementById("msg");m.textContent=" Loading...";'
    + 'const r=await fetch("?action=list_orders&adminKey="+encodeURIComponent(k));const d=await r.json();'
    + 'if(!d.ok){m.textContent=" "+d.error;return;}m.textContent=" Loaded "+d.orders.length+" orders";'
    + 'const l=document.getElementById("list");l.innerHTML="";'
    + 'd.orders.slice().reverse().forEach(o=>{const c=document.createElement("div");c.className="card";'
    + 'const amt=(Number(o.exactAmountPaise||0)/100).toFixed(2);'
    + 'c.innerHTML="<b>"+esc(o.customerName)+"</b> <span class=badge>"+esc(o.status)+"</span><br>"'
    + '+esc(o.orderRef)+" &bull; "+esc(o.planName)+" &bull; &#8377;"+amt+"<br>"'
    + '+esc(o.customerPhone)+" &bull; "+esc(o.customerEmail)+"<br><br>";'
    + 'const b1=document.createElement("button");b1.className="ok";b1.textContent="Approve";b1.onclick=()=>setStatus(k,o.orderRef,"APPROVED");'
    + 'const b2=document.createElement("button");b2.className="reject";b2.textContent="Reject";b2.onclick=()=>setStatus(k,o.orderRef,"REJECTED");'
    + 'c.appendChild(b1);c.appendChild(b2);l.appendChild(c);});}'
    + 'async function setStatus(k,ref,st){await fetch("",{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify({action:"update_order_status",adminKey:k,orderRef:ref,status:st})});loadOrders();}'
    + 'function esc(s){return String(s||"").replace(/[&<>"\x27]/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;","\\"":"&quot;","\x27":"&#39;"}[c]));}'
    + '</script></body></html>';
  return HtmlService.createHtmlOutput(html).setTitle('MediCare Pro Admin');
}
