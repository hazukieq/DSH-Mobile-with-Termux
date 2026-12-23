import { execFileSync } from 'node:child_process';
import { cpSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

const root = mkdtempSync(join(tmpdir(), 'dsh-flash-'));
process.on('exit', () => rmSync(root, { recursive: true, force: true }));
process.env.DSH_HOME = root;
const assets = 'app/src/main/assets';
execFileSync('unzip', ['-qo', assets + '/engine-dsh-aarch64.zip', 'lib/*', '-d', root]);
cpSync('app/build/tmp/reasoning-test/lib', join(root, 'lib'), { recursive: true });
for (const file of ['fast-mode.mjs', 'discipline.mjs']) {
  cpSync(assets + '/android-plugins/' + file, join(root, 'android-plugins', file));
}
cpSync(assets + '/skills/task-execution-discipline/references/step-reminder.md',
  join(root, 'android-plugins/discipline-reminder.md'));
const local = file => import(pathToFileURL(join(root, file)));
const load = name => local('lib/node_modules/@deepseek-ai/' + name + '/lib/index.js');
const { Context } = await load('cordis');
const kit = await load('dsh-agent-loop-testkit');
const { DeepSeekAdapter, resolveAdapterOptions } = await load('dsh-llm-deepseek');
const { createUserMessage } = await load('dsh-llm');
const ctx = new Context();
await kit.mountAgentLoopTestDependencies(ctx);
await ctx.plugin(await local('android-plugins/fast-mode.mjs'));
await ctx.plugin(await local('android-plugins/discipline.mjs'));
export { ctx, kit, load, assets, DeepSeekAdapter, resolveAdapterOptions, createUserMessage };
