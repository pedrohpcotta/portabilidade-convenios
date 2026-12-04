import type { ErroDeCampo, ProblemDetail } from './types'

export const API_URL: string = import.meta.env.VITE_API_URL ?? 'http://localhost:8080/api/v1'

export interface DadosApiError {
  status: number
  code: string | undefined
  title: string
  detail: string | undefined
  correlationId: string
  errors: ErroDeCampo[]
}

export class ApiError extends Error implements DadosApiError {
  readonly status: number
  readonly code: string | undefined
  readonly title: string
  readonly detail: string | undefined
  readonly correlationId: string
  readonly errors: ErroDeCampo[]

  constructor(dados: DadosApiError) {
    super(dados.detail ?? dados.title)
    this.name = 'ApiError'
    this.status = dados.status
    this.code = dados.code
    this.title = dados.title
    this.detail = dados.detail
    this.correlationId = dados.correlationId
    this.errors = dados.errors
  }
}

export interface OpcoesRequisicao {
  method?: 'GET' | 'POST'
  corpo?: unknown
  headers?: Record<string, string>
  signal?: AbortSignal
}

export interface RespostaApi<T> {
  dados: T
  status: number
  headers: Headers
}

/**
 * Wrapper de fetch da API (spec 07 §Camada de API): `X-Correlation-Id` novo por requisição, JSON no corpo, e erro HTTP
 * ou de rede como {@link ApiError}. Só este módulo chama `fetch`.
 */
export async function requisitar<T>(caminho: string, opcoes: OpcoesRequisicao = {}): Promise<RespostaApi<T>> {
  const correlationId = crypto.randomUUID()
  const headers: Record<string, string> = { 'X-Correlation-Id': correlationId, ...opcoes.headers }
  if (opcoes.corpo !== undefined) headers['Content-Type'] = 'application/json'

  let resposta: Response
  try {
    resposta = await fetch(`${API_URL}${caminho}`, {
      method: opcoes.method ?? 'GET',
      headers,
      body: opcoes.corpo === undefined ? undefined : JSON.stringify(opcoes.corpo),
      signal: opcoes.signal,
    })
  } catch (erro) {
    if (erro instanceof DOMException && erro.name === 'AbortError') throw erro
    throw new ApiError({
      status: 0,
      code: 'REDE_INDISPONIVEL',
      title: 'Sem conexão com o servidor',
      detail: undefined,
      correlationId,
      errors: [],
    })
  }

  if (!resposta.ok) throw await erroDaResposta(resposta, correlationId)
  const texto = await resposta.text()
  return { dados: (texto ? JSON.parse(texto) : undefined) as T, status: resposta.status, headers: resposta.headers }
}

/** Lê o ProblemDetail (RFC 9457); corpo que não é JSON vira um erro sem `code`. */
async function erroDaResposta(resposta: Response, enviado: string): Promise<ApiError> {
  const doHeader = resposta.headers.get('X-Correlation-Id')
  let corpo: Partial<ProblemDetail> = {}
  try {
    const lido: unknown = JSON.parse(await resposta.text())
    if (lido && typeof lido === 'object') corpo = lido as Partial<ProblemDetail>
  } catch {
    // corpo vazio ou não-JSON (proxy, página de erro): segue só com o status
  }
  return new ApiError({
    status: resposta.status,
    code: corpo.code,
    title: corpo.title ?? `Erro HTTP ${resposta.status}`,
    detail: corpo.detail,
    correlationId: corpo.correlationId ?? doHeader ?? enviado,
    errors: corpo.errors ?? [],
  })
}

export async function apiFetch<T>(caminho: string, opcoes: OpcoesRequisicao = {}): Promise<T> {
  return (await requisitar<T>(caminho, opcoes)).dados
}
