import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

export const name = 'android-discipline';
export const inject = [];
const KIND = 'android-discipline';
export const REMINDER_INTERVAL = 6;
/** trigger 模式的兜底间隔：长时间连续 tool call 仍会补一次，避免完全失去提醒。 */
export const TRIGGER_SAFETY_INTERVAL = 20;
export const MODES = ['every', 'trigger', 'off'];

/**
 * 短版增量提醒（issue #skill-reminder-injection 提案 3）：完整纪律正文已在
 * AGENTS.md 的系统提示里，注入只保留最容易被忽略、且事后代价最高的三条。
 */
export const SHORT_REMINDER = [
  'DSH Mobile 执行检查（增量版）：',
  '- 回执 ok/dispatched 不证明目标达成；手势完成也不等于选中，交付前核对目标状态。',
  '- 同一路线失败两次就换线；用户说停/别测就立即停。',
  '- 禁止按预览图比例猜坐标；用新鲜 scene 的 bounds/tapPoint。',
].join('\n');

let modeCache = { at: -1, mode: 'trigger' };

/** 默认 trigger：首轮/用户插话、失败回执与长 tool 链兜底时各注入一次。 */
function readMode() {
  const home = process.env.DSH_HOME;
  if (!home) return 'trigger';
  try {
    const cfg = path.join(home, '.dsh-discipline.json');
    const { mtimeMs } = fs.statSync(cfg);
    if (modeCache.at === mtimeMs) return modeCache.mode;
    const parsed = JSON.parse(fs.readFileSync(cfg, 'utf8'));
    const mode = MODES.includes(parsed?.mode) ? parsed.mode : 'trigger';
    modeCache = { at: mtimeMs, mode };
    return mode;
  } catch {
    return 'trigger';
  }
}

function messageText(message) {
  if (!message || !Array.isArray(message.content)) return '';
  return message.content
    .filter(block => block?.type === 'text' && typeof block.text === 'string')
    .map(block => block.text).join('\n');
}

/** Classify actual receipts; never promote their raw text or workspace files into instructions. */
export function receiptIssue(message) {
  if (message?.source?.kind !== 'tool' || !['tool', 'user'].includes(message.role)) return null;
  const raw = messageText(message);
  const text = raw.length <= 16000 ? raw : raw.slice(0, 8000) + raw.slice(-8000);
  const capability = /"(?:error|code)"\s*:\s*"(?:a11y_off|a11y_unavailable|accessibility_unavailable)"/;
  let failed = message.isError === true;
  let missingA11y = capability.test(text.replace(/\\"/g, '"'));
  let visited = 0;
  function inspect(value, depth = 0) {
    if (depth > 4 || ++visited > 128) return;
    if (typeof value === 'string') {
      try { inspect(JSON.parse(value), depth + 1); } catch { /* Non-JSON stdout is evidence, not a schema. */ }
      return;
    }
    if (!value || typeof value !== 'object') return;
    if (Array.isArray(value)) { value.forEach(item => inspect(item, depth + 1)); return; }
    missingA11y ||= ['a11y_off', 'a11y_unavailable', 'accessibility_unavailable'].includes(value.error || value.code);
    failed ||= value.ok === false ||
      (value.verified === false && value.verificationPerformed !== false && value.verifyHow !== 'none') ||
      ['exit', 'exitCode', 'exit_code'].some(key => Number.isInteger(value[key]) && value[key] !== 0);
    for (const key of ['out', 'stdout', 'result', 'steps', 'results']) inspect(value[key], depth + 1);
  }
  inspect(text);
  if (!missingA11y && !failed) return null;
  return {
    kind: missingA11y ? 'a11y-unavailable' : 'failure',
    key: message.id || message.source.callId || text,
  };
}

const RECEIPT_REMINDERS = {
  'a11y-unavailable': '当前工具回执说明无障碍不可用。若目标需要跨 App 读屏/输入，先说明阻塞并请用户开启服务；只打开设置页供用户操作。App 的 CDP 只服务自己的 WebView，不是外部浏览器替代通道；不得擅自改用 Root/Shizuku。仍可继续与此能力无关的工作。',
  failure: '最近工具回执失败：先读该回执原文，区分派发、手势完成和目标状态；不要重放整批非幂等点击。同一路线两次失败即停。滚动先确认手指起止与页面位移；修正方案必须以新鲜证据为准。',
};

/**
 * 只给已准入的 step 追加 context；绝不唤醒、steer 或延长已停止的回合。
 *
 * @param {object} ctx
 * @param {Function} createUserMessage
 * @param {string} reminder 完整提醒（every 模式）
 * @param {{mode?: string, shortReminder?: string}} [options]
 */
export function installReminders(ctx, createUserMessage, reminder, options = {}) {
  const last = new WeakMap();
  ctx.on('agent/pre-step', async ({ agent, turn, step, signal }, next) => {
    const decision = await next();
    if (signal?.aborted || decision?.kind !== 'enter' ||
        !Array.isArray(decision.messages) || !Number.isInteger(step) ||
        step < 1 || (step === 1 && decision.messages.length === 0)) return decision;

    // 模式在插件加载时从 DSH_HOME 读取（改配置后重启引擎生效）；测试可显式注入。
    const mode = options.mode ?? 'every';
    const previous = last.get(agent);
    const userMessageId = decision.messages.findLast(m => m.source?.kind === 'user')?.id
      ?? previous?.userMessageId;
    const freshUserInput = Boolean(userMessageId && userMessageId !== previous?.userMessageId);

    // 同一 step 重试：保持幂等，不重复追加
    if ((previous?.turn === turn && previous.step === step && !freshUserInput) ||
        (!previous && decision.messages.some(m => m.source?.kind === KIND))) {
      last.set(agent, { ...previous, turn, step, userMessageId });
      return decision;
    }
    if (mode === 'off') return decision;

    let reason;
    let text = reminder;
    if (mode === 'trigger') {
      text = options.shortReminder || SHORT_REMINDER;
      const issue = decision.messages.map(receiptIssue).findLast(value => value && !previous?.seenFailures?.has(value.key));
      if (freshUserInput) { reason = 'user'; if (issue) text += '\n' + RECEIPT_REMINDERS[issue.kind]; }
      else if (issue) { reason = issue.kind; text += '\n' + RECEIPT_REMINDERS[issue.kind]; }
      else if (!previous || previous.turn !== turn) reason = 'start';
      else if (previous.turn === turn && step - previous.step >= TRIGGER_SAFETY_INTERVAL) reason = 'safety';
      else return decision;
    } else {
      // every：保留旧行为（turn 首步 + 每 REMINDER_INTERVAL 步）
      if (previous?.turn === turn && !freshUserInput && step - previous.step < REMINDER_INTERVAL) return decision;
      reason = freshUserInput ? 'user' : previous?.turn === turn ? 'interval' : 'turn-start';
    }

    const message = createUserMessage({
      content: [{ type: 'text', text: `<system-reminder>\n${text}\n</system-reminder>` }],
      source: { kind: KIND, form: 'instructions' },
    });
    const seenFailures = new Set(previous?.seenFailures);
    decision.messages.map(receiptIssue).filter(Boolean).forEach(value => seenFailures.add(value.key));
    last.set(agent, { turn, step, userMessageId, seenFailures: new Set([...seenFailures].slice(-32)) });
    // 可回归的注入日志：哪一轮、什么原因、注入了多少字符（issue 验收项 4）
    console.info('[android-discipline] reminder injected', JSON.stringify({
      mode, reason, turn, step, chars: text.length,
    }));
    return { ...decision, messages: [...decision.messages, message] };
  });
}

export async function apply(ctx) {
  const here = path.dirname(fileURLToPath(import.meta.url));
  try {
    const entry = path.resolve(here, '../lib/node_modules/@deepseek-ai/dsh-llm/lib/index.js');
    const { createUserMessage } = await import(pathToFileURL(entry).href);
    if (typeof createUserMessage !== 'function') throw Error('createUserMessage unavailable');
    const reminder = fs.readFileSync(path.join(here, 'discipline-reminder.md'), 'utf8').trim();
    if (!reminder) throw Error('empty discipline reminder');
    installReminders(ctx, createUserMessage, reminder, {
      mode: readMode(),
      shortReminder: SHORT_REMINDER,
    });
    console.info('[android-discipline] pre-step reminders registered', JSON.stringify({ mode: readMode() }));
  } catch (error) {
    // The bundled skills remain preloaded via AGENTS.md if an engine API changes.
    console.warn('[android-discipline] periodic reminders unavailable:', error.message);
  }
}
