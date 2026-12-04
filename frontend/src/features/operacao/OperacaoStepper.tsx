import { AlertTriangle, Check, Circle, Loader2, X } from 'lucide-react'
import type { OperacaoResponse } from '@/api/types'
import { cn } from '@/lib/utils'
import { passosDoStepper, type EstadoPasso } from './stepper'

const VISUAL: Record<EstadoPasso, { texto: string; icone: typeof Check; classe: string }> = {
  concluido: {
    texto: 'Concluído',
    icone: Check,
    classe: 'border-emerald-600 bg-emerald-600 text-white',
  },
  atual: {
    texto: 'Em andamento',
    icone: Loader2,
    classe: 'border-amber-500 text-amber-600',
  },
  pendente: {
    texto: 'Aguardando',
    icone: Circle,
    classe: 'border-muted-foreground/40 text-muted-foreground/60',
  },
  erro: {
    texto: 'Falhou',
    icone: X,
    classe: 'border-red-600 bg-red-600 text-white',
  },
  alerta: {
    texto: 'Atenção',
    icone: AlertTriangle,
    classe: 'border-orange-500 bg-orange-500 text-white',
  },
}

/** D60: Solicitada → Enviada à Central → Confirmada → Conta atualizada. Estado em texto, não só em cor. */
export function OperacaoStepper({ operacao }: { operacao: OperacaoResponse }) {
  const passos = passosDoStepper(operacao)
  const destaque = passos.findIndex((p) => p.estado === 'atual' || p.estado === 'erro' || p.estado === 'alerta')

  return (
    <ol aria-label="Andamento da operação" className="grid gap-4 sm:grid-cols-4">
      {passos.map((p, i) => {
        const v = VISUAL[p.estado]
        const Icone = v.icone
        return (
          <li key={p.id} aria-current={i === destaque ? 'step' : undefined} className="flex items-start gap-2">
            <span
              className={cn('mt-0.5 flex size-6 shrink-0 items-center justify-center rounded-full border-2', v.classe)}
              aria-hidden="true"
            >
              <Icone className={cn('size-3.5', p.estado === 'atual' && 'animate-spin')} />
            </span>
            <span className="text-sm">
              <span className="block font-medium">{p.rotulo}</span>
              <span className="block text-xs text-muted-foreground">{v.texto}</span>
              {p.descricao && <span className="block text-xs break-all">{p.descricao}</span>}
            </span>
          </li>
        )
      })}
    </ol>
  )
}
