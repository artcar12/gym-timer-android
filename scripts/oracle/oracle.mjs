// Derived-data oracle (doc-1 test oracle). Generates a synthetic export fixture and runs the PWA's own
// derive.ts over it with TZ=America/New_York, writing the per-day, per-exercise counts the Android port must
// reproduce (WorkoutRepositoryTest, "day summaries match the PWA oracle"). No real workout data.
//
// Usage (Node 24, type stripping): TZ=America/New_York node scripts/oracle/oracle.mjs [path/to/gym-timer]
import { writeFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

if (process.env.TZ !== 'America/New_York') throw new Error('run with TZ=America/New_York')
const pwa = resolve(process.argv[2] ?? '../gym-timer')
const { daySummaries } = await import(pathToFileURL(`${pwa}/src/data/derive.ts`).href)
const { serializeExport } = await import(pathToFileURL(`${pwa}/src/data/export.ts`).href)

let seed = 20261201
const rand = () => ((seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648)

const exercises = ['Bench press', 'Squat', 'Deadlift', 'Overhead press', 'Row'].map((name, i) => ({
  id: `ex-${i + 1}`,
  name,
  lastUsed: Date.UTC(2026, 10, 20, 12, 0, 0) + i * 1000,
}))
const sets = []
const add = (ms, ex) => sets.push({ id: `set-${String(sets.length + 1).padStart(4, '0')}`, exerciseId: ex, startedAt: ms, durationS: 90 })

// Edges, as local New York times expressed in UTC epoch ms.
add(Date.UTC(2026, 2, 8, 4, 59, 59, 999), 'ex-1') // 2026-03-07 23:59:59.999 EST
add(Date.UTC(2026, 2, 8, 5, 0, 0, 0), 'ex-1') // 2026-03-08 00:00 EST
add(Date.UTC(2026, 2, 8, 6, 59, 0), 'ex-2') // 01:59 EST, just before the spring gap
add(Date.UTC(2026, 2, 8, 7, 0, 0), 'ex-2') // 03:00 EDT
add(Date.UTC(2026, 2, 9, 3, 59, 59, 999), 'ex-3') // 2026-03-08 23:59:59.999 EDT
add(Date.UTC(2026, 2, 9, 4, 0, 0), 'ex-3') // 2026-03-09 00:00 EDT
add(Date.UTC(2026, 10, 1, 5, 30, 0), 'ex-4') // 2026-11-01 01:30 EDT (first)
add(Date.UTC(2026, 10, 1, 6, 30, 0), 'ex-4') // 2026-11-01 01:30 EST (second)
add(Date.UTC(2026, 10, 2, 4, 59, 59, 999), 'ex-5') // 2026-11-01 23:59:59.999 EST
add(Date.UTC(2026, 10, 2, 5, 0, 0), 'ex-5') // 2026-11-02 00:00 EST
add(Date.UTC(2026, 0, 1, 4, 59, 0), 'ex-1') // 2025-12-31 23:59 EST
// Spread over two windows around the DST changes.
for (const start of [Date.UTC(2026, 1, 20), Date.UTC(2026, 9, 15)]) {
  for (let i = 0; i < 120; i++) {
    add(start + Math.floor(rand() * 35 * 86400000), `ex-${1 + Math.floor(rand() * 5)}`)
  }
}

const out = resolve(import.meta.dirname, '../../app/src/test/resources/oracle')
// Written by the PWA's own exporter, so it is exactly what the PWA would export.
writeFileSync(`${out}/fixture.json`, serializeExport(exercises, sets, Date.parse('2026-12-01T00:00:00.000Z')))
writeFileSync(`${out}/expected.json`, JSON.stringify(daySummaries(sets, exercises), null, 2) + '\n')
console.log(`${sets.length} sets, ${daySummaries(sets, exercises).length} days`)
