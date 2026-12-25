import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useAuthStore } from "../../store/authStore";
import { approvalPoliciesApi, approvalsApi } from "./api";
import ApprovalsPage from "./ApprovalsPage";

vi.mock("../roles/api", () => ({
  rolesApi: { list: vi.fn().mockResolvedValue([{ id: "role-qa", code: "QA_LEAD", name: "QA lead", permissions: [] }]) },
}));

vi.mock("./api", () => ({
  approvalsApi: {
    inbox: vi.fn(),
    list: vi.fn(),
    get: vi.fn(),
    approve: vi.fn(),
    reject: vi.fn(),
    cancel: vi.fn(),
  },
  approvalPoliciesApi: {
    list: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    activate: vi.fn(),
    retire: vi.fn(),
  },
}));

describe("ApprovalsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    useAuthStore.setState({
      profile: {
        id: "u1",
        fullName: "Approver",
        permissions: ["APPROVAL_VIEW", "APPROVAL_POLICY_MANAGE"],
        orgWidePermissions: ["APPROVAL_VIEW", "APPROVAL_POLICY_MANAGE"],
        grants: [],
      },
      loaded: true,
    });
  });

  it("offers the packaging document types in the filter", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([]);
    vi.mocked(approvalsApi.list).mockResolvedValue([]);
    render(
      <QueryClientProvider client={new QueryClient()}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );
    await userEvent.click(await screen.findByRole("combobox", { name: "Document type" }));
    expect(screen.getByRole("option", { name: "PACKAGING_SPEC" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "PLANT_PRINT_PROFILE" })).toBeInTheDocument();
  });

  it("renders inbox items and approves with confirmation dialog", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([
      {
        id: "req-1",
        policyId: "pol-1",
        policyVersion: 1,
        docType: "ADJUSTMENT",
        docId: "doc-1",
        docNo: "ADJ/FA/26/12/0001",
        factoryId: "fac-1",
        warehouseId: "wh-1",
        requestedBy: "u-req",
        requestedAt: "2026-12-15T10:00:00Z",
        status: "PENDING",
        currentStepNo: 1,
        activeStepName: "Warehouse Adjustment Approval",
        activeStepMode: "SEQUENTIAL",
        approvalsSoFar: 0,
        minApprovals: 1,
        metrics: { qty_abs: 15 },
        resolutionNote: null,
        resolvedAt: null,
      },
    ]);
    vi.mocked(approvalsApi.approve).mockResolvedValue({
      id: "req-1",
      policyId: "pol-1",
      policyVersion: 1,
      docType: "ADJUSTMENT",
      docId: "doc-1",
      docNo: "ADJ/FA/26/12/0001",
      factoryId: "fac-1",
      warehouseId: "wh-1",
      requestedBy: "u-req",
      requestedAt: "2026-12-15T10:00:00Z",
      status: "APPROVED",
      currentStepNo: 1,
      metrics: { qty_abs: 15 },
      resolutionNote: "Checked",
      resolvedAt: "2026-12-15T10:05:00Z",
      steps: [],
      history: [],
    });

    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );

    expect(await screen.findByText("ADJ/FA/26/12/0001")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Approve" }));
    await userEvent.type(screen.getByLabelText("Note (optional)"), "Checked");
    await userEvent.click(screen.getByRole("button", { name: "Confirm approve" }));

    expect(approvalsApi.approve).toHaveBeenCalledWith("req-1", "Checked");
  });

  it("shows Policies tab for org-wide APPROVAL_POLICY_MANAGE and activates draft policy", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([]);
    vi.mocked(approvalPoliciesApi.list).mockResolvedValue([
      {
        id: "pol-2",
        docType: "PURCHASE_ORDER",
        name: "High Value PO",
        version: 2,
        status: "DRAFT",
        scopeType: "ORG",
        scopeId: null,
        allowSameApprover: false,
        validFrom: null,
        validTo: null,
        createdAt: "2026-12-15T10:00:00Z",
        updatedAt: "2026-12-15T10:00:00Z",
        steps: [
          {
            stepNo: 1,
            name: "Manager",
            mode: "SEQUENTIAL",
            approverPermission: "PROC_APPROVE",
            approverScopeRule: "DOCUMENT_LOCATION",
            minApprovals: 1,
            condition: null,
          },
        ],
      },
    ]);
    vi.mocked(approvalPoliciesApi.activate).mockResolvedValue({
      id: "pol-2",
      docType: "PURCHASE_ORDER",
      name: "High Value PO",
      version: 2,
      status: "ACTIVE",
      scopeType: "ORG",
      scopeId: null,
      allowSameApprover: false,
      validFrom: null,
      validTo: null,
      createdAt: "2026-12-15T10:00:00Z",
      updatedAt: "2026-12-15T10:00:00Z",
      steps: [],
    });

    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );

    await userEvent.click(screen.getByRole("tab", { name: "Policies" }));
    expect(await screen.findByText("High Value PO")).toBeInTheDocument();
    await userEvent.click(screen.getByRole("button", { name: "Activate" }));
    expect(approvalPoliciesApi.activate).toHaveBeenCalledWith("pol-2");
  });

  it("filtersByEveryDocType", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([]);
    render(
      <QueryClientProvider client={new QueryClient()}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );
    await userEvent.click(await screen.findByRole("combobox", { name: "Document type" }));
    for (const type of ["NCR", "SUPPLIER_RETURN", "COST_RATE", "OVERHEAD_RULE", "STANDARD_REVISION", "COST_ADJUSTMENT"]) {
      expect(screen.getByRole("option", { name: type })).toBeInTheDocument();
    }
  });

  it("addsARoleApproverToANamedStep", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([]);
    vi.mocked(approvalPoliciesApi.list).mockResolvedValue([]);
    vi.mocked(approvalPoliciesApi.create).mockResolvedValue({} as never);
    render(
      <QueryClientProvider client={new QueryClient()}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );
    await userEvent.click(screen.getByRole("tab", { name: /polic/i }));
    await userEvent.click(await screen.findByRole("button", { name: /new policy/i }));
    await userEvent.type(screen.getByLabelText("Policy name"), "QA sign-off");
    await userEvent.click(screen.getByRole("combobox", { name: "Scope rule" }));
    await userEvent.click(screen.getByRole("option", { name: "NAMED" }));
    await userEvent.click(screen.getByRole("combobox", { name: "Approver roles" }));
    await userEvent.click(await screen.findByRole("option", { name: "QA lead" }));
    await userEvent.keyboard("{Escape}");
    await userEvent.click(screen.getByRole("button", { name: /create draft/i }));

    expect(approvalPoliciesApi.create).toHaveBeenCalledWith(
      expect.objectContaining({ steps: [expect.objectContaining({ approvers: [{ roleId: "role-qa" }], approverPermission: null })] }),
    );
  });

  it("defaultsThePermissionToTheDocumentType", async () => {
    vi.mocked(approvalsApi.inbox).mockResolvedValue([]);
    vi.mocked(approvalPoliciesApi.list).mockResolvedValue([]);
    render(
      <QueryClientProvider client={new QueryClient()}>
        <ApprovalsPage />
      </QueryClientProvider>,
    );
    await userEvent.click(screen.getByRole("tab", { name: /polic/i }));
    await userEvent.click(await screen.findByRole("button", { name: /new policy/i }));
    await userEvent.click(within(screen.getByRole("dialog")).getByRole("combobox", { name: "Document type" }));
    await userEvent.click(screen.getByRole("option", { name: "COST_RATE" }));
    expect(screen.getByLabelText("Approver permission")).toHaveValue("COST_STD_APPROVE");
  });
});
