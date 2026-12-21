import assert from 'node:assert/strict'
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { describe, test } from 'node:test'

import {
  checkLogDirectory,
  SERVICE_NAME,
  serviceNameOf
} from '../src/check-log-directory.js'
import { lineWith } from './support/ecs-line.js'

const KEPT_LINE = lineWith({})

const FLAT_KEY_LINE = lineWith({ 'http.request.method': 'GET' })

const directoryHolding = (t, files) => {
  const directory = mkdtempSync(join(tmpdir(), 'ecs-logs-'))
  t.after(() => rmSync(directory, { recursive: true, force: true }))
  for (const [name, text] of Object.entries(files)) {
    writeFileSync(join(directory, name), text)
  }
  return directory
}

describe('serviceNameOf', () => {
  test('Should drop the log-check suffix from the package name', () => {
    assert.equal(
      serviceNameOf('trade-imports-example-log-check'),
      'trade-imports-example'
    )
  })

  test('Should drop only a suffix, not the same words inside the name', () => {
    assert.equal(
      serviceNameOf('trade-imports-log-check-example'),
      'trade-imports-log-check-example'
    )
  })

  test("Should name the service after this package's own name", () => {
    const { name } = JSON.parse(
      readFileSync(new URL('../package.json', import.meta.url), 'utf8')
    )

    assert.match(name, /-log-check$/)
    assert.equal(SERVICE_NAME, serviceNameOf(name))
  })
})

describe('checkLogDirectory', () => {
  test('Should pass a directory whose lines CDP keeps whole', (t) => {
    const result = checkLogDirectory(
      directoryHolding(t, { 'unit.log': `${KEPT_LINE}\n` })
    )

    assert.deepEqual(result, {
      exitCode: 0,
      messages: ["Log lines checked: 1, all kept whole by CDP's log pipeline"]
    })
  })

  test('Should fail and name the flat key in the line that holds it', (t) => {
    const result = checkLogDirectory(
      directoryHolding(t, { 'flat-key.log': `${FLAT_KEY_LINE}\n` })
    )

    assert.deepEqual(result, {
      exitCode: 1,
      messages: ['flat-key.log:1 "Request received": dropped http.request.method']
    })
  })

  test('Should read only the .log files in the directory', (t) => {
    const directory = directoryHolding(t, {
      'unit.log': `${KEPT_LINE}\n`,
      'notes.txt': `${FLAT_KEY_LINE}\nnot json\n`
    })

    assert.deepEqual(checkLogDirectory(directory), {
      exitCode: 0,
      messages: ["Log lines checked: 1, all kept whole by CDP's log pipeline"]
    })
  })

  test('Should name every failing file in name order', (t) => {
    const directory = directoryHolding(t, {
      'b.log': `${FLAT_KEY_LINE}\n`,
      'a.log': `${FLAT_KEY_LINE}\n`
    })

    assert.deepEqual(checkLogDirectory(directory), {
      exitCode: 1,
      messages: [
        'a.log:1 "Request received": dropped http.request.method',
        'b.log:1 "Request received": dropped http.request.method'
      ]
    })
  })

  test('Should fail when the directory holds no log lines', (t) => {
    const directory = directoryHolding(t, { 'unit.log': '\n' })

    assert.deepEqual(checkLogDirectory(directory), {
      exitCode: 1,
      messages: [`No log lines found in ${directory}`]
    })
  })

  test('Should fail when the directory does not exist', () => {
    const result = checkLogDirectory('/nonexistent/ecs-logs')

    assert.deepEqual(result, {
      exitCode: 1,
      messages: ['No log directory at /nonexistent/ecs-logs']
    })
  })
})
