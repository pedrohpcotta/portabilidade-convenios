import type { RouteObject } from 'react-router'
import { Layout } from './Layout'
import {
  AgendaPage,
  AuditoriaPage,
  BeneficiarioPage,
  CarteiraPage,
  NovaOperacaoPage,
  OperacaoDetalhePage,
} from './paginas'
import { PaginaDeErro } from './PaginaDeErro'

export const rotas: RouteObject[] = [
  {
    path: '/',
    element: <Layout />,
    errorElement: <PaginaDeErro />,
    children: [
      { index: true, element: <BeneficiarioPage /> },
      { path: 'beneficiarios/:beneficiarioId/agenda', element: <AgendaPage /> },
      { path: 'beneficiarios/:beneficiarioId/operacoes/nova', element: <NovaOperacaoPage /> },
      { path: 'operacoes/:id', element: <OperacaoDetalhePage /> },
      { path: 'auditoria', element: <AuditoriaPage /> },
      { path: 'carteira', element: <CarteiraPage /> },
    ],
  },
]
