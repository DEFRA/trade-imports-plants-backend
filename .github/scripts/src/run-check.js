import { resolve } from 'node:path'

import { checkLogDirectory } from './check-log-directory.js'

const logDirectoryFrom = (args) => {
  const DEFAULT_LOG_DIRECTORY = 'target/ecs-logs'
  const repoRoot = resolve(import.meta.dirname, '../../..')
  const logsFlagIndex = args.indexOf('--logs')
  if (logsFlagIndex === -1) {
    return resolve(repoRoot, DEFAULT_LOG_DIRECTORY)
  }
  const directory = args[logsFlagIndex + 1]
  if (directory === undefined || directory.startsWith('--')) {
    return undefined
  }
  return resolve(process.env.INIT_CWD ?? process.cwd(), directory)
}

const logDirectory = logDirectoryFrom(process.argv.slice(2))
if (logDirectory === undefined) {
  process.stderr.write('--logs needs a directory\n')
  process.exitCode = 1
} else {
  const { exitCode, messages } = checkLogDirectory(logDirectory)
  const output = exitCode === 0 ? process.stdout : process.stderr

  output.write(`${messages.join('\n')}\n`)
  process.exitCode = exitCode
}
