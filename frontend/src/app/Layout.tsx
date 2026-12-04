import { type FormEvent, Suspense, useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { cn } from '@/lib/utils'
import { comBeneficiario, useBeneficiarioAtual } from './useBeneficiarioAtual'

const LINKS = [
  { para: '/', rotulo: 'Beneficiário' },
  { para: '/auditoria', rotulo: 'Painel de auditoria' },
  { para: '/carteira', rotulo: 'Carteira' },
] as const

export function Layout() {
  const { beneficiarioId, trocar } = useBeneficiarioAtual()

  return (
    <div className="min-h-screen bg-background">
      <header className="border-b">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-6 gap-y-3 px-6 py-3">
          <h1 className="text-lg font-semibold">Plataforma de Portabilidade de Convênios</h1>
          <nav aria-label="Principal" className="flex gap-1">
            {LINKS.map(({ para, rotulo }) => (
              <NavLink
                key={para}
                to={comBeneficiario(para, beneficiarioId)}
                end={para === '/'}
                className={({ isActive }) =>
                  cn(
                    'rounded-md px-3 py-1.5 text-sm hover:bg-muted',
                    isActive && 'bg-muted font-medium text-foreground',
                  )
                }
              >
                {rotulo}
              </NavLink>
            ))}
          </nav>
          {/* key: o rascunho recomeça do valor da URL sempre que ela muda (voltar do navegador, links) */}
          <CampoBeneficiario key={beneficiarioId} inicial={beneficiarioId} onAplicar={trocar} />
        </div>
      </header>
      <main className="mx-auto max-w-6xl px-6 py-6">
        <Suspense
          fallback={
            <div className="space-y-4" aria-busy="true" aria-label="Carregando a tela">
              <Skeleton className="h-8 w-64" />
              <Skeleton className="h-48 w-full" />
            </div>
          }
        >
          <Outlet />
        </Suspense>
      </main>
    </div>
  )
}

function CampoBeneficiario({ inicial, onAplicar }: { inicial: string; onAplicar: (id: string) => void }) {
  const [rascunho, setRascunho] = useState(inicial)

  function aplicar(e: FormEvent) {
    e.preventDefault()
    onAplicar(rascunho)
  }

  return (
    <form onSubmit={aplicar} className="ml-auto flex items-center gap-2">
      <Label htmlFor="beneficiario-atual" className="text-sm whitespace-nowrap">
        Beneficiário atual
      </Label>
      <Input
        id="beneficiario-atual"
        value={rascunho}
        onChange={(e) => setRascunho(e.target.value)}
        className="h-8 w-40"
        inputMode="numeric"
        autoComplete="off"
      />
      <Button type="submit" size="sm" variant="outline">
        Aplicar
      </Button>
    </form>
  )
}
