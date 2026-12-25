import { useRef } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";

export const messageOf = (e: unknown) =>
  (e as { response?: { data?: { message?: string } } } | null)?.response?.data?.message ?? "It could not be saved. Try again.";

/**
 * A write that may be retried: the same input goes out again with the same Idempotency-Key and device time, so the server
 * stores it once. Changed input, or a success, starts a new one.
 */
export function useKeyedWrite<I extends object, R>(send: (body: I & { deviceTime: string }, key: string) => Promise<R>) {
  const attempt = useRef<{ input: string; key: string; deviceTime: string } | null>(null);
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: I) => {
      const input = JSON.stringify(body);
      if (attempt.current?.input !== input) attempt.current = { input, key: crypto.randomUUID(), deviceTime: new Date().toISOString() };
      return send({ ...body, deviceTime: attempt.current.deviceTime }, attempt.current.key);
    },
    onSuccess: () => {
      attempt.current = null;
      return client.invalidateQueries();
    },
  });
}
