import type { RouteObject } from 'react-router'
import { BeneficiarioPage } from '@/pages/BeneficiarioPage'
import { EmConstrucao } from '@/pages/EmConstrucao'
import { Layout } from './Layout'
import { PaginaDeErro } from './PaginaDeErro'

export const rotas: RouteObject[] = [
  {
    path: '/',
    element: <Layout />,
    errorElement: <PaginaDeErro />,
    children: [
      { index: true, element: <BeneficiarioPage /> },
      { path: 'beneficiarios/:beneficiarioId/agenda', element: <EmConstrucao titulo="Agenda" /> },
      { path: 'beneficiarios/:beneficiarioId/operacoes/nova', element: <EmConstrucao titulo="Nova operação" /> },
      { path: 'auditoria', element: <EmConstrucao titulo="Painel de auditoria" /> },
      { path: 'carteira', element: <EmConstrucao titulo="Carteira" /> },
    ],
  },
]
