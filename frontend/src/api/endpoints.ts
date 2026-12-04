import { apiFetch, requisitar } from './client'
import type {
  AgendaConsultada,
  AutorizacaoRequest,
  AutorizacaoResponse,
  Convenio,
  ItemCarteira,
  OperacaoRequest,
  OperacaoResponse,
  PaginaOperacoes,
  StatusOperacao,
} from './types'

const id = encodeURIComponent

export const listarConvenios = () => apiFetch<Convenio[]>('/convenios')

export const listarAutorizacoes = (beneficiarioId: string) =>
  apiFetch<AutorizacaoResponse[]>(`/autorizacoes?beneficiarioId=${id(beneficiarioId)}`)

/** 201 = nova; 200 = já existia (spec 05). */
export const registrarAutorizacao = (req: AutorizacaoRequest) =>
  requisitar<AutorizacaoResponse>('/autorizacoes', {
    method: 'POST',
    corpo: req,
  })

export const consultarAgenda = (beneficiarioId: string) =>
  apiFetch<AgendaConsultada>(`/beneficiarios/${id(beneficiarioId)}/agenda`)

/** 202 = nova; 200 + `Idempotent-Replayed: true` = replay (spec 05). A chave vem de fora (D57). */
export const criarOperacao = (req: OperacaoRequest, idempotencyKey: string) =>
  requisitar<OperacaoResponse>('/operacoes', {
    method: 'POST',
    corpo: req,
    headers: { 'Idempotency-Key': idempotencyKey },
  })

export const detalharOperacao = (operacaoId: string) => apiFetch<OperacaoResponse>(`/operacoes/${id(operacaoId)}`)

/** Só em FALHA_ENVIO → 202 (status SOLICITADA); outro status → 409 ACAO_NAO_PERMITIDA. */
export const reenviarOperacao = (operacaoId: string) =>
  apiFetch<OperacaoResponse>(`/operacoes/${id(operacaoId)}/reenvio`, {
    method: 'POST',
  })

/** Só em EXPIRADA → 202 (status PENDENTE); outro status → 409 ACAO_NAO_PERMITIDA. */
export const reconsultarOperacao = (operacaoId: string) =>
  apiFetch<OperacaoResponse>(`/operacoes/${id(operacaoId)}/reconsulta`, {
    method: 'POST',
  })

export interface FiltroOperacoes {
  beneficiarioId: string
  status: StatusOperacao[]
  page: number
  size: number
}

/** `status` vai repetido (`status=A&status=B`); beneficiário vazio = todos (spec 05). */
export const listarOperacoes = (f: FiltroOperacoes) => {
  const params = new URLSearchParams()
  if (f.beneficiarioId) params.set('beneficiarioId', f.beneficiarioId)
  for (const s of f.status) params.append('status', s)
  params.set('page', String(f.page))
  params.set('size', String(f.size))
  return apiFetch<PaginaOperacoes>(`/operacoes?${params}`)
}

export const consultarCarteira = (beneficiarioId: string) =>
  apiFetch<ItemCarteira[]>(`/carteira?beneficiarioId=${id(beneficiarioId)}`)
