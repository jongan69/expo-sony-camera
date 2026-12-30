const assert = require('node:assert/strict');
const { spawnSync } = require('node:child_process');
const test = require('node:test');

for (const script of ['build.js', 'test.js']) {
  for (const [reason, result, expected, message] of [
    ['success', { status: 0 }, 0],
    ['tool failure', { status: 2 }, 2],
    ['spawn error', { status: null, error: { message: 'tool missing' } }, 1, 'tool missing'],
    ['signal', { status: null, signal: 'SIGTERM' }, 1, 'SIGTERM'],
  ]) {
    test(`${script} propagates ${reason}`, () => {
      // Run the actual wrapper in isolation so process.exit cannot stop the test runner.
      const child = spawnSync(process.execPath, ['-e', `
        require('./util').spawnSyncWithAutoShell = () => (${JSON.stringify(result)});
        require('./${script}');
      `], { cwd: __dirname, encoding: 'utf8' });
      assert.equal(child.status, expected, child.stderr);
      if (message) assert.ok(child.stderr.includes(message), child.stderr);
    });
  }
}
