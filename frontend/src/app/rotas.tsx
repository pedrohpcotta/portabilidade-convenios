import type { RouteObject } from 'react-router'
import { AgendaPage } from '@/pages/AgendaPage'
import { BeneficiarioPage } from '@/pages/BeneficiarioPage'
import { EmConstrucao } from '@/pages/EmConstrucao'
import { NovaOperacaoPage } from '@/pages/NovaOperacaoPage'
import { OperacaoDetalhePage } from '@/pages/OperacaoDetalhePage'
import { Layout } from './Layout'
import { PaginaDeErro } from './PaginaDeErro'

export const rotas: RouteObject[] = [
  {
    path: '/',
    element: <Layout />,
    errorElement: <PaginaDeErro />,
    children: [
      { index: true, element: <BeneficiarioPage /> },
      { path: 'beneficiarios/:beneficiarioId/agenda', element: <AgendaPage /> },
      {
        path: 'beneficiarios/:beneficiarioId/operacoes/nova',
        element: <NovaOperacaoPage />,
      },
      { path: 'operacoes/:id', element: <OperacaoDetalhePage /> },
      {
        path: 'auditoria',
        element: <EmConstrucao titulo="Painel de auditoria" />,
      },
      { path: 'carteira', element: <EmConstrucao titulo="Carteira" /> },
    ],
  },
]
