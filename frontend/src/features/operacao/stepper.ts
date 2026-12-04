import type { OperacaoResponse } from '@/api/types'
import { faseDaRejeicao } from '@/lib/eventos'

export type EstadoPasso = 'concluido' | 'atual' | 'pendente' | 'erro' | 'alerta'

export interface Passo {
  id: 'solicitada' | 'enviada' | 'confirmada' | 'conta'
  rotulo: string
  estado: EstadoPasso
  descricao?: string
}

const ROTULOS: Record<Passo['id'], string> = {
  solicitada: 'Solicitada',
  enviada: 'Enviada à Central',
  confirmada: 'Confirmada pela Central',
  conta: 'Conta de recebimento atualizada',
}

type Estados = [EstadoPasso, EstadoPasso, EstadoPasso, EstadoPasso]

/** D60: 4 passos; o estado sai do status + a fase do último OPERACAO_REJEITADA. */
export function passosDoStepper(op: Pick<OperacaoResponse, 'status' | 'protocolo' | 'eventos'>): Passo[] {
  const desc: Partial<Record<Passo['id'], string>> = {}
  if (op.protocolo) desc.enviada = `Protocolo ${op.protocolo}`

  let estados: Estados
  switch (op.status) {
    case 'SOLICITADA':
      estados = ['concluido', 'atual', 'pendente', 'pendente']
      break
    case 'PENDENTE':
      estados = ['concluido', 'concluido', 'atual', 'pendente']
      break
    case 'CONFIRMADA':
      estados = ['concluido', 'concluido', 'concluido', 'atual']
      break
    case 'CONCLUIDA':
      estados = ['concluido', 'concluido', 'concluido', 'concluido']
      break
    case 'FALHA_ENVIO':
      estados = ['concluido', 'alerta', 'pendente', 'pendente']
      desc.enviada = 'Falha no envio: tentativas esgotadas'
      break
    case 'EXPIRADA':
      estados = ['concluido', 'concluido', 'alerta', 'pendente']
      desc.confirmada = 'Sem resposta no prazo'
      break
    case 'REJEITADA': {
      // Sem a fase na trilha, o protocolo diz em que etapa a Central recusou.
      const fase = faseDaRejeicao(op.eventos) ?? (op.protocolo ? 'CONSULTA' : 'ENVIO')
      if (fase === 'ENVIO') {
        estados = ['concluido', 'erro', 'pendente', 'pendente']
        desc.enviada = 'Recusada pela Central no envio'
      } else {
        estados = ['concluido', 'concluido', 'erro', 'pendente']
        desc.confirmada = 'Rejeitada pela Central na consulta'
      }
      break
    }
  }

  return (Object.keys(ROTULOS) as Passo['id'][]).map((id, i) => ({
    id,
    rotulo: ROTULOS[id],
    estado: estados[i],
    ...(desc[id] ? { descricao: desc[id] } : {}),
  }))
}
