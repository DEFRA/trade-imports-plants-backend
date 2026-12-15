import { SERVICE_NAME } from '../../src/check-log-directory.js'

export const SERVICE = { serviceName: SERVICE_NAME, serviceVersion: 'test' }

export const lineWith = (fields) =>
  JSON.stringify({
    '@timestamp': '2026-12-04T10:00:00.000Z',
    'log.level': 'INFO',
    message: 'Request received',
    'ecs.version': '1.2.0',
    'service.name': SERVICE_NAME,
    event: { dataset: SERVICE_NAME },
    ...fields
  })
