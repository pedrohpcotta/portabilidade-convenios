import { useState } from 'react'
import { createBrowserRouter, RouterProvider } from 'react-router'
import { criarQueryClient } from '@/api/queryClient'
import { Providers } from '@/app/Providers'
import { rotas } from '@/app/rotas'

const router = createBrowserRouter(rotas)

function App() {
  const [queryClient] = useState(() => criarQueryClient())
  return (
    <Providers queryClient={queryClient}>
      <RouterProvider router={router} />
    </Providers>
  )
}

export default App
