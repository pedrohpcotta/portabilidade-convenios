import { isRouteErrorResponse, Link, useRouteError } from 'react-router'
import { Button } from '@/components/ui/button'

/** ErrorBoundary da raiz das rotas (spec 07 §Tratamento global). */
export function PaginaDeErro() {
  const erro = useRouteError()
  const detalhe = isRouteErrorResponse(erro)
    ? `${erro.status} ${erro.statusText}`
    : erro instanceof Error
      ? erro.message
      : undefined

  return (
    <main className="mx-auto max-w-xl space-y-4 p-6" role="alert">
      <h1 className="text-2xl font-semibold">Algo deu errado</h1>
      <p className="text-muted-foreground">
        A tela encontrou um erro inesperado. Recarregue a página; se persistir, volte ao início.
      </p>
      {detalhe && <pre className="rounded bg-muted p-2 text-xs whitespace-pre-wrap">{detalhe}</pre>}
      <div className="flex gap-2">
        <Button type="button" onClick={() => window.location.reload()}>
          Recarregar a página
        </Button>
        <Button variant="outline" asChild>
          <Link to="/">Ir para o início</Link>
        </Button>
      </div>
    </main>
  )
}
