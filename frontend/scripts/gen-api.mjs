// D52 — gera src/api/schema.d.ts a partir do OpenAPI do backend.
// Com o backend no ar (API_DOCS_URL), atualiza o snapshot versionado frontend/openapi.json; sem ele, usa o snapshot.
// `--offline` nunca consulta o backend (usado no CI para conferir que schema.d.ts está em dia com o snapshot).
import { execFileSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const raiz = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const snapshot = resolve(raiz, 'openapi.json')
const saida = resolve(raiz, 'src/api/schema.d.ts')
const url = process.env.API_DOCS_URL ?? 'http://localhost:8080/v3/api-docs'
const offline = process.argv.includes('--offline')

/** Chaves de objeto em ordem alfabética: diff estável no snapshot. Arrays mantêm a ordem (enums, required). */
function ordenar(valor) {
  if (Array.isArray(valor)) return valor.map(ordenar)
  if (valor && typeof valor === 'object') {
    return Object.fromEntries(Object.keys(valor).sort().map((k) => [k, ordenar(valor[k])]))
  }
  return valor
}

if (!offline) {
  try {
    const resposta = await fetch(url, { signal: AbortSignal.timeout(5000) })
    if (!resposta.ok) throw new Error(`HTTP ${resposta.status}`)
    const doc = await resposta.json()
    delete doc.servers // traz a porta do processo; não é contrato (o OpenApiSnapshotTest também ignora)
    writeFileSync(snapshot, JSON.stringify(ordenar(doc), null, 2) + '\n')
    console.log(`gen:api: snapshot atualizado a partir de ${url}`)
  } catch (erro) {
    console.warn(`gen:api: backend indisponível em ${url} (${erro.message}); usando o snapshot openapi.json`)
  }
}

JSON.parse(readFileSync(snapshot, 'utf8')) // falha cedo se o snapshot estiver corrompido
execFileSync(process.execPath, [resolve(raiz, 'node_modules/openapi-typescript/bin/cli.js'), snapshot, '-o', saida], {
  stdio: 'inherit',
})
