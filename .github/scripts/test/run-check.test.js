import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, test } from 'node:test'
import { fileURLToPath } from 'node:url'

import { lineWith } from './support/ecs-line.js'

const RUN_CHECK = fileURLToPath(new URL('../src/run-check.js', import.meta.url))

const runCheckWith = (args, options = {}) =>
  spawnSync(process.execPath, [RUN_CHECK, ...args], {
    encoding: 'utf8',
    ...options
  })

const writeKeptLineTo = (directory) => {
  mkdirSync(directory, { recursive: true })
  writeFileSync(join(directory, 'app.log'), `${lineWith({})}\n`)
}

const SUMMARY_OF_ONE_LINE =
  "Log lines checked: 1, all kept whole by CDP's log pipeline\n"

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

  test('Should check the directory --logs names', () => {
    const directory = mkdtempSync(join(tmpdir(), 'run-check-'))
    writeKeptLineTo(directory)

    const { status, stdout } = runCheckWith(['--logs', directory])

    assert.equal(status, 0)
    assert.equal(stdout, SUMMARY_OF_ONE_LINE)
  })

  test('Should exit 1 and write the problem to stderr when the directory holds a line CDP drops a field from', () => {
    const directory = mkdtempSync(join(tmpdir(), 'run-check-'))
    writeFileSync(
      join(directory, 'flat-key.log'),
      `${lineWith({ 'http.request.method': 'GET' })}\n`
    )

    const { status, stdout, stderr } = runCheckWith(['--logs', directory])

    assert.equal(status, 1)
    assert.equal(stdout, '')
    assert.equal(
      stderr,
      'flat-key.log:1 "Request received": dropped http.request.method\n'
    )
  })

  test('Should check ../../target/ecs-logs when --logs is absent', () => {
    const root = mkdtempSync(join(tmpdir(), 'run-check-'))
    writeKeptLineTo(join(root, 'target', 'ecs-logs'))
    const workingDirectory = join(root, 'a', 'b')
    mkdirSync(workingDirectory, { recursive: true })

    const { status, stdout } = runCheckWith([], { cwd: workingDirectory })

    assert.equal(status, 0)
    assert.equal(stdout, SUMMARY_OF_ONE_LINE)
  })
})
