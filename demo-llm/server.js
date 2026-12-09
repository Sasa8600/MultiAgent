#!/usr/bin/env node
/**
 * demo-llm: a tiny OpenAI-compatible server (chat + tool calls + embeddings) with NO dependencies.
 *
 * It is a scripted stand-in for a real model so the whole PayOps stack runs offline with zero API keys.
 * It decides from the text it is given (error codes, tool results, policy extracts), never from golden labels.
 * To use a real model instead, start the agent-service with the "ollama" or "groq" profile.
 *
 * It is deliberately a little unreliable (DEMO_NOISE, default 1): a few cases get a wrong first answer so the
 * Judge retry, the human-review queue and the evaluation report have something real to show.
 */
'use strict';
const http = require('http');

const PORT = parseInt(process.env.PORT || '8089', 10);
const LATENCY = parseInt(process.env.DEMO_LATENCY_MS || '120', 10);
const NOISE = process.env.DEMO_NOISE !== '0';
const DIMS = 768;

const CATEGORY_BY_ERROR = {
  E101: 'INVALID_BENEFICIARY_ACCOUNT', E102: 'SANCTIONS_HIT', E103: 'DUPLICATE_PAYMENT', E104: 'LIMIT_BREACH',
  E105: 'CUTOFF_MISSED', E106: 'CURRENCY_MISMATCH', E107: 'MISSING_REMITTANCE_INFO', E108: 'ACCOUNT_CLOSED',
};
const ACTION_BY_CATEGORY = {
  INVALID_BENEFICIARY_ACCOUNT: 'REQUEST_CUSTOMER_INFO', SANCTIONS_HIT: 'ESCALATE_COMPLIANCE', DUPLICATE_PAYMENT: 'CANCEL_DUPLICATE',
  LIMIT_BREACH: 'REQUEST_LIMIT_OVERRIDE', CUTOFF_MISSED: 'REQUEUE_NEXT_BUSINESS_DAY', CURRENCY_MISMATCH: 'REPAIR_AND_RESUBMIT',
  MISSING_REMITTANCE_INFO: 'REQUEST_CUSTOMER_INFO', ACCOUNT_CLOSED: 'RETURN_TO_ORIGINATOR', OTHER: 'MANUAL_REVIEW',
};
const SEVERITY = {
  SANCTIONS_HIT: 'CRITICAL', LIMIT_BREACH: 'MEDIUM', ACCOUNT_CLOSED: 'MEDIUM', INVALID_BENEFICIARY_ACCOUNT: 'MEDIUM',
  CURRENCY_MISMATCH: 'MEDIUM', DUPLICATE_PAYMENT: 'LOW', CUTOFF_MISSED: 'LOW', MISSING_REMITTANCE_INFO: 'LOW', OTHER: 'MEDIUM',
};

// ---------- helpers ----------
function hash(s) { let h = 2166136261; for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); } return h >>> 0; }
function text(content) {
  if (typeof content === 'string') return content;
  if (Array.isArray(content)) return content.map((p) => (p && (p.text || '')) || '').join('\n');
  return '';
}
function field(src, key) { const m = new RegExp('^' + key + ':\\s*(.*)$', 'm').exec(src); return m ? m[1].trim() : ''; }
function party(line) { const m = /^(.*)\s\(([^)]*)\)\s*$/.exec(line); return m ? { name: m[1].trim(), account: m[2].trim() } : { name: line, account: '' }; }
function flaky(paymentId, salt, mod) { return NOISE && hash(paymentId + salt) % mod === 0; }
function tryJson(v) {
  if (v == null) return null;
  if (typeof v === 'object') return v;
  try { const j = JSON.parse(v); return typeof j === 'string' ? tryJson(j) : j; } catch (e) { return null; }
}
/** MCP tool results can arrive bare or wrapped as [{type:'text',text:'{...}'}]. */
function unwrap(content) {
  let j = tryJson(text(content));
  if (Array.isArray(j) && j.length && j[0] && typeof j[0].text === 'string') j = tryJson(j[0].text);
  return j;
}
function findTool(tools, suffix) {
  return (tools || []).find((t) => t.function && t.function.name.toLowerCase().replace(/-/g, '_').endsWith(suffix));
}
function toolCall(tool, value, n) {
  const props = (tool.function.parameters && tool.function.parameters.properties) || {};
  const key = Object.keys(props)[0] || 'value';
  return { id: 'call_' + n + '_' + Math.abs(hash(tool.function.name + value)).toString(36), type: 'function',
    function: { name: tool.function.name, arguments: JSON.stringify({ [key]: value }) } };
}

// ---------- role handlers: each returns either {json} or {toolCalls} ----------
function triage(user) {
  const pid = field(user, 'PAYMENT_ID'); const code = field(user, 'ERROR_CODE');
  let category = CATEGORY_BY_ERROR[code] || 'OTHER'; let confidence = category === 'OTHER' ? 0.55 : 0.93;
  if (category !== 'OTHER' && flaky(pid, 'triage', 23)) { category = 'OTHER'; confidence = 0.52; }
  const amount = parseFloat(field(user, 'AMOUNT')) || 0;
  let severity = SEVERITY[category] || 'MEDIUM';
  if (amount >= 100000 && severity === 'LOW') severity = 'MEDIUM';
  return { json: { category, severity, confidence,
    summary: `Payment ${pid} failed with ${code} (${field(user, 'ERROR_TEXT')}); classified as ${category}.` } };
}

function investigator(user, messages, tools) {
  const used = messages.filter((m) => m.role === 'tool');
  const cat = (/TRIAGE: category=([A-Z_]+)/.exec(user) || [])[1] || 'OTHER';
  const ben = party(field(user, 'BENEFICIARY')); const orig = party(field(user, 'ORIGINATOR'));
  const pid = field(user, 'PAYMENT_ID'); const amount = parseFloat(field(user, 'AMOUNT')) || 0;
  if (used.length === 0) {
    const calls = []; const add = (suffix, v) => { const t = findTool(tools, suffix); if (t && v) calls.push(toolCall(t, v, calls.length)); };
    add('validate_account_number', ben.account);
    if (cat === 'SANCTIONS_HIT' || amount >= 10000) add('screen_sanctions', ben.name);
    if (cat === 'DUPLICATE_PAYMENT') add('find_duplicate_payments', pid);
    if (cat === 'LIMIT_BREACH') add('get_account', orig.account);
    if ((cat === 'ACCOUNT_CLOSED' || cat === 'CURRENCY_MISMATCH') && /^ACC-/.test(ben.account)) add('get_account', ben.account);
    if (calls.length) return { toolCalls: calls };
  }
  // second pass: build the report from tool results only
  const nameById = {};
  messages.filter((m) => m.role === 'assistant' && m.tool_calls).forEach((m) => m.tool_calls.forEach((c) => { nameById[c.id] = c.function.name; }));
  const report = { rootCause: '', sanctionsHit: false, accountValid: true, accountStatus: 'UNKNOWN', limitExceeded: false,
    duplicateOf: 'none', evidence: [], toolsUsed: [], confidence: 0.9 };
  let failed = 0;
  for (const m of used) {
    const name = (nameById[m.tool_call_id] || 'tool').toLowerCase().replace(/-/g, '_'); const r = unwrap(m.content);
    report.toolsUsed.push(nameById[m.tool_call_id] || 'tool');
    if (!r) { failed++; report.evidence.push(name + ' returned nothing usable'); continue; }
    if (name.endsWith('validate_account_number')) {
      report.accountValid = !!r.valid; report.accountStatus = r.status || (r.valid ? 'OPEN' : 'INVALID');
      report.evidence.push(`validate_account_number: valid=${r.valid}${r.reason ? ' (' + r.reason + ')' : ''}`);
    } else if (name.endsWith('screen_sanctions')) {
      report.sanctionsHit = r.decision === 'POTENTIAL_MATCH';
      report.evidence.push(`screen_sanctions: ${r.decision}, top score ${r.topScore}` + (r.matches && r.matches[0] ? ` vs ${r.matches[0].listedName}` : ''));
    } else if (name.endsWith('find_duplicate_payments')) {
      if (r.duplicateFound && r.candidates && r.candidates.length) report.duplicateOf = r.candidates[0].paymentId;
      report.evidence.push(`find_duplicate_payments: duplicateFound=${r.duplicateFound}`);
    } else if (name.endsWith('get_account')) {
      if (r.accountId === orig.account) {
        const remaining = Number(r.remainingDailyLimit); report.limitExceeded = amount > remaining;
        report.evidence.push(`get_account ${r.accountId}: remaining daily limit ${remaining}, payment ${amount}`);
      } else {
        report.accountStatus = r.status || report.accountStatus;
        report.evidence.push(`get_account ${r.accountId}: status=${r.status}, currency=${r.currency}`);
      }
    }
  }
  if (failed) report.confidence = 0.5;
  const parts = {
    SANCTIONS_HIT: 'Beneficiary name matches the sanctions watchlist.', DUPLICATE_PAYMENT: 'An identical payment was already submitted within 24 hours.',
    LIMIT_BREACH: 'The payment exceeds the originator remaining daily limit.', CUTOFF_MISSED: 'The payment arrived after the channel cut-off time.',
    CURRENCY_MISMATCH: 'Payment currency differs from the beneficiary account currency.', MISSING_REMITTANCE_INFO: 'Mandatory remittance information is missing.',
    ACCOUNT_CLOSED: 'The beneficiary account is closed.', INVALID_BENEFICIARY_ACCOUNT: 'The beneficiary account number failed validation.', OTHER: 'No single cause established.' };
  report.rootCause = parts[cat] || parts.OTHER;
  return { json: report };
}

function compliance(user) {
  const sections = user.split('POLICY EXTRACTS:');
  const rules = [...new Set((sections[1] || '').match(/POL-[A-Z]+-\d+/g) || [])];
  const sanctions = /sanctionsHit=true/.test(user);
  const big = (parseFloat(field(user, 'AMOUNT')) || 0) >= 10000;
  const pick = (prefix) => rules.filter((r) => r.startsWith(prefix)).slice(0, 2);
  if (sanctions) return { json: { verdict: 'BLOCK', citedRules: pick('POL-SAN').length ? pick('POL-SAN') : ['POL-SAN-01'],
    rationale: 'Potential sanctions match: the payment must be held and escalated to Compliance.' } };
  if (/category=LIMIT_BREACH|category=ACCOUNT_CLOSED/.test(user) || big) return { json: { verdict: 'REVIEW',
    citedRules: [...pick('POL-APP'), ...pick('POL-LIM'), ...pick('POL-RET')].slice(0, 3), rationale: 'A person with the right authority should review before any action.' } };
  return { json: { verdict: 'CLEAR', citedRules: rules.slice(0, 1), rationale: 'No compliance concern found in the supplied extracts.' } };
}

function resolver(user, messages, tools) {
  const cat = (/TRIAGE: category=([A-Z_]+)/.exec(user) || [])[1] || 'OTHER';
  const pid = field(user, 'PAYMENT_ID'); const feedback = field(user, 'JUDGE_FEEDBACK');
  let action = ACTION_BY_CATEGORY[cat] || 'MANUAL_REVIEW';
  if (/COMPLIANCE: verdict=BLOCK/.test(user)) action = 'ESCALATE_COMPLIANCE';
  const firstAttempt = feedback === '(none)' || feedback === '';
  if (firstAttempt && action !== 'MANUAL_REVIEW' && flaky(pid, 'resolver', 11)) action = 'MANUAL_REVIEW'; // the Judge should catch this
  let dateNote = '';
  if (action === 'REQUEUE_NEXT_BUSINESS_DAY') {
    const t = findTool(tools, 'next_business_day'); const gotTool = messages.some((m) => m.role === 'tool');
    const submitted = (field(user, 'SUBMITTED_AT') || '').slice(0, 10);
    if (t && !gotTool && /^\d{4}-\d{2}-\d{2}$/.test(submitted)) return { toolCalls: [toolCall(t, submitted, 0)] };
    const last = messages.filter((m) => m.role === 'tool').pop();
    const raw = last ? text(last.content) : ''; const d = /\d{4}-\d{2}-\d{2}/.exec(raw);
    dateNote = d ? d[0] : 'the next business day';
  }
  const steps = {
    REQUEST_CUSTOMER_INFO: ['Contact the originator', 'Ask for the missing or corrected details', 'Resubmit once confirmed'],
    ESCALATE_COMPLIANCE: ['Hold the payment', 'Create a compliance referral', 'Do not contact the customer about the reason'],
    CANCEL_DUPLICATE: ['Cancel the later payment', 'Confirm the first payment settled', 'Notify the originator'],
    REQUEST_LIMIT_OVERRIDE: ['Raise a temporary limit override request', 'Attach the business justification', 'Wait for approval'],
    REQUEUE_NEXT_BUSINESS_DAY: [`Requeue for ${dateNote}`, 'Notify the originator of the new value date'],
    REPAIR_AND_RESUBMIT: ['Correct the currency or account field', 'Record the repair evidence', 'Resubmit'],
    RETURN_TO_ORIGINATOR: ['Return funds to the originator', 'State the reason: beneficiary account closed'],
    MANUAL_REVIEW: ['Route to an operations analyst'],
  }[action];
  const msg = {
    REQUEST_CUSTOMER_INFO: 'We could not process your payment because some details need confirming. Please send the corrected information so we can resubmit it.',
    ESCALATE_COMPLIANCE: 'Your payment is being reviewed and has not been released yet. We will contact you if we need anything further.',
    CANCEL_DUPLICATE: 'We found two identical payments and cancelled the later one. The first payment is unaffected.',
    REQUEST_LIMIT_OVERRIDE: 'Your payment exceeds your daily limit. We have asked for a temporary increase and will update you once it is decided.',
    REQUEUE_NEXT_BUSINESS_DAY: `Your payment missed today's cut-off. It will be processed on ${dateNote}. No action is needed from you.`,
    REPAIR_AND_RESUBMIT: 'We corrected a detail on your payment and are resubmitting it. No action is needed from you.',
    RETURN_TO_ORIGINATOR: 'We could not deliver your payment because the receiving account is closed. The funds are being returned to you.',
    MANUAL_REVIEW: 'Your payment needs a manual check by our team. We will update you shortly.',
  }[action];
  return { json: { action, steps, customerMessage: msg, confidence: action === 'MANUAL_REVIEW' ? 0.6 : 0.9 } };
}

function supervisor(user) {
  const done = (field(user, 'COMPLETED_STEPS') || '').split(',').map((s) => s.trim());
  const has = (s) => done.includes(s);
  if (!has('TRIAGE')) return { json: { next: 'TRIAGE', reason: 'Classify the failure first.' } };
  if (!has('INVESTIGATE')) return { json: { next: 'INVESTIGATE', reason: 'Gather facts from the ledger.' } };
  if (/TRIAGE: category=OTHER/.test(user)) return { json: { next: 'ESCALATE_HUMAN', reason: 'Triage could not classify the failure.' } };
  const sev = (/severity=([A-Z]+)/.exec(user) || [])[1] || 'LOW';
  const big = (parseFloat(field(user, 'AMOUNT')) || 0) >= 10000;
  const risky = ['HIGH', 'CRITICAL'].includes(sev) || big || /INJECTION_FLAGGED: true/.test(user) || /category=(LIMIT_BREACH|ACCOUNT_CLOSED)/.test(user);
  if (!has('COMPLIANCE') && risky) return { json: { next: 'COMPLIANCE', reason: 'Risk factors present: check policy.' } };
  if (!has('RESOLVE')) return { json: { next: 'RESOLVE', reason: 'Facts known: propose a resolution.' } };
  return { json: { next: 'FINISH', reason: 'Resolution proposed.' } };
}

function judge(user) {
  const cat = (/TRIAGE: category=([A-Z_]+)/.exec(user) || [])[1] || 'OTHER';
  const action = (/RESOLUTION: action=([A-Z_]+)/.exec(user) || [])[1];
  const expected = /COMPLIANCE: verdict=BLOCK/.test(user) ? 'ESCALATE_COMPLIANCE' : ACTION_BY_CATEGORY[cat];
  if (action === expected) return { json: { score: 5, feedback: 'Category, evidence and action agree.' } };
  return { json: { score: 2, feedback: `The action ${action} does not follow from category ${cat}; expected ${expected}.` } };
}

function route(body) {
  const messages = body.messages || []; const tools = body.tools || [];
  const system = text((messages.find((m) => m.role === 'system') || {}).content);
  const role = (/ROLE=([A-Z]+)/.exec(system) || [])[1];
  const user = text((messages.filter((m) => m.role === 'user').pop() || {}).content);
  switch (role) {
    case 'TRIAGE': return triage(user);
    case 'INVESTIGATOR': return investigator(user, messages, tools);
    case 'COMPLIANCE': return compliance(user);
    case 'RESOLVER': return resolver(user, messages, tools);
    case 'SUPERVISOR': return supervisor(user);
    case 'JUDGE': return judge(user);
    default: return { json: { message: 'demo-llm does not know this prompt' } };
  }
}

// ---------- embeddings ----------
function embed(input) {
  const v = new Array(DIMS).fill(0);
  const words = String(input).toLowerCase().replace(/[^a-z0-9\s-]/g, ' ').split(/\s+/).filter(Boolean);
  const grams = words.concat(words.slice(1).map((w, i) => words[i] + '_' + w));
  for (const g of grams) { const h = hash(g); v[h % DIMS] += (h & 0x10000) ? 1 : -1; }
  const norm = Math.sqrt(v.reduce((s, x) => s + x * x, 0)) || 1;
  return v.map((x) => x / norm);
}

// ---------- http ----------
function send(res, code, obj) { const b = JSON.stringify(obj); res.writeHead(code, { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(b) }); res.end(b); }
const server = http.createServer((req, res) => {
  const url = req.url.split('?')[0];
  if (req.method === 'GET' && (url === '/health' || url === '/v1/models')) {
    return send(res, 200, url === '/health' ? { status: 'UP' } : { object: 'list', data: [{ id: 'demo-llm', object: 'model' }, { id: 'demo-embed', object: 'model' }] });
  }
  if (req.method !== 'POST') return send(res, 404, { error: { message: 'not found' } });
  let raw = ''; req.on('data', (c) => { raw += c; });
  req.on('end', () => {
    let body; try { body = JSON.parse(raw || '{}'); } catch (e) { return send(res, 400, { error: { message: 'bad json' } }); }
    if (url === '/v1/embeddings') {
      const inputs = Array.isArray(body.input) ? body.input : [body.input];
      const data = inputs.map((x, i) => ({ object: 'embedding', index: i, embedding: embed(Array.isArray(x) ? x.join(' ') : x) }));
      const tokens = inputs.reduce((s, x) => s + Math.ceil(String(x).length / 4), 0);
      return send(res, 200, { object: 'list', data, model: body.model || 'demo-embed', usage: { prompt_tokens: tokens, total_tokens: tokens } });
    }
    if (url === '/v1/chat/completions') {
      let out; try { out = route(body); } catch (e) { return send(res, 500, { error: { message: 'demo-llm failure: ' + e.message } }); }
      const message = out.toolCalls ? { role: 'assistant', content: null, tool_calls: out.toolCalls } : { role: 'assistant', content: JSON.stringify(out.json) };
      const promptChars = JSON.stringify(body.messages || []).length; const completionChars = JSON.stringify(message).length;
      const reply = { id: 'chatcmpl-' + Date.now().toString(36), object: 'chat.completion', created: Math.floor(Date.now() / 1000), model: body.model || 'demo-llm',
        choices: [{ index: 0, message, finish_reason: out.toolCalls ? 'tool_calls' : 'stop' }],
        usage: { prompt_tokens: Math.ceil(promptChars / 4), completion_tokens: Math.ceil(completionChars / 4), total_tokens: Math.ceil((promptChars + completionChars) / 4) } };
      return setTimeout(() => send(res, 200, reply), LATENCY);
    }
    return send(res, 404, { error: { message: 'not found' } });
  });
});
if (require.main === module) {
  server.listen(PORT, () => console.log(`demo-llm listening on :${PORT} (noise=${NOISE}, latency=${LATENCY}ms)`));
}
module.exports = { route, embed };
