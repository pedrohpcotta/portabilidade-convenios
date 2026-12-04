import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { server } from '@/test/server'
import { problema, url } from '@/test/handlers'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import problem400 from '@/test/fixtures/problem-400-validacao.json'
import { ApiError, apiFetch, requisitar } from './client'

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/

async function capturarErro(promessa: Promise<unknown>): Promise<ApiError> {
  try {
    await promessa
  } catch (e) {
    expect(e).toBeInstanceOf(ApiError)
    return e as ApiError
  }
  throw new Error('deveria ter lançado ApiError')
}

describe('client da API', () => {
  it('devolve o corpo JSON em caso de sucesso', async () => {
    server.use(http.get(url('/convenios'), () => HttpResponse.json([{ convenioId: 'CONV-001', nome: 'X' }])))

    await expect(apiFetch('/convenios')).resolves.toEqual([{ convenioId: 'CONV-001', nome: 'X' }])
  })

  it('expõe status e headers da resposta para quem precisa (201/200, Idempotent-Replayed)', async () => {
    server.use(
      http.post(url('/autorizacoes'), () =>
        HttpResponse.json({ id: '1' }, { status: 200, headers: { 'Idempotent-Replayed': 'true' } }),
      ),
    )

    const r = await requisitar('/autorizacoes', { method: 'POST', corpo: {} })

    expect(r.status).toBe(200)
    expect(r.headers.get('Idempotent-Replayed')).toBe('true')
    expect(r.dados).toEqual({ id: '1' })
  })

  it('transforma o ProblemDetail real de 503 em ApiError', async () => {
    server.use(http.get(url('/beneficiarios/:id/agenda'), () => problema(problem503)))

    const erro = await capturarErro(apiFetch('/beneficiarios/1/agenda'))

    expect(erro.status).toBe(503)
    expect(erro.code).toBe('CENTRAL_INDISPONIVEL')
    expect(erro.title).toBe(problem503.title)
    expect(erro.detail).toBe(problem503.detail)
    expect(erro.correlationId).toBe(problem503.correlationId)
    expect(erro.errors).toEqual([])
  })

  it('traz os erros de campo do ProblemDetail de VALIDACAO', async () => {
    server.use(http.post(url('/operacoes'), () => problema(problem400)))

    const erro = await capturarErro(apiFetch('/operacoes', { method: 'POST', corpo: {} }))

    expect(erro.status).toBe(400)
    expect(erro.code).toBe('VALIDACAO')
    expect(erro.errors).toEqual(problem400.errors)
  })

  it('erro de rede vira ApiError com status 0 e code REDE_INDISPONIVEL', async () => {
    server.use(http.get(url('/convenios'), () => HttpResponse.error()))

    const erro = await capturarErro(apiFetch('/convenios'))

    expect(erro.status).toBe(0)
    expect(erro.code).toBe('REDE_INDISPONIVEL')
    expect(erro.correlationId).toMatch(UUID)
  })

  it('corpo que não é ProblemDetail vira ApiError sem code, com o correlationId do header', async () => {
    server.use(
      http.get(url('/convenios'), () =>
        new HttpResponse('<html>erro</html>', {
          status: 500,
          headers: { 'Content-Type': 'text/html', 'X-Correlation-Id': 'corr-do-header' },
        }),
      ),
    )

    const erro = await capturarErro(apiFetch('/convenios'))

    expect(erro.status).toBe(500)
    expect(erro.code).toBeUndefined()
    expect(erro.correlationId).toBe('corr-do-header')
  })

  it('envia um X-Correlation-Id UUID novo em cada requisição', async () => {
    const enviados: (string | null)[] = []
    server.use(
      http.get(url('/convenios'), ({ request }) => {
        enviados.push(request.headers.get('X-Correlation-Id'))
        return HttpResponse.json([])
      }),
    )

    await apiFetch('/convenios')
    await apiFetch('/convenios')

    expect(enviados).toHaveLength(2)
    expect(enviados[0]).toMatch(UUID)
    expect(enviados[1]).toMatch(UUID)
    expect(enviados[0]).not.toBe(enviados[1])
  })

  it('manda Content-Type JSON só quando há corpo, e o corpo serializado', async () => {
    const vistos: { tipo: string | null; corpo: unknown }[] = []
    server.use(
      http.get(url('/convenios'), ({ request }) => {
        vistos.push({ tipo: request.headers.get('Content-Type'), corpo: null })
        return HttpResponse.json([])
      }),
      http.post(url('/autorizacoes'), async ({ request }) => {
        vistos.push({ tipo: request.headers.get('Content-Type'), corpo: await request.json() })
        return HttpResponse.json({}, { status: 201 })
      }),
    )

    await apiFetch('/convenios')
    await apiFetch('/autorizacoes', { method: 'POST', corpo: { aceiteTermo: true } })

    expect(vistos).toEqual([
      { tipo: null, corpo: null },
      { tipo: 'application/json', corpo: { aceiteTermo: true } },
    ])
  })

  it('repassa headers extras (Idempotency-Key)', async () => {
    let chave: string | null = null
    server.use(
      http.post(url('/operacoes'), ({ request }) => {
        chave = request.headers.get('Idempotency-Key')
        return HttpResponse.json({}, { status: 202 })
      }),
    )

    await apiFetch('/operacoes', { method: 'POST', corpo: {}, headers: { 'Idempotency-Key': 'k-1' } })

    expect(chave).toBe('k-1')
  })
})
