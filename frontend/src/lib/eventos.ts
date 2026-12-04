import type { EventoResponse, TipoEvento } from '@/api/types'
import { mensagemMotivoRejeicao } from './errorMessages'
import { formatarMoeda } from './format'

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

export type OrigemEvento = EventoResponse['origem']

/** Tipos de evento traduzidos (EventTimeline). O teste falha se o schema ganhar um tipo sem tradução. */
export const TIPOS_EVENTO: Record<TipoEvento, string> = {
  OPERACAO_SOLICITADA: 'Portabilidade solicitada',
  REQUISICAO_DUPLICADA_IGNORADA: 'Solicitação repetida reconhecida (idempotência)',
  ENVIO_TENTATIVA_FALHOU: 'Tentativa de envio à Central falhou',
  ENVIO_ACEITO: 'Central aceitou a solicitação',
  ENVIO_FALHOU_DEFINITIVO: 'Envio à Central falhou em definitivo',
  CONSULTA_FALHOU: 'Consulta à Central falhou',
  OPERACAO_CONFIRMADA: 'Central confirmou a portabilidade',
  OPERACAO_REJEITADA: 'Central rejeitou a portabilidade',
  CONTA_RECEBIMENTO_ATUALIZADA: 'Conta de recebimento atualizada',
  OPERACAO_EXPIRADA: 'Prazo de consulta esgotado',
  REENVIO_SOLICITADO: 'Reenvio solicitado pelo usuário',
  RECONSULTA_SOLICITADA: 'Nova consulta solicitada pelo usuário',
}

export const ORIGENS: Record<OrigemEvento, string> = {
  USUARIO: 'usuário',
  SISTEMA: 'sistema',
  CENTRAL: 'Central de Convênios',
}

/** Rótulo curto dos tipos de erro de integração (o texto longo fica no alerta, D59). */
const ERRO_CURTO: Record<string, string> = {
  CENTRAL_INDISPONIVEL: 'Central indisponível',
  CENTRAL_TIMEOUT: 'Central não respondeu a tempo',
  CENTRAL_RESPOSTA_INVALIDA: 'resposta inválida da Central',
  CENTRAL_ERRO_CLIENTE: 'Central recusou a requisição',
}

function erroCurto(erro: ErroDaTrilha | null): string {
  if (!erro) return 'erro desconhecido'
  if (erro.tipo.startsWith('CENTRAL_REJEICAO:')) return `recusada: ${erro.tipo.slice('CENTRAL_REJEICAO:'.length)}`
  const rotulo = ERRO_CURTO[erro.tipo] ?? erro.tipo
  return erro.httpStatus ? `${rotulo} (HTTP ${erro.httpStatus})` : rotulo
}

const texto = (x: unknown) => (typeof x === 'string' ? x : null)
const lista = (x: unknown) => (Array.isArray(x) ? x : [])

/** Resumo legível do `detalhe` (o JSON completo fica no "Ver retorno"). Null quando o tipo já diz tudo. */
export function resumoDoDetalhe(evento: EventoResponse): string | null {
  const d = comoMapa(evento.detalhe) ?? {}
  switch (evento.tipo) {
    case 'OPERACAO_SOLICITADA': {
      const partes = [`${lista(d.parcelas).length} parcela(s)`]
      if (typeof d.valorTotal === 'number') partes.push(formatarMoeda(d.valorTotal))
      if (texto(d.contaMascarada)) partes.push(`conta ${d.contaMascarada}`)
      return partes.join(' · ')
    }
    case 'ENVIO_TENTATIVA_FALHOU':
    case 'CONSULTA_FALHOU':
      return `Tentativa ${typeof d.tentativa === 'number' ? d.tentativa : '?'} · ${erroCurto(comoErro(d.erro))}`
    case 'ENVIO_FALHOU_DEFINITIVO':
      return `Tentativas esgotadas · ${erroCurto(comoErro(d.ultimoErro))}`
    case 'ENVIO_ACEITO':
      return d.replay === true
        ? `A Central já tinha esta Idempotency-Key (replay=true) e devolveu o mesmo protocolo ${texto(d.protocolo) ?? ''}`
        : `Protocolo ${texto(d.protocolo) ?? '—'}`
    case 'OPERACAO_CONFIRMADA':
      return `Protocolo ${texto(d.protocolo) ?? '—'}`
    case 'OPERACAO_REJEITADA': {
      const motivo = texto(d.motivoRejeicao)
      const fase = d.fase === 'ENVIO' ? 'no envio' : d.fase === 'CONSULTA' ? 'na consulta' : null
      return [motivo ? mensagemMotivoRejeicao(motivo) : null, fase ? `(recusada ${fase})` : null]
        .filter(Boolean)
        .join(' ')
    }
    case 'CONTA_RECEBIMENTO_ATUALIZADA':
      return `${lista(d.parcelas).length} parcela(s) com recebimento na conta ${texto(d.contaMascarada) ?? '—'}`
    case 'REQUISICAO_DUPLICADA_IGNORADA':
      return 'Mesma Idempotency-Key: devolvida a operação já existente, sem criar outra'
    default:
      return null
  }
}
