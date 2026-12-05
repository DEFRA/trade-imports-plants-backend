import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'

import { checkLogs } from './check-logs.js'

const logFilesIn = (directory) =>
  readdirSync(directory)
    .filter((name) => name.endsWith('.log'))
    .sort()
    .map((name) => ({
      source: name,
      lines: readFileSync(join(directory, name), 'utf8').split('\n')
    }))

/**
 * Checks every `.log` file in a directory with CDP's log pipeline.
 *
 * @param {string} directory - the directory the tests wrote their log lines to
 * @returns {{ exitCode: number, messages: string[] }} 1 and the problems when
 *   a line is not kept whole or no line was checked, otherwise 0 and a summary
 */
export const checkLogDirectory = (directory) => {
  if (!existsSync(directory)) {
    return { exitCode: 1, messages: [`No log directory at ${directory}`] }
  }
  const { checked, problems } = checkLogs(logFilesIn(directory), {
    serviceName: 'trade-imports-plants-backend',
    serviceVersion: 'test'
  })
  if (checked === 0) {
    return { exitCode: 1, messages: [`No log lines found in ${directory}`] }
  }
  if (problems.length > 0) {
    return { exitCode: 1, messages: problems }
  }
  return {
    exitCode: 0,
    messages: [`Log lines checked: ${checked}, all kept whole by CDP's log pipeline`]
  }
}
