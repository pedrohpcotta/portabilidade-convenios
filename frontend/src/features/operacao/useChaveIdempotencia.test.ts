import { renderHook } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import {
  impressaoDaOperacao,
  useChaveIdempotencia,
} from "./useChaveIdempotencia";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const CONTA = { banco: "341", agencia: "1234", conta: "56789-0" };

describe("useChaveIdempotencia (D57)", () => {
  it("mesma impressão → mesma chave, em quantos pedidos houver", () => {
    const { result } = renderHook(() => useChaveIdempotencia());
    const i = impressaoDaOperacao(["P1", "P2"], CONTA);

    const primeira = result.current(i);

    expect(primeira).toMatch(UUID);
    expect(result.current(i)).toBe(primeira);
    expect(result.current(i)).toBe(primeira);
  });

  it("impressão diferente → chave nova; voltar à anterior também gera outra", () => {
    const { result } = renderHook(() => useChaveIdempotencia());
    const a = result.current(impressaoDaOperacao(["P1"], CONTA));

    const b = result.current(
      impressaoDaOperacao(["P1"], { ...CONTA, conta: "11111-1" }),
    );
    const deNovoA = result.current(impressaoDaOperacao(["P1"], CONTA));

    expect(b).not.toBe(a);
    expect(deNovoA).not.toBe(a);
    expect(deNovoA).not.toBe(b);
  });

  it("a chave sobrevive a re-renders do componente", () => {
    const { result, rerender } = renderHook(() => useChaveIdempotencia());
    const i = impressaoDaOperacao(["P1"], CONTA);
    const antes = result.current(i);

    rerender();

    expect(result.current(i)).toBe(antes);
  });

  it("a impressão ignora a ordem das parcelas e muda com qualquer campo da conta ou com a seleção", () => {
    expect(impressaoDaOperacao(["P2", "P1"], CONTA)).toBe(
      impressaoDaOperacao(["P1", "P2"], CONTA),
    );
    expect(impressaoDaOperacao(["P1"], CONTA)).not.toBe(
      impressaoDaOperacao(["P1", "P2"], CONTA),
    );
    for (const campo of ["banco", "agencia", "conta"] as const) {
      expect(
        impressaoDaOperacao(["P1"], { ...CONTA, [campo]: "999" }),
      ).not.toBe(impressaoDaOperacao(["P1"], CONTA));
    }
  });
});
