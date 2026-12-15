import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'

import { checkLogs } from './check-logs.js'

/**
 * Names the service a log-check package belongs to.
 *
 * @param {string} packageName - the package's name, ending in `-log-check`
 * @returns {string} the package name without that ending
 */
export const serviceNameOf = (packageName) =>
  packageName.replace(/-log-check$/, '')

export const SERVICE_NAME = serviceNameOf(
  JSON.parse(readFileSync(new URL('../package.json', import.meta.url), 'utf8'))
    .name
)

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
 *   the directory is missing, holds no line to check or holds a line CDP would
 *   not keep whole; otherwise 0 and a summary
 */
export const checkLogDirectory = (directory) => {
  if (!existsSync(directory)) {
    return { exitCode: 1, messages: [`No log directory at ${directory}`] }
  }
  const { checked, problems } = checkLogs(logFilesIn(directory), {
    serviceName: SERVICE_NAME,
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
