import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { describe, test } from 'node:test'
import { fileURLToPath } from 'node:url'

const RUN_CHECK = fileURLToPath(new URL('../src/run-check.js', import.meta.url))

const runCheckWith = (args) =>
  spawnSync(process.execPath, [RUN_CHECK, ...args], { encoding: 'utf8' })

describe('run-check', () => {
  test('Should exit 1 and say --logs needs a directory when --logs has none', () => {
    const { status, stderr } = runCheckWith(['--logs'])

    assert.equal(status, 1)
    assert.equal(stderr, '--logs needs a directory\n')
  })

  test('Should exit 1 and say --logs needs a directory when another flag follows it', () => {
    const { status, stderr } = runCheckWith(['--logs', '--verbose'])

    assert.equal(status, 1)
    assert.equal(stderr, '--logs needs a directory\n')
  })
})
