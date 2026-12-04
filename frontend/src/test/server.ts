import { setupServer } from 'msw/node'
import { handlersPadrao } from './handlers'

/** Servidor MSW dos testes: começa com os handlers das fixtures reais (D56); cada teste sobrescreve com server.use. */
export const server = setupServer(...handlersPadrao)
