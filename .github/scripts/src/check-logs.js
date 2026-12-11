import { createPipeline } from '@defra/cdp-log-pipeline'

const topLevelKeysOf = (text) => {
  const JSON_TOKENS = /"(?:[^"\\]|\\["\\/bfnrt]|\\u[0-9a-fA-F]{4})*"|[{}[\]:]/g
  const OPENERS = new Set(['{', '['])
  const CLOSERS = new Set(['}', ']'])
  const tokens = text.match(JSON_TOKENS) ?? []
  let depth = 0
  const keys = []
  tokens.forEach((token, index) => {
    depth += Number(OPENERS.has(token)) - Number(CLOSERS.has(token))
    const isKeyOfTopLevelObject =
      depth === 1 && !OPENERS.has(token) && tokens[index + 1] === ':'
    if (isKeyOfTopLevelObject) {
      keys.push(JSON.parse(token))
    }
  })
  return keys
}

const repeatedTopLevelKeysOf = (text) => {
  const keys = topLevelKeysOf(text)
  return keys.filter((key, index) => keys.indexOf(key) !== index)
}

const lineLabelOf = (text) => {
  try {
    const { message } = JSON.parse(text)
    return typeof message === 'string' ? message : text
  } catch {
    return text
  }
}

const problemsOfLine = (processLine, text) => {
  const droppedPathsThatAreNotProblems = new Set([
    'event/dataset',
    'temp_log/logger'
  ])
  const outcomesThatNeedNoCheck = ['health-check', 'audit']
  const { outcome, errors = [], report } = processLine(text)
  const repeatedKeys = repeatedTopLevelKeysOf(text).map(
    (key) => `repeated key ${key}`
  )
  if (outcome === 'indexed') {
    const dropped = (report?.dropped ?? [])
      .filter((path) => !droppedPathsThatAreNotProblems.has(path))
      .map((path) => `dropped ${path}`)
    return [...dropped, ...repeatedKeys]
  }
  if (outcomesThatNeedNoCheck.includes(outcome)) {
    return []
  }
  return [
    `not indexed, ${outcome}`,
    ...errors.map((error) => `rejected, ${error}`),
    ...repeatedKeys
  ]
}

/**
 * Runs each line that starts with `{` through CDP's log pipeline. A line that
 * does not start with `{` is not checked and is not counted.
 *
 * @param {Array<{ source: string, lines: string[] }>} files - the log files
 *   to check, each with the source it is reported under
 * @param {{ serviceName: string, serviceVersion: string }} service
 * @returns {{ checked: number, problems: string[] }} how many lines were
 *   checked, and one entry for each reason CDP would not keep a line whole:
 *   the line's source and number, its message and the reason
 */
export const checkLogs = (files, service) => {
  const processLine = createPipeline(service)
  let checked = 0
  const problems = []
  for (const { source, lines } of files) {
    lines.forEach((text, index) => {
      if (!text.startsWith('{')) {
        return
      }
      checked += 1
      for (const problem of problemsOfLine(processLine, text)) {
        problems.push(
          `${source}:${index + 1} "${lineLabelOf(text)}": ${problem}`
        )
      }
    })
  }
  return { checked, problems }
}
