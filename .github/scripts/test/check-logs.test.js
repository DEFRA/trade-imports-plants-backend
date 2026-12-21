import assert from 'node:assert/strict'
import { describe, test } from 'node:test'

import { checkLogs } from '../src/check-logs.js'
import { lineWith, SERVICE } from './support/ecs-line.js'

const checkOne = (text) =>
  checkLogs([{ source: 'unit.log', lines: [text] }], SERVICE)

describe('checkLogs', () => {
  test('Should find no problem in a line of nested fields CDP keeps', () => {
    const { checked, problems } = checkOne(
      lineWith({
        http: {
          request: { method: 'GET' },
          response: { status_code: 200 }
        },
        url: { path: '/notifications' },
        tenant: { id: '5900002' },
        event: { reference: 'GBN-AG-26-ABC001' }
      })
    )

    assert.equal(checked, 1)
    assert.deepEqual(problems, [])
  })

  test('Should name the flat path CDP drops, with the line it is on', () => {
    const { problems } = checkLogs(
      [
        {
          source: 'flat-key.log',
          lines: [lineWith({ 'http.request.method': 'GET' })]
        }
      ],
      SERVICE
    )

    assert.deepEqual(problems, [
      'flat-key.log:1 "Request received": dropped http.request.method'
    ])
  })

  test('Should name a line CDP rejects for a value of the wrong type', () => {
    const { problems } = checkOne(
      lineWith({ http: { response: { status_code: 'OK' } } })
    )

    assert.deepEqual(problems, [
      'unit.log:1 "Request received": not indexed, rejected',
      'unit.log:1 "Request received": rejected, http.response.status_code: expected long, got string "OK"'
    ])
  })

  test('Should not count the event dataset the encoder writes as dropped', () => {
    const { problems } = checkOne(lineWith({}))

    assert.deepEqual(problems, [])
  })

  test('Should not count the logger copy the pipeline makes as dropped', () => {
    const { problems } = checkOne(lineWith({ log: { logger: 'a.B' } }))

    assert.deepEqual(problems, [])
  })

  test('Should neither check nor count a line that does not start with {', () => {
    const { checked } = checkLogs(
      [{ source: 'unit.log', lines: ['', 'plain text'] }],
      SERVICE
    )

    assert.equal(checked, 0)
  })

  test('Should report a line that is not valid JSON', () => {
    const { checked, problems } = checkOne('{not json')

    assert.equal(checked, 1)
    assert.deepEqual(problems, ['unit.log:1 "{not json": dropped temp_log'])
  })

  test('Should report a line whose key holds an invalid escape', () => {
    const { problems } = checkOne('{"a\\xZ":1,"message":"m"}')

    assert.deepEqual(problems, [
      'unit.log:1 "{"a\\xZ":1,"message":"m"}": dropped temp_log'
    ])
  })

  test('Should report a line whose key holds a raw control character', () => {
    const { problems } = checkOne('{"a\tb":1,"message":"m"}')

    assert.deepEqual(problems, [
      'unit.log:1 "{"a\tb":1,"message":"m"}": dropped temp_log'
    ])
  })

  test('Should report a line with a stray colon', () => {
    const { problems } = checkOne('{"a"::1,"message":"m"}')

    assert.deepEqual(problems, [
      'unit.log:1 "{"a"::1,"message":"m"}": dropped temp_log'
    ])
  })

  test('Should quote the raw line, not undefined, for a JSON line with no message', () => {
    const text = '{"log.level":"INFO","http.request.method":"GET"}'

    const { problems } = checkOne(text)

    assert.deepEqual(problems, [
      `unit.log:1 "${text}": dropped http.request.method`
    ])
  })

  test('Should report a repeated top-level key together with the field CDP drops from the line', () => {
    const { problems } = checkOne('{"message":"Request received","a":1,"a":2}')

    assert.deepEqual(problems, [
      'unit.log:1 "Request received": dropped a',
      'unit.log:1 "Request received": repeated key a'
    ])
  })

  test('Should report a key written two ways as a repeated key', () => {
    const { problems } = checkOne(
      '{"message":"Request received","a":1,"\\u0061":2}'
    )

    assert.deepEqual(problems, [
      'unit.log:1 "Request received": dropped a',
      'unit.log:1 "Request received": repeated key a'
    ])
  })

  test('Should find no problem in a health check line', () => {
    const { problems } = checkOne(
      lineWith({
        http: { response: { status_code: 200 } },
        url: { path: '/health' }
      })
    )

    assert.deepEqual(problems, [])
  })

  test('Should find no problem in an audit line', () => {
    const { problems } = checkOne(
      lineWith({ 'log.level': 'audit', 'http.request.method': 'GET' })
    )

    assert.deepEqual(problems, [])
  })

  test('Should report a line whose raw text repeats a top-level key', () => {
    const { problems } = checkOne(
      '{"message":"Request received","log.level":"INFO","http":{"request":{"method":"GET"}},"http":{"response":{"status_code":200}}}'
    )

    assert.deepEqual(problems, [
      'unit.log:1 "Request received": repeated key http'
    ])
  })

  test('Should report a repeated top-level key together with the reason CDP does not index the line', () => {
    const { problems } = checkOne(
      '{"message":"Request received","log.level":"INFO","http":{"response":{"status_code":"OK"}},"http":{"response":{"status_code":"NO"}}}'
    )

    assert.deepEqual(problems, [
      'unit.log:1 "Request received": not indexed, rejected',
      'unit.log:1 "Request received": rejected, http.response.status_code: expected long, got string "NO"',
      'unit.log:1 "Request received": repeated key http'
    ])
  })
})
