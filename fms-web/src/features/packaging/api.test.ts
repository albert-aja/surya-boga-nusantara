import { beforeEach, describe, expect, it, vi } from "vitest";

const client = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() }));
vi.mock("../../lib/apiClient", () => ({ apiClient: client }));

import { packagingApi } from "./api";
import type { PlantProfileInput, VersionInput } from "./types";

const version = { effectiveFrom: "2026-12-23", sample: false, content: {} } as unknown as VersionInput;

describe("packagingApi", () => {
  beforeEach(() => {
    for (const f of Object.values(client)) f.mockReset().mockResolvedValue({ data: {} });
  });

  it("lists specs with the filters as query params", async () => {
    await packagingApi.specs.list({ brand: "LOKA", market: "EXPORT_SG" });
    expect(client.get).toHaveBeenCalledWith("/api/v1/packaging/specs", { params: { brand: "LOKA", market: "EXPORT_SG" } });
  });

  it("starts a new version with a body and saves a draft with effectiveFrom, sample and content", async () => {
    await packagingApi.specs.newVersion("s1", version);
    expect(client.post).toHaveBeenCalledWith("/api/v1/packaging/specs/s1/versions", version);
    await packagingApi.specs.update("s1", 2, version);
    expect(client.put).toHaveBeenCalledWith("/api/v1/packaging/specs/s1/versions/2", version);
  });

  it("asks for a proof with factory, lot and plant code as query params", async () => {
    await packagingApi.specs.proof("s1", 2, { factoryId: "f1", lotId: "l1", plantCode: "TNG" });
    expect(client.get).toHaveBeenCalledWith("/api/v1/packaging/specs/s1/versions/2/proof", { params: { factoryId: "f1", lotId: "l1", plantCode: "TNG" } });
  });

  it("sends the note when rejecting", async () => {
    await packagingApi.specs.reject("s1", 2, "wrong art");
    expect(client.post).toHaveBeenCalledWith("/api/v1/packaging/specs/s1/versions/2/reject", { note: "wrong art" });
  });

  it("edits a plant profile and lists them for a factory", async () => {
    const input = { factoryId: "f1" } as PlantProfileInput;
    await packagingApi.profiles.update("p1", input);
    expect(client.put).toHaveBeenCalledWith("/api/v1/packaging/plant-profiles/p1", input);
    await packagingApi.profiles.list("f1");
    expect(client.get).toHaveBeenCalledWith("/api/v1/packaging/plant-profiles", { params: { factoryId: "f1" } });
  });
});
