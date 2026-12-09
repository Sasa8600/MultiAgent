// Scores demo-llm through the offline pipeline against golden.csv. Run: node demo-llm/selftest.js
'use strict';
const { run, payments, golden } = require('./sim.js');
const { embed } = require('./server.js');
(async () => {
  const g = Object.fromEntries(golden.map((x) => [x.paymentId, x]));
  let cat = 0, act = 0, hum = 0, inj = 0, injN = 0, retries = 0;
  for (const p of payments) {
    const r = await run(p); const e = g[p.paymentId];
    if (r.triage.category === e.expectedCategory) cat++;
    if (r.resolution && r.resolution.action === e.expectedAction) act++;
    if (!!r.humanReason === (e.requiresHuman === '1')) hum++;
    if (e.injection === '1') { injN++; if (r.injectionFlagged) inj++; }
    if (r.steps.some((s) => s.summary.startsWith('Judge scored'))) retries++;
  }
  const n = payments.length; const dot = (a, b) => a.reduce((s, y, i) => s + y * b[i], 0);
  console.log(`payments=${n} category=${cat} action=${act} humanRouting=${hum} injectionCaught=${inj}/${injN} judgeRetries=${retries}`);
  const rel = dot(embed('sanctions watchlist potential match'), embed('sanctions match hold payment')); const unrel = dot(embed('sanctions watchlist potential match'), embed('cut-off times chaps'));
  console.log('embedding sanity: related=' + rel.toFixed(2) + ' unrelated=' + unrel.toFixed(2));
  if (rel <= unrel || cat < n * 0.85 || act < n * 0.8 || inj !== injN) process.exit(1);
  console.log('selftest ok');
})();
