#!/usr/bin/env node
// Test the actual SDK fingerprint consumer, not a parallel glob implementation.
const assert = require('node:assert/strict');
const { createRequire } = require('node:module');
const path = require('node:path');

for (const root of [process.cwd(), path.join(process.cwd(), 'example')]) {
  const fromProject = createRequire(path.join(root, 'package.json'));
  const fromFingerprint = createRequire(fromProject.resolve('@expo/fingerprint/package.json'));
  const version = fromFingerprint('minimatch/package.json').version;
  const [major, minor, patch] = version.split('.').map(Number);
  assert(major > 11 || (major === 11 && (minor > 0 || patch >= 8)), version);
  const { buildPathMatchObjects, buildDirMatchObjects, isIgnoredPathWithMatchObjects } =
    fromProject('@expo/fingerprint/build/utils/Path');

  const patterns = [
    '**/android/build/**/*',
    '**/android/.gradle/**/*',
    '**/ios/{Pods,build}/**/*',
    'assets/**/*',
    '!assets/keep.png',
  ];
  const matchers = buildPathMatchObjects(patterns);
  const dirs = buildDirMatchObjects(matchers);
  for (const [file, expected] of [
    ['android/build/out.bin', true],
    ['android/.gradle/cache.bin', true],
    ['ios/Pods/Framework/file', true],
    ['ios/build/file', true],
    ['ios/Source/file', false],
    ['android/app/src/main/AndroidManifest.xml', false],
    ['assets/drop.png', true],
    ['assets/keep.png', false],
    ['../android/build/out.bin', true],
  ]) {
    assert.equal(isIgnoredPathWithMatchObjects(file, matchers), expected, file);
  }
  assert.equal(isIgnoredPathWithMatchObjects('android/build', dirs), true);
  assert.equal(isIgnoredPathWithMatchObjects('assets', dirs), false);
  console.log(`Fingerprint ignore regression PASS (${root.endsWith('example') ? 'example' : 'root'}; minimatch ${version})`);
}
