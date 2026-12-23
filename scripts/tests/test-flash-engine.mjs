// Run after testDebugUnitTest (ReasoningPatchTest produces the patched modules).
// Exercise the packaged Cordis loop, tools, persona and Messages serializer offline.
import assert from 'node:assert/strict';
import { ctx, kit, load, DeepSeekAdapter, resolveAdapterOptions, createUserMessage } from './flash-fixture.mjs';
await ctx.plugin(await load('dsh-persona'), { prefix: 'CUSTOM {{model}}', suffix: '' });
const provider = 'deepseek-official', model = 'deepseek-flash';
const adapter = new DeepSeekAdapter({
  prepareExtensions: async () => ({ fields: {}, accept: async () => {} }),
  options: () => resolveAdapterOptions({}),
  resolveAuth: async () => ({ headers: {} }),
  resolveUserId: () => 'test',
});
ctx.llm.registerAdapter([provider], adapter);
const harness = await kit.mountAgentLoopTestHarness(ctx);
const requests = [];
globalThis.fetch = async (_url, init) => {
  const request = JSON.parse(init.body);
  requests.push(request);
  // First conversation exercises real tool execution, then an argument error.
  const action = ['on', 'off', 'invalid'][requests.length - 1];
  const block = action
    ? { type: 'tool_use', id: 'call' + requests.length, name: 'fast_mode', input: {} }
    : { type: 'text', text: '' };
  const delta = action
    ? { type: 'input_json_delta', partial_json: JSON.stringify({ action }) }
    : { type: 'text_delta', text: 'ok' };
  const events = [
    { type: 'message_start', message: {
      id: 'a', role: 'assistant', type: 'message', model: request.model,
      content: [], usage: { input_tokens: 1, output_tokens: 0 },
    } },
    { type: 'content_block_start', index: 0, content_block: block },
    { type: 'content_block_delta', index: 0, delta },
    { type: 'content_block_stop', index: 0 },
    { type: 'message_delta', delta: { stop_reason: action ? 'tool_use' : 'end_turn' }, usage: { output_tokens: 1 } },
    { type: 'message_stop' },
  ];
  const body = events.map(e => 'event: ' + e.type + '\ndata: ' + JSON.stringify(e) + '\n\n').join('');
  return new Response(body, { headers: { 'Content-Type': 'text/event-stream' } });
};

const turns = [];
ctx.on('session/event', (_, event) => {
  if (event.type === 'turn/end') turns.push(event.data.reason.kind);
});
async function run(id, selection) {
  const agent = await harness.create(id, selection);
  agent.followup(createUserMessage({ source: { kind: 'user' }, content: [{ type: 'text', text: 'test' }] }));
  const deadline = Date.now() + 5000;
  while (agent.status === 'running') {
    assert.ok(Date.now() < deadline, 'agent did not stop');
    await new Promise(resolve => setTimeout(resolve, 10));
  }
  assert.deepEqual(agent.model.current(), selection);
  assert.equal(turns.at(-1), 'completed');
}

await run('default', { provider, model });
assert.equal(requests.length, 4);
assert.match(requests[0].system, /CUSTOM deepseek-flash/);
assert.match(requests[0].system, /完成即停/);
assert.deepEqual(requests.map(r => r.output_config?.effort), ['low', undefined, 'low', 'low']);
assert.equal(requests[1].thinking.type, 'disabled');
assert.match(JSON.stringify(requests[3].messages.at(-1)), /工具报告失败/);
for (const reasoningEffort of ['high', 'max', 'off']) {
  await run(reasoningEffort, { provider, model, reasoningEffort });
  assert.equal(requests.at(-1).output_config?.effort ?? 'off', reasoningEffort);
}
await run('pro', { provider, model: 'deepseek-v4-pro' });
assert.equal(requests.at(-1).output_config.effort, 'high');
assert.doesNotMatch(requests.at(-1).system, /完成即停/);
for (const [route, config, expected] of [
  ['deepseek-account', {}, 'low'],
  ['custom', {}, 'high'],
  [provider, { reasoningEffort: 'max' }, 'max'],
  [provider, { thinking: 'disabled' }, 'off'],
]) {
  const configured = new DeepSeekAdapter({ options: () => resolveAdapterOptions(config) });
  const call = await configured.prepareCall(route, model);
  assert.equal(call.model.reasoning.defaultEffort, expected);
}
await ctx.plugin(await load('dsh-persona'), { prefix: 'ONLY', complete: true });
const prompt = await ctx.systemPrompt.assemble({ modelSelection: { provider, model } });
assert.deepEqual(prompt.sections.map(section => section.text), ['ONLY']);
console.log('PASS: Flash defaults, persona, fast toggle, failure receipt, explicit selections and Pro');
