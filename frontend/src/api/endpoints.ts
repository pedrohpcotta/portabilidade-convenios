import { apiFetch, requisitar } from './client'
import type { AgendaConsultada, AutorizacaoRequest, AutorizacaoResponse, Convenio } from './types'

const id = encodeURIComponent

export const listarConvenios = () => apiFetch<Convenio[]>('/convenios')

export const listarAutorizacoes = (beneficiarioId: string) =>
  apiFetch<AutorizacaoResponse[]>(`/autorizacoes?beneficiarioId=${id(beneficiarioId)}`)

/** 201 = nova; 200 = já existia (spec 05). */
export const registrarAutorizacao = (req: AutorizacaoRequest) =>
  requisitar<AutorizacaoResponse>('/autorizacoes', { method: 'POST', corpo: req })

export const consultarAgenda = (beneficiarioId: string) =>
  apiFetch<AgendaConsultada>(`/beneficiarios/${id(beneficiarioId)}/agenda`)
