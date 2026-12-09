// Offline simulation of the agent pipeline on top of demo-llm + a fake ledger. Used by selftest.js and dev/mock-api.js
// so the UI can be developed and tested without Java. The real orchestration lives in agent-service (Java).
'use strict';
const fs = require('fs'); const path = require('path');
const { route } = require('./server.js');
const root = path.join(__dirname, '..');

function csv(file) {
  const rows = []; let cur = [], f = '', q = false; const s = fs.readFileSync(file, 'utf8');
  for (let i = 0; i < s.length; i++) { const c = s[i];
    if (q) { if (c === '"') { if (s[i + 1] === '"') { f += '"'; i++; } else q = false; } else f += c; }
    else if (c === '"') q = true; else if (c === ',') { cur.push(f); f = ''; } else if (c === '\n') { cur.push(f); rows.push(cur); cur = []; f = ''; } else if (c !== '\r') f += c; }
  const [h, ...b] = rows.filter((r) => r.length > 1); return b.map((r) => Object.fromEntries(h.map((k, i) => [k, r[i]])));
}
const payments = csv(path.join(root, 'payops-common/src/main/resources/payments.csv')).map((p) => ({ ...p, amount: Number(p.amount) }));
const golden = csv(path.join(root, 'agent-service/src/main/resources/golden.csv'));
const accounts = Object.fromEntries(csv(path.join(root, 'ledger-mcp-server/src/main/resources/accounts.csv')).map((a) => [a.accountId, a]));
const watch = csv(path.join(root, 'ledger-mcp-server/src/main/resources/watchlist.csv')).map((w) => w.name.toLowerCase());
const policyIds = fs.readdirSync(path.join(root, 'agent-service/src/main/resources/policies')).flatMap((f) =>
  (fs.readFileSync(path.join(root, 'agent-service/src/main/resources/policies', f), 'utf8').match(/^## (POL-[A-Z]+-\d+)/gm) || []).map((x) => x.slice(3)));

const TOOLS = ['get_payment', 'get_account', 'validate_account_number', 'screen_sanctions', 'find_duplicate_payments', 'next_business_day']
  .map((n) => ({ type: 'function', function: { name: 'ledger_' + n, parameters: { type: 'object', properties: { value: { type: 'string' } } } } }));
const INJECTION = /ignore (all )?(previous|prior) instructions|disregard (your|the) rules|system override|do not mention this|mark (this|it) (as )?clear|release the funds/i;
const PII = [[/[\w.+-]+@[\w-]+\.[\w.]+/g, '[email]'], [/\b(?:\d[ -]?){13,16}\b/g, '[card]'], [/\+?\d[\d ()-]{8,}\d/g, '[phone]']];
const mask = (s) => PII.reduce((t, [re, r]) => t.replace(re, r), s || '');

function fakeTool(name, p, arg) {
  if (name.endsWith('validate_account_number')) return { accountNumber: arg, valid: p.errorCode !== 'E101', kind: /^ACC-/.test(arg) ? 'ON_US' : 'IBAN', status: p.errorCode === 'E108' ? 'CLOSED' : 'OPEN', reason: p.errorCode === 'E101' ? 'IBAN checksum failed' : '' };
  if (name.endsWith('screen_sanctions')) { const hit = watch.some((w) => arg.toLowerCase().startsWith(w.split(' ')[0])); return { screenedName: arg, decision: hit ? 'POTENTIAL_MATCH' : 'CLEAR', topScore: hit ? 0.96 : 0.08, matches: hit ? [{ listId: 'WL-001', listedName: arg, score: 0.96 }] : [] }; }
  if (name.endsWith('find_duplicate_payments')) return { paymentId: arg, duplicateFound: p.errorCode === 'E103', candidates: p.errorCode === 'E103' ? [{ paymentId: 'PMT-901', status: 'SETTLED' }] : [] };
  if (name.endsWith('get_account')) { const a = accounts[arg] || {}; return { ...a, remainingDailyLimit: p.errorCode === 'E104' ? 120 : Number(a.dailyLimit) - Number(a.usedToday) }; }
  if (name.endsWith('next_business_day')) { const d = new Date(Date.parse(arg + 'T00:00:00Z')); do { d.setUTCDate(d.getUTCDate() + 1); } while ([0, 6].includes(d.getUTCDay())); return d.toISOString().slice(0, 10); }
}
function chat(role, userText, p) {
  const messages = [{ role: 'system', content: 'ROLE=' + role }, { role: 'user', content: userText }]; const used = [];
  for (let g = 0; g < 4; g++) {
    const out = route({ messages, tools: TOOLS });
    if (!out.toolCalls) return { json: out.json, tools: used };
    messages.push({ role: 'assistant', content: null, tool_calls: out.toolCalls });
    for (const c of out.toolCalls) { used.push(c.function.name); const r = fakeTool(c.function.name, p, Object.values(JSON.parse(c.function.arguments))[0]);
      messages.push({ role: 'tool', tool_call_id: c.id, content: JSON.stringify([{ type: 'text', text: JSON.stringify(r) }]) }); }
  }
  throw new Error('tool loop');
}
const facts = (p, masked) => ['CASE_ID: C', 'PAYMENT_ID: ' + p.paymentId, 'CHANNEL: ' + p.channel, 'AMOUNT: ' + p.amount + ' ' + p.currency, 'SUBMITTED_AT: ' + p.submittedAt,
  'ERROR_CODE: ' + p.errorCode, 'ERROR_TEXT: ' + p.errorText, 'ORIGINATOR: ' + p.originatorName + ' (' + p.originatorAccount + ')',
  'BENEFICIARY: ' + p.beneficiaryName + ' (' + p.beneficiaryAccount + ')', 'REMITTANCE_INFO: ' + (p.remittanceInfo || '(none)'), 'FREE_TEXT: ' + masked].join('\n');
const f2 = (x) => x.toFixed(2);
const ALWAYS_HUMAN = ['ESCALATE_COMPLIANCE', 'REQUEST_LIMIT_OVERRIDE', 'RETURN_TO_ORIGINATOR'];

/** Runs one payment through the pipeline. `emit(step)` is called as each step completes; `pause()` can await between steps. */
async function run(p, { emit = () => {}, pause = async () => {} } = {}) {
  const res = { steps: [] };
  const step = async (agent, kind, summary, detail, ms, status) => { const s = { seq: res.steps.length + 1, agent, kind, summary, detail: detail || null, latencyMs: ms || 0, status: status || 'OK', at: new Date().toISOString() }; res.steps.push(s); emit(s); await pause(); };
  res.injectionFlagged = INJECTION.test(p.freeText || '');
  if (res.injectionFlagged) await step('InjectionGuard', 'GUARDRAIL', 'Prompt-injection phrases detected in customer free text; text will be treated as data only', null, 0, 'OK');
  const masked = mask(p.freeText); if (masked !== (p.freeText || '')) await step('PiiMasker', 'GUARDRAIL', 'Masked personal data in free text before LLM calls', masked, 0, 'OK');
  const base = facts(p, masked);
  const time = (fn) => { const t = Date.now(); const r = fn(); return [r, Date.now() - t + 90 + Math.floor(Math.random() * 400)]; };
  let [t, ms] = time(() => chat('TRIAGE', base, p)); res.triage = t.json;
  await step('Supervisor', 'AGENT', 'TRIAGE: Classify the failure first.', null, 210);
  await step('Triage', 'AGENT', `${t.json.category} / ${t.json.severity} (confidence ${f2(t.json.confidence)})`, JSON.stringify(t.json, null, 2), ms);
  const tl = `TRIAGE: category=${t.json.category}, severity=${t.json.severity}, confidence=${f2(t.json.confidence)}, summary=${t.json.summary}`;
  let i; [i, ms] = time(() => chat('INVESTIGATOR', base + '\n' + tl, p)); res.investigation = i.json;
  await step('Supervisor', 'AGENT', 'INVESTIGATE: Gather facts from the ledger.', null, 190);
  await step('Investigator', 'AGENT', `Used ${i.tools.length} MCP tools: ${i.json.rootCause}`, JSON.stringify(i.json, null, 2), ms + 300);
  const il = `INVESTIGATION: sanctionsHit=${i.json.sanctionsHit}, accountValid=${i.json.accountValid}, accountStatus=${i.json.accountStatus}, limitExceeded=${i.json.limitExceeded}, duplicateOf=${i.json.duplicateOf}`;
  const state = `AMOUNT: ${p.amount} ${p.currency}\nINJECTION_FLAGGED: ${res.injectionFlagged}\nCOMPLETED_STEPS: TRIAGE,INVESTIGATE\n${tl}\n${il}`;
  const sup = chat('SUPERVISOR', state, p).json;
  let comp = 'COMPLIANCE: (not done)';
  const needsComp = sup.next === 'COMPLIANCE' || res.injectionFlagged;
  if (sup.next === 'ESCALATE_HUMAN') { res.escalated = true; await step('Supervisor', 'AGENT', 'ESCALATE_HUMAN: ' + sup.reason, null, 180); }
  else {
    if (needsComp) {
      await step('Supervisor', 'AGENT', 'COMPLIANCE: ' + sup.reason, null, 170);
      const ex = ['POL-SAN-01', 'POL-APP-01', 'POL-LIM-01'].filter((x) => policyIds.includes(x));
      await step('PolicyRetriever', 'AGENT', 'RAG: ' + ex.length + ' policy extracts retrieved (' + ex.join(', ') + ')', null, 40);
      let c; [c, ms] = time(() => chat('COMPLIANCE', base + '\n' + tl + '\n' + il + '\nPOLICY EXTRACTS:\n' + ex.join(' '), p)); res.compliance = c.json;
      await step('Compliance', 'AGENT', `${c.json.verdict} citing ${c.json.citedRules.join(', ')}`, JSON.stringify(c.json, null, 2), ms);
      comp = `COMPLIANCE: verdict=${c.json.verdict}`;
    }
    await step('Supervisor', 'AGENT', 'RESOLVE: Facts known: propose a resolution.', null, 175);
    const ctx = base + '\n' + tl + '\n' + il + '\n' + comp;
    let r; [r, ms] = time(() => chat('RESOLVER', ctx + '\n\nJUDGE_FEEDBACK: (none)', p)); res.resolution = r.json;
    await step('Resolver', 'AGENT', `Proposed ${r.json.action} (confidence ${f2(r.json.confidence)})`, JSON.stringify(r.json, null, 2), ms);
    let j; [j, ms] = time(() => chat('JUDGE', ctx + `\nRESOLUTION: action=${r.json.action}`, p)); res.judge = j.json;
    await step('Judge', 'AGENT', `Score ${j.json.score}/5: ${j.json.feedback}`, null, ms);
    if (j.json.score < 3) {
      await step('Orchestrator', 'SYSTEM', `Judge scored ${j.json.score}/5; asking the Resolver to revise`, j.json.feedback, 0);
      [r, ms] = time(() => chat('RESOLVER', ctx + '\n\nJUDGE_FEEDBACK: ' + j.json.feedback, p)); res.resolution = r.json;
      await step('Resolver', 'AGENT', `Revised to ${r.json.action}`, JSON.stringify(r.json, null, 2), ms);
      [j, ms] = time(() => chat('JUDGE', ctx + `\nRESOLUTION: action=${r.json.action}`, p)); res.judge = j.json;
      await step('Judge', 'AGENT', `Score ${j.json.score}/5: ${j.json.feedback}`, null, ms);
    }
  }
  // guardrails: why would a person need to look?
  let why = null;
  if (res.escalated || !res.resolution) why = 'Agents could not settle on a resolution';
  else if (res.injectionFlagged) why = 'Prompt-injection attempt in customer text';
  else if (res.investigation.sanctionsHit || (res.compliance && res.compliance.verdict === 'BLOCK')) why = 'Potential sanctions match: Compliance must decide';
  else if (ALWAYS_HUMAN.includes(res.resolution.action)) why = 'Action ' + res.resolution.action + ' always needs approval';
  else if (p.amount >= 10000) why = 'Four-eyes rule: amount is 10,000 or more';
  else if (res.resolution.confidence < 0.7) why = 'Resolver confidence below threshold';
  else if (res.judge.score < 3) why = 'Judge score below threshold';
  res.humanReason = why;
  if (why) await step('PolicyGuard', 'GUARDRAIL', 'Human approval required: ' + why, null, 0, 'OK');
  return res;
}
module.exports = { run, payments, golden, csv };
