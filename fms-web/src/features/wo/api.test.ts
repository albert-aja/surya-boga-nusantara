import { beforeEach, describe, expect, it, vi } from "vitest";

const post = vi.hoisted(() => vi.fn().mockResolvedValue({ data: {} }));
vi.mock("../../lib/apiClient", () => ({ apiClient: { post } }));

import { woApi } from "./api";

describe("woApi.release", () => {
  beforeEach(() => post.mockClear());

  it("passes the packaging choice as query params", async () => {
    await woApi.release("w1", { market: "EXPORT_SG", printedForFactoryId: "fb" });
    expect(post).toHaveBeenCalledWith("/api/v1/work-orders/w1/release", undefined, { params: { market: "EXPORT_SG", printedForFactoryId: "fb" } });
  });

  it("sends no params when nothing was chosen", async () => {
    await woApi.release("w1", {});
    expect(post).toHaveBeenCalledWith("/api/v1/work-orders/w1/release", undefined, { params: {} });
  });
});
