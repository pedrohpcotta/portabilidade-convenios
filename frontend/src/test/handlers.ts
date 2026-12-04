import { http, HttpResponse } from 'msw'
import { API_URL } from '@/api/client'
import agenda from './fixtures/agenda.json'
import autorizacaoCriada from './fixtures/autorizacao-criada.json'
import autorizacoes from './fixtures/autorizacoes.json'
import configuracao from './fixtures/configuracao.json'
import convenios from './fixtures/convenios.json'

/** URL absoluta de um caminho da API (mesma base do client). */
export const url = (caminho: string) => `${API_URL}${caminho}`

/** ProblemDetail com o Content-Type real do backend. */
export const problema = <T extends { status: number }>(corpo: T) =>
  HttpResponse.json(corpo, { status: corpo.status, headers: { 'Content-Type': 'application/problem+json' } })

export const handlersPadrao = [
  http.get(url('/configuracao'), () => HttpResponse.json(configuracao)),
  http.get(url('/convenios'), () => HttpResponse.json(convenios)),
  http.get(url('/autorizacoes'), () => HttpResponse.json(autorizacoes)),
  http.post(url('/autorizacoes'), () => HttpResponse.json(autorizacaoCriada, { status: 201 })),
  http.get(url('/beneficiarios/:id/agenda'), () => HttpResponse.json(agenda)),
]
