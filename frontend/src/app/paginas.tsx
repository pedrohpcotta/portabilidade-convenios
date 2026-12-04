import { lazy } from 'react'

// D65: cada tela num chunk próprio, carregado ao navegar (Suspense no Layout).
export const BeneficiarioPage = lazy(() =>
  import('@/pages/BeneficiarioPage').then((m) => ({ default: m.BeneficiarioPage })),
)
export const AgendaPage = lazy(() => import('@/pages/AgendaPage').then((m) => ({ default: m.AgendaPage })))
export const NovaOperacaoPage = lazy(() =>
  import('@/pages/NovaOperacaoPage').then((m) => ({ default: m.NovaOperacaoPage })),
)
export const OperacaoDetalhePage = lazy(() =>
  import('@/pages/OperacaoDetalhePage').then((m) => ({ default: m.OperacaoDetalhePage })),
)
export const AuditoriaPage = lazy(() => import('@/pages/AuditoriaPage').then((m) => ({ default: m.AuditoriaPage })))
export const CarteiraPage = lazy(() => import('@/pages/CarteiraPage').then((m) => ({ default: m.CarteiraPage })))
