import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, type InitialEntry, type RouteObject } from 'react-router'
import { criarQueryClient } from '@/api/queryClient'
import { Providers } from '@/app/Providers'
import { rotas as rotasDoApp } from '@/app/rotas'

/** Renderiza o app (ou rotas dadas) num router em memória, com QueryClient novo e sem espera entre retries. */
export function renderizarRota(caminho: InitialEntry, opcoes: { rotas?: RouteObject[] } = {}) {
  const queryClient = criarQueryClient({ retryDelay: 0 })
  const router = createMemoryRouter(opcoes.rotas ?? rotasDoApp, { initialEntries: [caminho] })
  const user = userEvent.setup()
  const resultado = render(
    <Providers queryClient={queryClient}>
      <RouterProvider router={router} />
    </Providers>,
  )
  return { ...resultado, router, queryClient, user }
}
