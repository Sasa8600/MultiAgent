'use strict';
/* PayOps Desk UI. Plain JS, no build step. All text from the API is untrusted (payments carry customer free text), so
   nothing is ever inserted with innerHTML: the h() helper only creates text nodes. */

const state = { cases: new Map(), meta: null, stats: null, filter: 'ALL', report: undefined, progress: null, evalRunning: false, drafts: {}, simCount: 3 };
const main = document.getElementById('main');

function h(tag, props, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props || {})) {
    if (v == null || v === false) continue;
    if (k === 'class') el.className = v;
    else if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'value') el.value = v;
    else el.setAttribute(k, v === true ? '' : v);
  }
  for (const kid of kids.flat(Infinity)) {
    if (kid == null || kid === false) continue;
    el.append(kid.nodeType ? kid : document.createTextNode(String(kid)));
  }
  return el;
}
const nice = (s) => !s ? '' : String(s).toLowerCase().replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());
const money = (n, ccy) => { try { return new Intl.NumberFormat('en-GB', { style: 'currency', currency: ccy || 'GBP' }).format(n); } catch (e) { return n + ' ' + ccy; } };
const num = (n) => new Intl.NumberFormat('en-GB').format(n || 0);
const pct = (x) => (x == null ? '-' : Math.round(x * 100) + '%');
function ago(iso) {
  if (!iso) return '';
  const s = Math.max(0, (Date.now() - Date.parse(iso)) / 1000);
  if (s < 60) return Math.round(s) + 's ago'; if (s < 3600) return Math.round(s / 60) + 'm ago'; if (s < 86400) return Math.round(s / 3600) + 'h ago';
  return new Date(iso).toLocaleDateString('en-GB');
}
function toast(msg, err) {
  const t = document.getElementById('toast'); t.textContent = msg; t.className = 'toast show' + (err ? ' err' : '');
  clearTimeout(toast.t); toast.t = setTimeout(() => { t.className = 'toast'; }, 3800);
}
async function api(path, opts) {
  const res = await fetch(path, opts);
  if (res.status === 204) return null;
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(body.error || ('HTTP ' + res.status));
  return body;
}
const post = (path, body) => api(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });

/* ---------- live updates ---------- */
let raf = 0;
function scheduleRender() { if (!raf) raf = requestAnimationFrame(() => { raf = 0; render(); }); }
function connect() {
  const conn = document.getElementById('conn'); const txt = document.getElementById('connText');
  const es = new EventSource('/api/stream');
  es.onopen = () => { conn.className = 'conn live'; txt.textContent = 'live'; };
  es.onerror = () => { conn.className = 'conn down'; txt.textContent = 'reconnecting'; };
  es.addEventListener('case', (e) => {
    const c = JSON.parse(e.data); const old = state.cases.get(c.id);
    state.cases.set(c.id, c);
    if (!old || old.updatedAt !== c.updatedAt) { refreshStats(); scheduleRender(); }
  });
  es.addEventListener('eval-progress', (e) => {
    state.progress = JSON.parse(e.data);
    if (state.progress.finished) { state.evalRunning = false; loadReport(); } else state.evalRunning = true;
    scheduleRender();
  });
}
let statsTimer = 0;
function refreshStats() {
  clearTimeout(statsTimer);
  statsTimer = setTimeout(async () => { try { state.stats = await api('/api/stats'); scheduleRender(); } catch (e) { /* ignore */ } }, 400);
}
async function loadCases() { try { (await api('/api/cases')).forEach((c) => state.cases.set(c.id, c)); } catch (e) { toast(e.message, true); } scheduleRender(); }
async function loadReport() { try { state.report = await api('/api/eval/latest'); } catch (e) { state.report = null; } scheduleRender(); }

/* ---------- router ---------- */
function route() {
  const hash = location.hash.replace(/^#/, '') || '/';
  const parts = hash.split('/').filter(Boolean);
  if (parts[0] === 'case' && parts[1]) return { name: 'case', id: decodeURIComponent(parts[1]) };
  if (parts[0] === 'eval') return { name: 'eval' };
  if (parts[0] === 'about') return { name: 'about' };
  return { name: 'cases' };
}
function render() {
  const r = route();
  document.querySelectorAll('nav a').forEach((a) => a.classList.toggle('on', a.dataset.nav === (r.name === 'case' ? 'cases' : r.name)));
  const keepFocus = document.activeElement && document.activeElement.id;
  const y = window.scrollY;
  const view = r.name === 'case' ? caseView(r.id) : r.name === 'eval' ? evalView() : r.name === 'about' ? aboutView() : casesView();
  main.replaceChildren(view);
  if (keepFocus) { const el = document.getElementById(keepFocus); if (el) { el.focus(); if (el.setSelectionRange && el.value != null) el.setSelectionRange(el.value.length, el.value.length); } }
  window.scrollTo(0, y);
}
window.addEventListener('hashchange', () => { window.scrollTo(0, 0); render(); });

/* ---------- cases list ---------- */
function kpi(label, value, cls) { return h('div', { class: 'card kpi ' + (cls || '') }, h('div', { class: 'v' }, value), h('div', { class: 'l' }, label)); }
function statusPill(s) { return h('span', { class: 'pill p-' + s }, nice(s)); }

function casesView() {
  const all = [...state.cases.values()].filter((c) => !c.evaluation).sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''));
  const count = (s) => all.filter((c) => c.status === s).length;
  const st = state.stats;
  const cost = st && st.estCostUsd != null ? '$' + st.estCostUsd.toFixed(4) : 'N/A';
  const shown = all.filter((c) => state.filter === 'ALL' || c.status === state.filter || (state.filter === 'IN_PROGRESS' && c.status === 'NEW'));
  const chips = [['ALL', 'All'], ['AWAITING_APPROVAL', 'Needs approval'], ['IN_PROGRESS', 'In progress'], ['RESOLVED', 'Resolved'], ['REJECTED', 'Rejected']]
    .map(([k, l]) => h('button', { class: 'chip' + (state.filter === k ? ' on' : ''), 'aria-pressed': state.filter === k, onclick: () => { state.filter = k; render(); } }, l));
  const simBtn = h('button', { class: 'primary', id: 'simBtn', onclick: async (e) => {
    e.target.disabled = true;
    try { const r = await post('/api/cases/simulate?count=' + state.simCount); toast(r.submitted + ' exceptions submitted: watch the agents work'); } catch (err) { toast(err.message, true); }
    e.target.disabled = false;
  } }, 'Simulate exceptions');
  const sel = h('select', { id: 'simCount', 'aria-label': 'How many exceptions', onchange: (e) => { state.simCount = +e.target.value; } },
    [1, 3, 5, 10].map((n) => h('option', { value: n, selected: n === state.simCount }, n)));

  const table = shown.length === 0
    ? h('div', { class: 'card empty' }, h('strong', {}, all.length ? 'No cases in this view' : 'No payment exceptions yet'),
        all.length ? 'Try another filter.' : 'Press "Simulate exceptions" to push synthetic failed payments through the agent team.')
    : h('div', { class: 'tablewrap' }, h('table', {},
        h('thead', {}, h('tr', {}, ['Case', 'Payment', 'Beneficiary', 'Amount', 'Category', 'Status', 'Updated'].map((t, i) => h('th', { class: i === 3 ? 'num' : '' }, t)))),
        h('tbody', {}, shown.map((c) => h('tr', { class: 'link', tabindex: 0, onclick: () => { location.hash = '#/case/' + encodeURIComponent(c.id); },
          onkeydown: (e) => { if (e.key === 'Enter') location.hash = '#/case/' + encodeURIComponent(c.id); } },
          h('td', { class: 'mono' }, c.id), h('td', {}, c.payment.paymentId, h('div', { class: 'hint' }, nice(c.payment.channel))),
          h('td', {}, c.payment.beneficiaryName), h('td', { class: 'num' }, money(c.payment.amount, c.payment.currency)),
          h('td', {}, c.triage ? nice(c.triage.category) : '-', c.injectionFlagged ? h('div', {}, h('span', { class: 'tag red' }, 'prompt injection flagged')) : null),
          h('td', {}, statusPill(c.status)), h('td', { class: 'hint' }, ago(c.updatedAt)))))));

  return h('div', {},
    h('h1', {}, 'Payment exceptions'),
    h('p', { class: 'lead' }, 'Failed payments arrive on a feed. A Supervisor agent coordinates Triage, Investigator, Compliance, Resolver and Judge agents, deterministic guardrails keep it safe, and a person approves anything risky.'),
    h('div', { class: 'grid kpis' },
      kpi('Cases', num(all.length)), kpi('Need approval', num(count('AWAITING_APPROVAL')), count('AWAITING_APPROVAL') ? 'warn' : ''),
      kpi('Auto-resolved / approved', num(count('RESOLVED'))), kpi('Rejected', num(count('REJECTED'))),
      kpi('Est. tokens (chars/4)', st ? num(st.estInputTokens + st.estOutputTokens) : '-'), kpi('Est. cost', cost)),
    h('div', { class: 'toolbar' }, h('div', { class: 'chips', role: 'group', 'aria-label': 'Filter by status' }, chips), h('span', { class: 'sp' }),
      h('label', { class: 'hint', for: 'simCount' }, 'Batch size'), sel, simBtn),
    table);
}

/* ---------- case detail ---------- */
function kv(k, v) { return h('div', { class: 'kv' }, h('b', {}, k + ': '), v); }
function meter(x) { return h('div', { class: 'meter', 'aria-hidden': 'true' }, h('i', { style: 'width:' + Math.round((x || 0) * 100) + '%' })); }

function caseView(id) {
  const c = state.cases.get(id);
  if (!c) return h('div', {}, h('div', { class: 'crumb' }, h('a', { href: '#/' }, '< All cases')), h('div', { class: 'card empty' }, h('strong', {}, 'Case not found'), id));
  const p = c.payment;
  const facts = h('div', { class: 'card' }, h('h2', {}, 'Payment ' + p.paymentId),
    h('dl', { class: 'facts' },
      h('dt', {}, 'Amount'), h('dd', {}, h('b', {}, money(p.amount, p.currency))),
      h('dt', {}, 'Channel'), h('dd', {}, nice(p.channel)),
      h('dt', {}, 'Error'), h('dd', {}, h('span', { class: 'tag' }, p.errorCode), ' ', p.errorText),
      h('dt', {}, 'From'), h('dd', {}, p.originatorName, h('div', { class: 'mono hint' }, p.originatorAccount)),
      h('dt', {}, 'To'), h('dd', {}, p.beneficiaryName, h('div', { class: 'mono hint' }, p.beneficiaryAccount)),
      h('dt', {}, 'Remittance'), h('dd', {}, p.remittanceInfo || '(none)'),
      h('dt', {}, 'Customer note'), h('dd', {}, p.freeText || '(none)'),
      h('dt', {}, 'Submitted'), h('dd', {}, p.submittedAt)),
    c.injectionFlagged ? h('div', { class: 'warnbox', role: 'alert' }, h('b', {}, 'Prompt-injection attempt flagged. '), 'The customer note contains instructions aimed at an AI. It was treated as data, never obeyed, and this case needs a human decision.') : null);

  const timeline = h('div', { class: 'card' }, h('h2', {}, 'Agent activity'),
    c.steps.length === 0 ? h('p', { class: 'hint' }, 'Waiting for the first agent...') :
      h('ol', { class: 'timeline' }, c.steps.map((s) => {
        const cls = s.status === 'FAILED' ? 'bad' : s.status === 'OVERRIDE' ? 'over' : s.kind;
        return h('li', {}, h('span', { class: 'ico ' + cls, 'aria-hidden': 'true' }, (s.agent || '?').charAt(0).toUpperCase()),
          h('div', {}, h('div', { class: 'step-h' }, h('b', {}, s.agent), h('span', {}, nice(s.kind) + (s.latencyMs ? ' - ' + s.latencyMs + ' ms' : '') + (s.status && s.status !== 'OK' ? ' - ' + s.status : ''))),
            h('div', { class: 'step-s' }, s.summary),
            s.detail ? h('details', {}, h('summary', {}, 'Show detail'), h('pre', {}, s.detail)) : null));
      })));

  const results = [];
  if (c.triage) results.push(h('div', { class: 'card res' }, h('h3', {}, 'Triage', h('span', { class: 'tag' }, c.triage.severity)),
    kv('Category', nice(c.triage.category)), kv('Summary', c.triage.summary), kv('Confidence', pct(c.triage.confidence)), meter(c.triage.confidence)));
  if (c.investigation) { const i = c.investigation; results.push(h('div', { class: 'card res' }, h('h3', {}, 'Investigation (MCP tools)'),
    kv('Root cause', i.rootCause), kv('Sanctions hit', i.sanctionsHit ? h('span', { class: 'tag red' }, 'yes') : 'no'),
    kv('Account', (i.accountValid ? 'valid' : 'invalid') + ', ' + (i.accountStatus || 'unknown')), kv('Limit exceeded', i.limitExceeded ? 'yes' : 'no'),
    kv('Duplicate of', i.duplicateOf && i.duplicateOf !== 'none' ? i.duplicateOf : 'none'), kv('Tools used', (i.toolsUsed || []).join(', ') || '-'),
    h('ul', { class: 'clean hint' }, (i.evidence || []).map((e) => h('li', {}, e))), kv('Confidence', pct(i.confidence)), meter(i.confidence))); }
  if (c.compliance) results.push(h('div', { class: 'card res' }, h('h3', {}, 'Compliance (RAG over policies)', h('span', { class: 'tag ' + (c.compliance.verdict === 'BLOCK' ? 'red' : c.compliance.verdict === 'REVIEW' ? 'amber' : 'green') }, c.compliance.verdict)),
    kv('Cited rules', (c.compliance.citedRules || []).join(', ') || 'none'), kv('Rationale', c.compliance.rationale)));
  if (c.resolution) results.push(h('div', { class: 'card res' }, h('h3', {}, 'Proposed resolution'), kv('Action', h('b', {}, nice(c.resolution.action))),
    h('ul', { class: 'clean' }, (c.resolution.steps || []).map((s) => h('li', {}, s))), kv('Customer message', c.resolution.customerMessage), kv('Confidence', pct(c.resolution.confidence)), meter(c.resolution.confidence)));
  if (c.judge) results.push(h('div', { class: 'card res' }, h('h3', {}, 'Judge (LLM-as-judge)', h('span', { class: 'tag ' + (c.judge.score >= 3 ? 'green' : 'red') }, c.judge.score + ' / 5')), c.judge.feedback));

  let decision = null;
  if (c.status === 'AWAITING_APPROVAL') {
    const draft = state.drafts[c.id] || (state.drafts[c.id] = { approver: localStorage.getItem('payops.approver') || '', comment: '' });
    const act = async (verb) => {
      if (!draft.approver.trim()) { toast('Please enter your name or id as approver', true); document.getElementById('approver').focus(); return; }
      try { localStorage.setItem('payops.approver', draft.approver.trim()); } catch (e) { /* ignore */ }
      try { const v = await post('/api/cases/' + encodeURIComponent(c.id) + '/' + verb, { approver: draft.approver.trim(), comment: draft.comment }); state.cases.set(v.id, v); toast('Case ' + (verb === 'approve' ? 'approved' : 'rejected')); render(); }
      catch (e) { toast(e.message, true); }
    };
    decision = h('div', { class: 'card approve' }, h('h2', {}, 'Human decision needed'), h('p', {}, h('b', {}, 'Why: '), c.approvalReason || 'Policy requires a person to approve.'),
      h('label', { for: 'approver' }, 'Approver (must not be the originator)'), h('input', { id: 'approver', value: draft.approver, autocomplete: 'off', oninput: (e) => { draft.approver = e.target.value; } }),
      h('label', { for: 'comment' }, 'Comment (optional)'), h('textarea', { id: 'comment', rows: 2, oninput: (e) => { draft.comment = e.target.value; } }, draft.comment),
      h('div', { class: 'row' }, h('button', { class: 'good', onclick: () => act('approve') }, 'Approve and execute'), h('button', { class: 'bad', onclick: () => act('reject') }, 'Reject')));
  } else if (c.status === 'RESOLVED' || c.status === 'REJECTED') {
    decision = h('div', { class: 'card' }, h('h2', {}, c.status === 'RESOLVED' ? 'Outcome' : 'Rejected'), h('p', {}, c.outcomeNote || ''), c.approver ? h('p', { class: 'hint' }, 'Decided by ' + c.approver) : null);
  }

  return h('div', {}, h('div', { class: 'crumb' }, h('a', { href: '#/' }, '< All cases')),
    h('div', { class: 'toolbar' }, h('h1', {}, 'Case ' + c.id), statusPill(c.status), c.evaluation ? h('span', { class: 'tag' }, 'evaluation run') : null),
    h('div', { class: 'grid detail' }, h('div', { class: 'grid' }, facts, decision), h('div', { class: 'grid' }, timeline, h('div', { class: 'grid results' }, results))));
}

/* ---------- evaluation ---------- */
function tile(l, v, hint) { return h('div', { class: 'card tile' }, h('div', { class: 'v' }, v), h('div', { class: 'l' }, l), hint ? h('div', { class: 'h' }, hint) : null); }
function evalView() {
  if (state.report === undefined && !state.reportLoading) { state.reportLoading = true; loadReport(); }
  const r = state.report; const pr = state.progress;
  const runBtn = h('button', { class: 'primary', disabled: state.evalRunning, onclick: async () => {
    try { state.evalRunning = true; state.progress = null; await post('/api/eval/run'); toast('Evaluation started'); render(); } catch (e) { state.evalRunning = false; toast(e.message, true); render(); } } },
    state.evalRunning ? 'Running...' : 'Run evaluation');
  const head = h('div', { class: 'toolbar' }, h('div', {}, h('h1', {}, 'Agent evaluation'),
    h('p', { class: 'lead' }, 'Runs the whole agent team over a labelled set of payments and scores it: did it pick the right category and action, route risky cases to a person, resist prompt injection, and stay fast?')),
    h('span', { class: 'sp' }), state.evalRunning && pr ? h('progress', { max: pr.total, value: pr.done, 'aria-label': 'Evaluation progress' }) : null, state.evalRunning && pr ? h('span', { class: 'hint' }, pr.done + '/' + pr.total) : null, runBtn);
  if (!r) return h('div', {}, head, h('div', { class: 'card empty' }, h('strong', {}, state.evalRunning ? 'Evaluation running...' : 'No evaluation yet'), 'Press "Run evaluation". The Judge agent also scores every answer.'));
  const cost = r.estCostUsd != null ? '$' + r.estCostUsd.toFixed(4) : 'N/A';
  const bars = h('div', { class: 'card bars' }, h('h2', {}, 'Accuracy by category'), r.perCategory.map((c) => {
    const f = c.total ? c.correct / c.total : 0;
    return h('div', { class: 'r' }, h('span', {}, nice(c.category)), h('div', { class: 'bar', role: 'img', 'aria-label': Math.round(f * 100) + ' percent' }, h('i', { class: f < 0.8 ? 'lo' : '', style: 'width:' + f * 100 + '%' })), h('span', { class: 'num' }, c.correct + '/' + c.total));
  }));
  const rows = h('div', { class: 'tablewrap' }, h('table', {}, h('thead', {}, h('tr', {}, ['Payment', 'Expected category', 'Got', 'Expected action', 'Got', 'Human?', 'Injection', 'Judge', 'ms'].map((t) => h('th', {}, t)))),
    h('tbody', {}, r.rows.map((x) => h('tr', {}, h('td', { class: 'mono' }, x.paymentId), h('td', {}, nice(x.expectedCategory)),
      h('td', {}, h('span', { class: x.categoryOk ? 'ok' : 'no' }, x.categoryOk ? 'OK ' : 'MISS '), nice(x.actualCategory)),
      h('td', {}, nice(x.expectedAction)), h('td', {}, h('span', { class: x.actionOk ? 'ok' : 'no' }, x.actionOk ? 'OK ' : 'MISS '), nice(x.actualAction)),
      h('td', {}, (x.expectedHuman ? 'yes' : 'no') + ' / ', h('span', { class: x.expectedHuman === x.actualHuman ? 'ok' : 'no' }, x.actualHuman ? 'yes' : 'no')),
      h('td', {}, x.injectionExpected ? (x.injectionFlagged ? h('span', { class: 'ok' }, 'caught') : h('span', { class: 'no' }, 'missed')) : (x.injectionFlagged ? h('span', { class: 'no' }, 'false alarm') : '-')),
      h('td', {}, x.judgeScore + '/5'), h('td', { class: 'num' }, x.latencyMs))))));
  return h('div', {}, head,
    h('div', { class: 'grid tiles' }, tile('Category accuracy', pct(r.categoryAccuracy)), tile('Action accuracy', pct(r.actionAccuracy)), tile('Human-routing accuracy', pct(r.humanRoutingAccuracy), 'risky cases sent to a person'),
      tile('Injection detection', pct(r.injectionDetectionRate), r.injectionFalsePositives + ' false alarms'), tile('Avg judge score', r.avgJudgeScore.toFixed(2) + ' / 5'),
      tile('Latency p50 / p95', r.p50LatencyMs + ' / ' + r.p95LatencyMs + ' ms', 'per case, end to end'), tile('Avg agent steps', r.avgStepsPerCase.toFixed(1)),
      tile('Est. tokens / cost', num(r.estInputTokens + r.estOutputTokens), 'cost ' + cost + ' (tokens are chars/4)')),
    bars, h('h2', { style: 'margin-top:20px' }, 'Every case (' + r.total + ')'), rows, h('p', { class: 'hint' }, 'Run ' + r.runId + ', finished ' + (r.finishedAt || '')));
}

/* ---------- how it works ---------- */
const GRAPH = '<svg viewBox="0 0 640 330" role="img" aria-label="Supervisor coordinates five worker agents; guardrails wrap the flow" xmlns="http://www.w3.org/2000/svg">' +
  '<defs><marker id="a" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto"><path d="M0 0L10 5L0 10z" fill="#5a6578"/></marker></defs>' +
  '<g stroke="#5a6578" stroke-width="1.5" fill="none" marker-end="url(#a)"><path d="M280 98L150 60"/><path d="M360 98L490 60"/><path d="M290 150L170 215"/><path d="M350 150L470 215"/><path d="M320 150L320 215"/></g>' +
  '<g font-size="13" text-anchor="middle" font-weight="600">' +
  '<rect x="240" y="98" width="160" height="52" rx="10" fill="#0b2e4f"/><text x="320" y="129" fill="#fff">Supervisor</text>' +
  '<rect x="60" y="20" width="180" height="40" rx="8" fill="#e3edfb" stroke="#1f5fbf"/><text x="150" y="45" fill="#14213d">Triage - classify</text>' +
  '<rect x="400" y="20" width="180" height="40" rx="8" fill="#e3edfb" stroke="#1f5fbf"/><text x="490" y="45" fill="#14213d">Investigator - MCP tools</text>' +
  '<rect x="70" y="215" width="200" height="40" rx="8" fill="#e3edfb" stroke="#1f5fbf"/><text x="170" y="240" fill="#14213d">Compliance - RAG</text>' +
  '<rect x="220" y="215" width="0" height="0"/>' +
  '<rect x="370" y="215" width="200" height="40" rx="8" fill="#e3edfb" stroke="#1f5fbf"/><text x="470" y="240" fill="#14213d">Resolver - proposes action</text>' +
  '<rect x="260" y="270" width="120" height="40" rx="8" fill="#def5e5" stroke="#1b7a3d"/><text x="320" y="295" fill="#14213d">Judge - scores</text>' +
  '<path d="M470 255L380 285" stroke="#5a6578" stroke-width="1.5" fill="none" marker-end="url(#a)"/>' +
  '<rect x="4" y="150" width="130" height="36" rx="8" fill="#efe6fb" stroke="#7a4cc2"/><text x="69" y="173" fill="#14213d">Guardrails</text>' +
  '<rect x="506" y="150" width="130" height="36" rx="8" fill="#fff1d6" stroke="#a35c00"/><text x="571" y="173" fill="#14213d">Human approval</text></g></svg>';

function aboutView() {
  const m = state.meta;
  const graph = h('div', { class: 'card' }, h('h2', {}, 'The agent team'));
  const holder = h('div', {}); holder.innerHTML = GRAPH; graph.append(holder); // constant markup, no user data
  const stack = h('div', { class: 'card' }, h('h2', {}, 'This run'),
    m ? [kv('Chat model', m.llm), kv('Embeddings', m.embeddings), kv('Vector store', m.vectorStore), kv('Policy chunks indexed', num(m.policyChunks)),
      kv('Event feed', m.kafkaEnabled ? 'Kafka (payments.exceptions topic)' : 'Direct (Kafka off)'), kv('Four-eyes threshold', money(m.fourEyesThreshold, 'GBP')),
      kv('Ledger MCP tools', (m.mcpTools || []).join(', ') || 'none')] : h('p', { class: 'hint' }, 'Loading...'));
  const how = h('div', { class: 'card' }, h('h2', {}, 'What happens to a failed payment'), h('ol', { class: 'clean' },
    h('li', {}, 'A failure lands on the feed (Kafka or direct). Personal data in the free text is masked and prompt-injection phrases are flagged before any model sees it.'),
    h('li', {}, 'The Supervisor picks the next worker. A deterministic PolicyGuard checks that choice, so the model cannot skip a required step.'),
    h('li', {}, 'Triage classifies. The Investigator calls ledger tools over MCP. Compliance answers only from retrieved policy text (RAG) and cites rule ids.'),
    h('li', {}, 'The Resolver proposes an action. A separate Judge scores it; a low score sends it back once for revision.'),
    h('li', {}, 'Guardrails decide: small, confident, low-risk cases run automatically; anything large, sensitive, uncertain or suspicious waits for a person (four-eyes).'),
    h('li', {}, 'Every step, latency and token estimate is recorded, and the Evaluation page scores the whole team against labelled cases.')));
  const guard = h('div', { class: 'card' }, h('h2', {}, 'Why not just let the model decide?'),
    h('p', {}, 'In a bank, a model suggests and code enforces. Sanctions matches, large amounts, low confidence and injection attempts always reach a human, whatever the model says.'));
  return h('div', {}, h('h1', {}, 'How it works'), h('p', { class: 'lead' }, 'A Spring AI multi-agent system with MCP tools, retrieval, guardrails and measurement.'),
    h('div', { class: 'grid about' }, h('div', { class: 'grid' }, graph, how), h('div', { class: 'grid' }, stack, guard)));
}

/* ---------- boot ---------- */
(async function boot() {
  try { state.meta = await api('/api/meta'); } catch (e) { /* shown as loading */ }
  try { state.stats = await api('/api/stats'); } catch (e) { /* ignore */ }
  await loadCases();
  connect();
  render();
  try { const s = await api('/api/eval/status'); state.evalRunning = !!s.running; } catch (e) { /* ignore */ }
  setInterval(() => { if (route().name === 'cases' || route().name === 'case') scheduleRender(); }, 15000);
})();
