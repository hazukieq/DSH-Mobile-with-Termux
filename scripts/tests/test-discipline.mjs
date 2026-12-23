import test from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { installFlashGuidance, installReminders, REMINDER_INTERVAL } from '../../app/src/main/assets/android-plugins/discipline.mjs';

function fixture(options) {
  const hooks = {};
  const ctx = { on(event, callback) { hooks[event] = callback; } };
  const create = input => Object.freeze({ ...input, id: randomUUID(), role: 'user' });
  installReminders(ctx, create, 'Follow the current goal; read receipts.', options);
  const agent = { session: {} };
  const user = { id: 'user-task', role: 'user', content: [{ type: 'text', text: 'select the checkbox' }], source: { kind: 'user' } };
  const enter = { kind: 'enter', messages: [user], startsRequestSeries: true };
  return { agent, user, enter, event: hooks['session/event'], invoke: (payload, decision = enter) => hooks['agent/pre-step']({ agent, turn: 1, step: 1, ...payload }, async () => decision) };
}

test('starts with one context reminder and preserves the real user input and decision fields', async () => {
  const f = fixture();
  const result = await f.invoke({});
  assert.equal(result.messages.length, 2);
  assert.equal(result.messages[0], f.user);
  assert.equal(result.startsRequestSeries, true);
  assert.equal(f.enter.messages.length, 1);
  const message = result.messages[1];
  assert.equal(message.source.kind, 'android-discipline');
  assert.equal(message.source.form, 'instructions');
  assert.equal(message.role, 'user');
  assert.ok(message.id);
  assert.match(message.content[0].text, /<system-reminder>/);
});

test('does not repeat until six model steps have elapsed', async () => {
  const f = fixture();
  await f.invoke({});
  for (let step = 2; step <= REMINDER_INTERVAL; step++) assert.equal(await f.invoke({ step }), f.enter);
  assert.equal((await f.invoke({ step: REMINDER_INTERVAL + 1 })).messages.length, 2);
});

test('separate agents and new turns each get their own initial reminder', async () => {
  const f = fixture();
  await f.invoke({});
  assert.equal((await f.invoke({ agent: {} })).messages.length, 2);
  assert.equal((await f.invoke({ turn: 2, step: 1 })).messages.length, 2);
});

test('rejected, cancelled and empty first steps receive no context and do not consume the reminder', async () => {
  const f = fixture();
  const reject = { kind: 'reject' };
  const empty = { kind: 'enter', messages: [] };
  assert.equal(await f.invoke({}, reject), reject);
  assert.equal(await f.invoke({ signal: { aborted: true } }), f.enter);
  assert.equal(await f.invoke({}, empty), empty);
  assert.equal((await f.invoke({})).messages.length, 2);
});

test('same-step retry does not duplicate context or wake/steer an agent', async () => {
  const f = fixture();
  const agent = { inject() { assert.fail('must not inject queued work'); }, steer() { assert.fail('must not steer'); }, followup() { assert.fail('must not wake'); } };
  const first = await f.invoke({ agent });
  const retry = await f.invoke({ agent }, first);
  assert.equal(retry, first);
  assert.equal(retry.messages.filter(m => m.source.kind === 'android-discipline').length, 1);
});

test('a tool-result continuation can be reminded without fabricating a user task', async () => {
  const f = fixture();
  const continuation = { kind: 'enter', messages: [] };
  const result = await f.invoke({ step: 4 }, continuation);
  assert.equal(result.messages.length, 1);
  assert.equal(result.messages[0].source.kind, 'android-discipline');
});

test('fresh user steering is reminded immediately within the interval and remains unchanged', async () => {
  const f = fixture();
  await f.invoke({});
  const steering = { ...f.user, id: 'user-correction', content: [{ type: 'text', text: '不要再测，先读文档' }] };
  const decision = { kind: 'enter', messages: [steering] };
  const result = await f.invoke({ step: 3 }, decision);
  assert.equal(result.messages.length, 2);
  assert.equal(result.messages[0], steering);
  assert.equal(await f.invoke({ step: 4 }, decision), decision);
});

test('trigger mode injects at turn start, then stays silent until the safety interval', async () => {
  const f = fixture({ mode: 'trigger', shortReminder: 'SHORT INCREMENT' });
  const first = await f.invoke({});
  assert.equal(first.messages.length, 2);
  assert.match(first.messages[1].content[0].text, /SHORT INCREMENT/);
  for (let step = 2; step < 21; step++) assert.equal(await f.invoke({ step }), f.enter);
  const safety = await f.invoke({ step: 21 });
  assert.equal(safety.messages.length, 2);
});

test('trigger mode injects on a failure receipt without a fresh user message', async () => {
  const f = fixture({ mode: 'trigger', shortReminder: 'SHORT INCREMENT' });
  await f.invoke({});
  const failure = {
    id: 'tool-1', role: 'user', source: { kind: 'tool' },
    content: [{ type: 'text', text: '{"ok":false,"verified":false}' }],
  };
  const decision = { kind: 'enter', messages: [failure] };
  const result = await f.invoke({ step: 2 }, decision);
  assert.equal(result.messages.length, 2);
  assert.equal(result.messages[0], failure);
});

test('off mode never injects', async () => {
  const f = fixture({ mode: 'off' });
  assert.equal(await f.invoke({}), f.enter);
  assert.equal(await f.invoke({ step: 7 }), f.enter);
});

test('trigger recognises real tool-role capability receipts and preserves them as evidence', async () => {
  const f = fixture({ mode: 'trigger' });
  await f.invoke({});
  const tool = { id: 'real-tool-1', role: 'tool', source: { kind: 'tool', callId: 'call-1' },
    content: [{ type: 'text', text: '{"ok":false,"error":"a11y_off"}' }], isError: false };
  const decision = { kind: 'enter', messages: [tool] };
  const result = await f.invoke({ step: 2 }, decision);
  assert.equal(result.messages[0], tool);
  assert.match(result.messages[1].content[0].text, /不是外部浏览器替代通道/);
  assert.equal(await f.invoke({ step: 2 }, decision), decision);
  assert.equal(await f.invoke({ step: 3 }, decision), decision);
});

test('trigger handles tool errors, nested receipts and negative exit codes', async () => {
  for (const [index, content, isError] of [
    [0, '{"ok":true}', true],
    [1, JSON.stringify({ stdout: '{"ok":false}' }), false],
    [2, '{"exit_code":-9}', false],
  ]) {
    const f = fixture({ mode: 'trigger' });
    await f.invoke({});
    const tool = { id: `failed-${index}`, role: 'tool', source: { kind: 'tool' }, isError,
      content: [{ type: 'text', text: content }] };
    assert.equal((await f.invoke({ step: 2 }, { kind: 'enter', messages: [tool] })).messages.length, 2);
  }
});

test('unchanged screen, unperformed verification and quoted user examples are not failed tool work', async () => {
  for (const [text, role, kind] of [
    ['{"changed":false}', 'tool', 'tool'],
    ['{"ok":true,"verified":false,"verificationPerformed":false,"verifyHow":"none"}', 'tool', 'tool'],
    ['{"ok":false,"error":"a11y_off"}', 'user', 'user'],
  ]) {
    const f = fixture({ mode: 'trigger' });
    await f.invoke({});
    const message = { id: kind === 'user' ? f.user.id : 'not-failure', role, source: { kind }, content: [{ type: 'text', text }] };
    const decision = { kind: 'enter', messages: [message] };
    assert.equal(await f.invoke({ step: 2 }, decision), decision);
  }
});

test('trigger initial reminder is per turn even if no new user id is present', async () => {
  const f = fixture({ mode: 'trigger' });
  await f.invoke({});
  assert.equal((await f.invoke({ turn: 2, step: 1 })).messages.length, 2);
});

test('replayed history does not alternate old failure reminders', async () => {
  const f = fixture({ mode: 'trigger' });
  await f.invoke({});
  const failures = ['old-a', 'old-b'].map(id => ({ id, role: 'tool', source: { kind: 'tool' },
    content: [{ type: 'text', text: '{"ok":false}' }] }));
  const decision = { kind: 'enter', messages: failures };
  assert.equal((await f.invoke({ step: 2 }, decision)).messages.length, 3);
  assert.equal(await f.invoke({ step: 3 }, decision), decision);
  assert.equal(await f.invoke({ step: 4 }, decision), decision);
});

test('Flash guidance follows persona suffix only on official Flash routes', () => {
  let section;
  installFlashGuidance({ systemPrompt: {
    getSectionOrder(key) { assert.equal(key, 'DEPLOYMENT_PERSONA_SUFFIX'); return 10200; },
    section(value) { section = value; },
  } });
  assert.equal(section.order, 10201);
  const render = (provider, model = 'deepseek-flash') => section.text({ modelSelection: { provider, model } });
  for (const provider of ['deepseek-official', 'deepseek-account']) {
    assert.match(render(provider), /完成即停/);
    assert.equal(render(provider, 'deepseek-v4-pro'), '');
  }
  assert.equal(render('custom'), '');
  assert.equal(section.text({}), '');
});

test('session failures are isolated, consumed once and discarded on turn end', async () => {
  const f = fixture({ mode: 'trigger' });
  await f.invoke({});
  const event = { type: 'tool/result', surfaceOp: 'append', data: { message: {
    id: 'receipt', role: 'tool', source: { kind: 'tool' }, isError: true, content: [],
  } } };
  f.event({}, event);
  f.event(f.agent.session, { ...event, surfaceOp: 'replace' });
  assert.equal(await f.invoke({ step: 2 }), f.enter);
  f.event(f.agent.session, event);
  const result = await f.invoke({ step: 3 });
  assert.match(result.messages.at(-1).content[0].text, /工具报告失败/);
  assert.equal(await f.invoke({ step: 4 }), f.enter);
  f.event(f.agent.session, { ...event, data: { message: { ...event.data.message, id: 'new' } } });
  f.event(f.agent.session, { type: 'turn/end' });
  assert.equal(await f.invoke({ step: 5 }), f.enter);
});
