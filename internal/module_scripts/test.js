#!/usr/bin/env node
const { spawnSyncWithAutoShell } = require('./util');
const fs = require('fs');
const path = require('path');

const SUBTARGETS = ['plugin', 'cli', 'utils', 'scripts'];
let args = process.argv.slice(2);

// If the command is used like `yarn test plugin`, set the --rootDir option to the `plugin` directory
if (SUBTARGETS.includes(args[0])) {
  const target = args[0];
  const targetDir = path.join(process.cwd(), target);
  const restArgs = args.slice(1);
  args = ['--rootDir', target];

  if (fs.existsSync(path.join(targetDir, 'jest.config.js'))) {
    args.push('--config', `${target}/jest.config.js`);
  }
  args.push(...restArgs);
}

const result = spawnSyncWithAutoShell('jest', args, { stdio: 'inherit' });
if (result.error) console.error(result.error.message);
if (result.signal) console.error(`jest terminated by ${result.signal}`);
process.exit(result.status ?? 1);
