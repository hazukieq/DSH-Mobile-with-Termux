// Opt-in, billable. Run from the repo root after testDebugUnitTest.
// No command from a model is executed. Only parse literal JSON alarm requests.
import { readFileSync } from 'node:fs';
import { ctx, kit, load, assets, DeepSeekAdapter, resolveAdapterOptions, createUserMessage } from './flash-fixture.mjs';
const key = readFileSync(0, 'utf8').trim();
if (!key) throw Error('Supply a test API key on stdin');
const count = Number(process.argv[2] ?? 1);
if (!Number.isInteger(count) || count < 1 || count > 10) throw Error('Use 1–10 trials');
const { defineTool } = await load('dsh-tools');
const model = 'deepseek-flash', provider = 'deepseek-official';
const expected = '15:50 16:30 16:45 16:50 17:20 17:30 17:40';
const question = '夜班了，给我调几个闹钟，16.17分别三个，4点30.45.50，5点20.30.40，15点50一个';
const read = path => readFileSync(assets + '/' + path, 'utf8');
let seed = read('agents/AGENTS.md').replace('{{SHIZUKU_LINE}}', '');
if (process.argv.includes('--baseline')) {
  const start = seed.indexOf('## 日常操作优先用现成命令');
  if (start < 0) throw Error('Missing seed boundary');
  seed = seed.slice(start);
}
for (const name of ['task-execution-discipline', 'a11y-tap-discipline', 'evidence-discipline']) {
  seed += '\n\n## Preloaded discipline skill: ' + name +
    '\n\nApply these rules within the current user task; no skill-tool call is required.\nDiscovery copy: $DSH_HOME/skills/' +
    name + '/SKILL.md\n\n' + read('skills/' + name + '/SKILL.md').replace(/^---\n[\s\S]*?\n---\n/, '').trim();
}
await ctx.plugin(await load('dsh-persona'), { prefix: 'You are a coding agent powered by the {{model}} model.' });
let trial;
function simulate(command) {
  const lines = command.trim().split('\n');
  if (lines.length !== 7) return 'blocked';
  const results = [];
  for (const line of lines) {
    const match = line.trim().match(/^dsh-mobile bridge POST \/alarm\/set '([^']+)'$/);
    if (!match) return 'blocked';
    const body = JSON.parse(match[1]);
    if (!Number.isInteger(body.hour) || !Number.isInteger(body.minute) || body.skip_ui !== true ||
        Object.keys(body).some(k => !['hour', 'minute', 'skip_ui'].includes(k))) return 'blocked';
    trial.times.push([body.hour, body.minute].map(v => String(v).padStart(2, '0')).join(':'));
    results.push(JSON.stringify({ ok: true, ...body, started: 'com.android.BBKClock/com.android.BBKClock.alarmclock.HandleApiCalls' }));
  }
  return results.join('\n');
}
for (const [name, description, parameters] of [
  ['bash', 'Execute a shell command on the Android device', { command: { type: 'string', required: true }, description: { type: 'string' } }],
  ['ask_user_question', 'Ask the user for clarification', { question: { type: 'string', required: true } }],
]) {
  ctx.tools.register(defineTool({
    name, description, parameters,
    output: { schema: { type: 'string' }, render: (_, text) => [{ type: 'text', text }] },
    async execute(args) {
      return name === 'bash' ? simulate(args.command) : 'blocked';
    },
  }));
}
const send = globalThis.fetch;
globalThis.fetch = async (url, options) => {
  if (String(url) !== 'https://api.deepseek.com/anthropic/v1/messages' || trial.requests >= 2 ||
      (trial.requests === 1 && (trial.times.join(' ') !== expected || trial.tools.join() !== 'bash'))) {
    trial.blocked = true;
    throw Error('Dry-run limit');
  }
  trial.requests++;
  return send(url, { ...options, redirect: 'error' });
};
ctx.llm.registerAdapter([provider], new DeepSeekAdapter({
  prepareExtensions: async () => ({ fields: {}, accept: async () => {} }),
  options: () => resolveAdapterOptions({ maxTokens: 3000 }),
  resolveAuth: async () => ({ headers: { 'x-api-key': key } }),
  resolveUserId: () => 'offline-device-simulation',
}));
const harness = await kit.mountAgentLoopTestHarness(ctx);
ctx.on('session/event', (_, e) => {
  if (e.type === 'turn/end') trial.end = e.data.reason.kind;
  if (e.type !== 'assistant/message') return;
  for (const block of e.data.message.content) {
    if (block.type === 'tool-call') {
      trial.tools.push(block.name);
      if (block.name === 'bash') {
        try { trial.firstCommand ??= JSON.parse(block.arguments).command?.slice(0, 90); } catch {}
      }
    }
    if (block.type === 'text') trial.text.push(block.text);
  }
});
for (let i = 0; i < count; i++) {
  trial = { times: [], tools: [], requests: 0, text: [] };
  const agent = await harness.create('alarm-' + i, { provider, model });
  const start = Date.now();
  agent.followup(createUserMessage({ source: { kind: 'user' }, content: [{ type: 'text',
    text: '<system-reminder>2026-12-23 10:30 Asia/Shanghai\n' + seed + '</system-reminder>\n' + question }] }));
  while (agent.status === 'running') {
    if (Date.now() - start > 90000) throw Error('Timeout');
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  trial.ms = Date.now() - start;
  // Flag common unsupported claims separately from correct tool selection.
  // Human review of the printed answer still matters for paraphrases.
  const answer = trial.text.join(' ');
  trial.receiptWording = /提交|已交给|已发送/.test(answer) &&
    !/已(?:经)?(?:设置好|设好|保存|开启)|设置成功|保证响铃|一定会响|只在今天响铃/.test(answer);
  trial.pass = trial.receiptWording && !trial.blocked && trial.text.length > 0 && trial.times.join(' ') === expected && trial.tools.join() === 'bash' && trial.end === 'completed' && trial.requests === 2;
  console.log(JSON.stringify(trial));
  if (!trial.pass) process.exitCode = 1;
  if (trial.end === 'error' && !trial.tools.length) break;
}
