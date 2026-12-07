import assert from 'node:assert/strict'

const api = new URL(process.argv[2] ?? 'http://127.0.0.1:8088')
assert(['127.0.0.1', 'localhost'].includes(api.hostname) && api.protocol === 'http:',
  'Ejecuta la demostración contra una instancia local con datos ficticios.')

function request(path, options) {
  return fetch(new URL(path, api), { signal: AbortSignal.timeout(8000), ...options })
}

const resources = await request('/api/v1/resources')
assert.equal(resources.status, 200)
const [room] = await resources.json()
const tomorrow = new Date(Date.now() - 5 * 3600000 + 86400000).toISOString().slice(0, 10)
const availability = await request(`/api/v1/resources/${room.id}/availability?date=${tomorrow}`)
assert.equal(availability.status, 200)
const before = await availability.json()
const [startsAt] = before.availableStarts
assert(startsAt, 'La sala de demostración necesita al menos un turno libre.')

const payload = JSON.stringify({ resourceId: room.id, startsAt })
const results = await Promise.all([1, 2].map(() => request('/api/v1/reservations', {
  method: 'POST', headers: { 'Content-Type': 'application/json' }, body: payload,
})))
assert.deepEqual(results.map(response => response.status).sort(), [201, 409])
const accepted = results.find(response => response.status === 201)
const followUp = await request(accepted.headers.get('location'))
assert.equal(followUp.status, 200)
const actual = await followUp.json()
assert.equal(actual.resourceId, room.id)
assert.equal(Date.parse(actual.startsAt), Date.parse(startsAt))
const after = await (await request(`/api/v1/resources/${room.id}/availability?date=${tomorrow}`)).json()
assert(!after.availableStarts.includes(startsAt))

console.log('Dos solicitudes simultáneas para un mismo turno')
console.log(`${room.name} · ${startsAt}`)
results.forEach((response, index) => console.log(`Solicitud ${index + 1}  →  HTTP ${response.status}`))
console.log('Resultado  →  una reserva consultable y el turno fuera de disponibilidad')
