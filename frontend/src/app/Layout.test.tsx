import { screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { renderizarRota } from '@/test/render'

describe('Layout', () => {
  it('mostra o nome da plataforma e a navegação', async () => {
    renderizarRota('/')

    expect(await screen.findByRole('heading', { name: /Portabilidade de Convênios/ })).toBeTruthy()
    const nav = screen.getByRole('navigation', { name: 'Principal' })
    expect(within(nav).getByRole('link', { name: 'Beneficiário' })).toBeTruthy()
    expect(within(nav).getByRole('link', { name: 'Painel de auditoria' })).toBeTruthy()
    expect(within(nav).getByRole('link', { name: 'Carteira' })).toBeTruthy()
  })

  it('o campo Beneficiário atual reflete ?beneficiarioId= e os links preservam o parâmetro', async () => {
    renderizarRota('/carteira?beneficiarioId=123')

    expect(await screen.findByLabelText('Beneficiário atual')).toHaveProperty('value', '123')
    const nav = screen.getByRole('navigation', { name: 'Principal' })
    expect(within(nav).getByRole('link', { name: 'Painel de auditoria' }).getAttribute('href')).toBe(
      '/auditoria?beneficiarioId=123',
    )
    expect(within(nav).getByRole('link', { name: 'Beneficiário' }).getAttribute('href')).toBe('/?beneficiarioId=123')
  })

  it('trocar o beneficiário atual grava na URL da tela corrente', async () => {
    const { router, user } = renderizarRota('/carteira?beneficiarioId=123')

    const campo = await screen.findByLabelText('Beneficiário atual')
    await user.clear(campo)
    await user.type(campo, '999{Enter}')

    expect(router.state.location.pathname).toBe('/carteira')
    expect(new URLSearchParams(router.state.location.search).get('beneficiarioId')).toBe('999')
  })

  it('nas telas com o beneficiário no caminho, o campo usa e troca o do caminho', async () => {
    const { router, user } = renderizarRota('/beneficiarios/123/agenda')

    const campo = await screen.findByLabelText('Beneficiário atual')
    expect(campo).toHaveProperty('value', '123')
    await user.clear(campo)
    await user.type(campo, '999{Enter}')

    expect(router.state.location.pathname).toBe('/beneficiarios/999/agenda')
  })
})

describe('ErrorBoundary', () => {
  it('erro de renderização numa rota mostra a página de erro com o botão de recarregar', async () => {
    const { PaginaDeErro } = await import('./PaginaDeErro')
    function Explode(): never {
      throw new Error('bug na tela')
    }
    renderizarRota('/', { rotas: [{ path: '/', element: <Explode />, errorElement: <PaginaDeErro /> }] })

    expect(await screen.findByRole('heading', { name: 'Algo deu errado' })).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Recarregar a página' })).toBeTruthy()
  })
})
