import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, test } from 'node:test'
import { fileURLToPath } from 'node:url'

import { lineWith } from './support/ecs-line.js'

const RUN_CHECK = fileURLToPath(new URL('../src/run-check.js', import.meta.url))
const REPO_ROOT = fileURLToPath(new URL('../../..', import.meta.url))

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

  test("Should check the repo's target/ecs-logs when --logs is absent, whatever the working directory", () => {
    const workingDirectory = mkdtempSync(join(tmpdir(), 'run-check-'))

    const withoutLogs = runCheckWith([], { cwd: workingDirectory })
    const withRepoLogs = runCheckWith(
      ['--logs', join(REPO_ROOT, 'target', 'ecs-logs')],
      { cwd: workingDirectory }
    )

    assert.equal(withoutLogs.status, withRepoLogs.status)
    assert.equal(withoutLogs.stdout, withRepoLogs.stdout)
    assert.equal(withoutLogs.stderr, withRepoLogs.stderr)
  })

  test('Should resolve a relative --logs against the repo, not the working directory', () => {
    const workingDirectory = mkdtempSync(join(tmpdir(), 'run-check-'))

    const relativeToRepo = runCheckWith(['--logs', 'target/ecs-logs'], {
      cwd: workingDirectory
    })
    const absolute = runCheckWith(
      ['--logs', join(REPO_ROOT, 'target', 'ecs-logs')],
      { cwd: workingDirectory }
    )

    assert.equal(relativeToRepo.status, absolute.status)
    assert.equal(relativeToRepo.stdout, absolute.stdout)
    assert.equal(relativeToRepo.stderr, absolute.stderr)
  })
})
