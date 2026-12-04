import { useCallback } from 'react'
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router'

/**
 * Beneficiário atual da URL (spec 07 §Layout): o `:beneficiarioId` do caminho, nas telas que o têm, ou
 * `?beneficiarioId=`. Trocar grava na URL da tela corrente, para o link continuar compartilhável.
 */
export function useBeneficiarioAtual() {
  const { beneficiarioId: doCaminho } = useParams()
  const [busca] = useSearchParams()
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const atual = doCaminho ?? busca.get('beneficiarioId') ?? ''

  const trocar = useCallback(
    (novo: string) => {
      const id = novo.trim()
      if (doCaminho) {
        navigate(pathname.replace(`/beneficiarios/${doCaminho}/`, `/beneficiarios/${encodeURIComponent(id)}/`))
        return
      }
      const params = new URLSearchParams(busca)
      if (id) params.set('beneficiarioId', id)
      else params.delete('beneficiarioId')
      navigate({ pathname, search: params.toString() ? `?${params}` : '' })
    },
    [busca, doCaminho, navigate, pathname],
  )

  return { beneficiarioId: atual, trocar }
}

/** `caminho?beneficiarioId=…` quando há beneficiário atual. */
export function comBeneficiario(caminho: string, beneficiarioId: string): string {
  return beneficiarioId ? `${caminho}?beneficiarioId=${encodeURIComponent(beneficiarioId)}` : caminho
}
