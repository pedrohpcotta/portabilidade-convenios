import { Bot, Building2, User } from 'lucide-react'
import type { EventoResponse } from '@/api/types'
import { ORIGENS, resumoDoDetalhe, TIPOS_EVENTO, type OrigemEvento } from '@/lib/eventos'
import { formatarHora } from '@/lib/format'
import { STATUS_OPERACAO } from '@/lib/statusMapping'

const ICONES: Record<OrigemEvento, typeof User> = { USUARIO: User, SISTEMA: Bot, CENTRAL: Building2 }

/** Ordem cronológica; empate de instante pelo id (ordem de gravação na trilha append-only). */
const cronologica = (a: EventoResponse, b: EventoResponse) =>
  a.ocorridoEm === b.ocorridoEm ? a.id - b.id : a.ocorridoEm < b.ocorridoEm ? -1 : 1

function transicao(e: EventoResponse): string {
  const novo = STATUS_OPERACAO[e.statusNovo].rotulo
  if (!e.statusAnterior) return `→ ${novo}`
  if (e.statusAnterior === e.statusNovo) return `Sem mudança de status (${novo})`
  return `${STATUS_OPERACAO[e.statusAnterior].rotulo} → ${novo}`
}

/** Trilha de auditoria (spec 07, tela 4): origem, tipo traduzido, transição, horário e o retorno expansível. */
export function EventTimeline({ eventos }: { eventos: readonly EventoResponse[] }) {
  const ordenados = [...eventos].sort(cronologica)
  return (
    <ol aria-label="Trilha de auditoria" className="relative space-y-4 border-l pl-6">
      {ordenados.map((e) => {
        const Icone = ICONES[e.origem]
        const resumo = resumoDoDetalhe(e)
        return (
          <li key={e.id} className="relative">
            <span className="absolute top-0.5 -left-[37px] flex size-6 items-center justify-center rounded-full border bg-background">
              <Icone className="size-3.5" role="img" aria-label={`Origem: ${ORIGENS[e.origem]}`} />
            </span>
            <div className="flex flex-wrap items-baseline gap-x-3 text-sm">
              <span data-tipo className="font-medium">
                {TIPOS_EVENTO[e.tipo]}
              </span>
              <time dateTime={e.ocorridoEm} className="text-xs text-muted-foreground tabular-nums">
                {formatarHora(e.ocorridoEm)}
              </time>
            </div>
            <p className="text-xs text-muted-foreground">{transicao(e)}</p>
            {resumo && <p className="text-sm break-words">{resumo}</p>}
            <details className="mt-1 text-xs">
              <summary className="cursor-pointer text-muted-foreground underline-offset-2 hover:underline">
                Ver retorno
              </summary>
              <pre className="mt-1 overflow-x-auto rounded bg-muted p-2">{JSON.stringify(e.detalhe, null, 2)}</pre>
            </details>
          </li>
        )
      })}
    </ol>
  )
}
