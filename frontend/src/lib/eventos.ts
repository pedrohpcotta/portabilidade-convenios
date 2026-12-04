import type { EventoResponse } from '@/api/types'

export interface ErroDaTrilha {
  tipo: string
  mensagem: string | null
  httpStatus: number | null
}

type Mapa = Record<string, unknown>
const comoMapa = (x: unknown): Mapa | null => (x && typeof x === 'object' && !Array.isArray(x) ? (x as Mapa) : null)

/** O `detalhe` é um mapa livre: lê o erro de forma defensiva. */
function comoErro(x: unknown): ErroDaTrilha | null {
  const m = comoMapa(x)
  if (!m || typeof m.tipo !== 'string') return null
  return {
    tipo: m.tipo,
    mensagem: typeof m.mensagem === 'string' ? m.mensagem : null,
    httpStatus: typeof m.httpStatus === 'number' ? m.httpStatus : null,
  }
}

const ultimo = (eventos: readonly EventoResponse[], tipo: EventoResponse['tipo']) =>
  [...eventos].reverse().find((e) => e.tipo === tipo)

/** Fase do último OPERACAO_REJEITADA (`detalhe.fase`), ou null. */
export function faseDaRejeicao(eventos: readonly EventoResponse[]): 'ENVIO' | 'CONSULTA' | null {
  const fase = comoMapa(ultimo(eventos, 'OPERACAO_REJEITADA')?.detalhe)?.fase
  return fase === 'ENVIO' || fase === 'CONSULTA' ? fase : null
}

/** D59: `ultimoErro` do último ENVIO_FALHOU_DEFINITIVO ou, sem ele, o `erro` do último ENVIO_TENTATIVA_FALHOU. */
export function ultimoErroDeEnvio(eventos: readonly EventoResponse[]): ErroDaTrilha | null {
  const definitivo = ultimo(eventos, 'ENVIO_FALHOU_DEFINITIVO')
  if (definitivo) return comoErro(comoMapa(definitivo.detalhe)?.ultimoErro)
  return comoErro(comoMapa(ultimo(eventos, 'ENVIO_TENTATIVA_FALHOU')?.detalhe)?.erro)
}

/** D67: instável = não terminal e o último evento é uma tentativa que falhou (envio ou consulta). */
export function emInstabilidade(op: { terminal: boolean; eventos: readonly EventoResponse[] }): boolean {
  const tipo = op.eventos.at(-1)?.tipo
  return !op.terminal && (tipo === 'ENVIO_TENTATIVA_FALHOU' || tipo === 'CONSULTA_FALHOU')
}
