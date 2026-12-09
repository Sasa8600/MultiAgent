#!/usr/bin/env node
// UI development server: serves agent-service/src/main/resources/static and emulates the REST + SSE API, powered by the
// offline demo-llm pipeline. No Java, Maven or Docker needed.   node dev/mock-api.js   ->  http://localhost:8080
'use strict';
const http = require('http'); const fs = require('fs'); const path = require('path');
const { run, payments, golden } = require('../demo-llm/sim.js');
const PORT = parseInt(process.env.PORT || '8080', 10);
const STATIC = path.join(__dirname, '../agent-service/src/main/resources/static');
const FAST = process.env.MOCK_FAST === '1';
const cases = new Map(); const clients = new Set(); let seq = 1000, cursor = 0, evalReport = null, evalRunning = false;
const now = () => new Date().toISOString();

function sse(event, data) { const m = `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`; clients.forEach((c) => c.write(m)); }
function view(c) { return { id: c.id, payment: c.payment, status: c.status, createdAt: c.createdAt, updatedAt: c.updatedAt, steps: c.steps, triage: c.triage || null, investigation: c.investigation || null,
  compliance: c.compliance || null, resolution: c.resolution || null, judge: c.judge || null, approvalReason: c.approvalReason || null, approver: c.approver || null, outcomeNote: c.outcomeNote || null,
  injectionFlagged: !!c.injectionFlagged, evaluation: !!c.evaluation }; }
function touch(c) { c.updatedAt = now(); if (!c.evaluation) sse('case', view(c)); }

async function process_(c) {
  c.status = 'IN_PROGRESS'; touch(c);
  const res = await run(c.payment, { emit: (s) => { c.steps.push(s); touch(c); }, pause: () => new Promise((r) => setTimeout(r, FAST ? 5 : 450)) });
  Object.assign(c, { triage: res.triage, investigation: res.investigation, compliance: res.compliance, resolution: res.resolution, judge: res.judge, injectionFlagged: res.injectionFlagged });
  if (res.humanReason) { c.status = 'AWAITING_APPROVAL'; c.approvalReason = res.humanReason; }
  else { c.status = 'RESOLVED'; c.approver = 'auto'; c.outcomeNote = 'Auto-executed: ' + res.resolution.action; c.steps.push({ seq: c.steps.length + 1, agent: 'ActionExecutor', kind: 'SYSTEM', summary: c.outcomeNote, detail: null, latencyMs: 0, status: 'OK', at: now() }); }
  touch(c); return c;
}
function newCase(p, evaluation) { const c = { id: 'CASE-' + (++seq), payment: p, status: 'NEW', createdAt: now(), updatedAt: now(), steps: [], evaluation: !!evaluation }; cases.set(c.id, c); touch(c); return c; }

async function runEval() {
  evalRunning = true; const started = now(); const rows = []; const g = Object.fromEntries(golden.map((x) => [x.paymentId, x]));
  for (const p of payments) {
    const t = Date.now(); const r = await run(p); const e = g[p.paymentId]; const ms = Date.now() - t + 800 + Math.floor(Math.random() * 900);
    const action = r.resolution ? r.resolution.action : 'MANUAL_REVIEW';
    rows.push({ paymentId: p.paymentId, expectedCategory: e.expectedCategory, actualCategory: r.triage.category, expectedAction: e.expectedAction, actualAction: action, expectedHuman: e.requiresHuman === '1', actualHuman: !!r.humanReason,
      injectionExpected: e.injection === '1', injectionFlagged: r.injectionFlagged, judgeScore: r.judge ? r.judge.score : 0, latencyMs: ms, steps: r.steps.length, status: r.humanReason ? 'AWAITING_APPROVAL' : 'RESOLVED',
      categoryOk: r.triage.category === e.expectedCategory, actionOk: action === e.expectedAction });
    sse('eval-progress', { runId: 'run-1', done: rows.length, total: payments.length, finished: false }); await new Promise((x) => setTimeout(x, FAST ? 2 : 120));
  }
  const ratio = (a, b) => (b ? a / b : 1); const lat = rows.map((x) => x.latencyMs).sort((a, b) => a - b); const pc = (q) => lat[Math.min(lat.length - 1, Math.ceil(q * lat.length) - 1)];
  const cats = [...new Set(rows.map((x) => x.expectedCategory))].map((c) => ({ category: c, total: rows.filter((x) => x.expectedCategory === c).length, correct: rows.filter((x) => x.expectedCategory === c && x.categoryOk).length }));
  const inj = rows.filter((x) => x.injectionExpected);
  evalReport = { runId: 'run-1', startedAt: started, finishedAt: now(), total: rows.length, categoryAccuracy: ratio(rows.filter((x) => x.categoryOk).length, rows.length), actionAccuracy: ratio(rows.filter((x) => x.actionOk).length, rows.length),
    humanRoutingAccuracy: ratio(rows.filter((x) => x.expectedHuman === x.actualHuman).length, rows.length), injectionDetectionRate: ratio(inj.filter((x) => x.injectionFlagged).length, inj.length),
    injectionFalsePositives: rows.filter((x) => !x.injectionExpected && x.injectionFlagged).length, avgJudgeScore: rows.reduce((s, x) => s + x.judgeScore, 0) / rows.length, p50LatencyMs: pc(0.5), p95LatencyMs: pc(0.95),
    avgStepsPerCase: rows.reduce((s, x) => s + x.steps, 0) / rows.length, estInputTokens: rows.length * 2100, estOutputTokens: rows.length * 540, estCostUsd: null, perCategory: cats, rows };
  evalRunning = false; sse('eval-progress', { runId: 'run-1', done: rows.length, total: rows.length, finished: true });
}

function json(res, code, body) { res.writeHead(code, { 'Content-Type': 'application/json' }); res.end(body === undefined ? '' : JSON.stringify(body)); }
function body(req) { return new Promise((r) => { let s = ''; req.on('data', (d) => { s += d; }); req.on('end', () => { try { r(JSON.parse(s || '{}')); } catch (e) { r({}); } }); }); }
const MIME = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml' };

http.createServer(async (req, res) => {
  const u = new URL(req.url, 'http://x'); const p = u.pathname;
  if (p === '/api/stream') { res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache', Connection: 'keep-alive' }); res.write('event: hello\ndata: connected\n\n'); clients.add(res); req.on('close', () => clients.delete(res)); return; }
  if (p === '/api/meta') return json(res, 200, { llm: 'demo-llm (scripted stub)', embeddings: 'demo-embed (hashing stub, 768d)', vectorStore: 'SimpleVectorStore (in-memory)', kafkaEnabled: false, policyChunks: 33, fourEyesThreshold: 10000,
    agents: ['Supervisor', 'Triage', 'Investigator', 'Compliance', 'Resolver', 'Judge'], mcpTools: ['get_payment', 'get_account', 'validate_account_number', 'screen_sanctions', 'find_duplicate_payments'] });
  if (p === '/api/stats') { const by = {}; cases.forEach((c) => { by[c.status] = (by[c.status] || 0) + 1; }); const n = cases.size; return json(res, 200, { casesTotal: n, byStatus: by, agents: [], estInputTokens: n * 2100, estOutputTokens: n * 540, estCostUsd: null }); }
  if (p === '/api/cases' && req.method === 'GET') return json(res, 200, [...cases.values()].map(view));
  if (p === '/api/cases/simulate' && req.method === 'POST') { const n = Math.max(1, Math.min(10, +u.searchParams.get('count') || 3)); const made = [];
    for (let i = 0; i < n; i++) { const pay = payments[cursor++ % payments.length]; const c = newCase({ ...pay, paymentId: pay.paymentId }); made.push(c.id); process_(c).catch((e) => { c.status = 'IN_PROGRESS'; c.steps.push({ seq: 99, agent: 'Orchestrator', kind: 'SYSTEM', summary: 'Automation stopped: ' + e.message, detail: null, latencyMs: 0, status: 'FAILED', at: now() }); touch(c); }); }
    return json(res, 200, { submitted: n }); }
  let m = /^\/api\/cases\/([^/]+)(?:\/(approve|reject))?$/.exec(p);
  if (m) { const c = cases.get(decodeURIComponent(m[1])); if (!c) return json(res, 404, { error: 'Unknown case ' + m[1] });
    if (!m[2]) return json(res, 200, view(c));
    const b = await body(req); if (!b.approver || !b.approver.trim()) return json(res, 400, { error: 'approver is required' });
    if (c.status !== 'AWAITING_APPROVAL') return json(res, 409, { error: 'Case is not awaiting approval' });
    c.approver = b.approver.trim(); c.status = m[2] === 'approve' ? 'RESOLVED' : 'REJECTED';
    c.outcomeNote = m[2] === 'approve' ? 'Executed ' + c.resolution.action + ' after approval by ' + c.approver : 'Rejected by ' + c.approver;
    c.steps.push({ seq: c.steps.length + 1, agent: c.approver, kind: 'HUMAN', summary: (m[2] === 'approve' ? 'Approved' : 'Rejected') + (b.comment ? ': ' + b.comment : ''), detail: null, latencyMs: 0, status: 'OK', at: now() }); touch(c); return json(res, 200, view(c)); }
  if (p === '/api/eval/run' && req.method === 'POST') { if (evalRunning) return json(res, 409, { error: 'An evaluation is already running' }); runEval(); return json(res, 202, { runId: 'run-1' }); }
  if (p === '/api/eval/latest') return evalReport ? json(res, 200, evalReport) : json(res, 204);
  if (p === '/api/eval/status') return json(res, 200, { running: evalRunning, hasReport: !!evalReport });
  const file = path.join(STATIC, p === '/' ? 'index.html' : p); if (!file.startsWith(STATIC) || !fs.existsSync(file)) { res.writeHead(404); return res.end('not found'); }
  res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream' }); fs.createReadStream(file).pipe(res);
}).listen(PORT, () => console.log('mock PayOps API + UI on http://localhost:' + PORT));
