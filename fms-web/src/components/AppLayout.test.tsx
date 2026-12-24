import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

const signOut = vi.fn().mockResolvedValue({});
vi.mock("../lib/supabaseClient", () => ({ supabase: { auth: { signOut: () => signOut() } } }));

import { useAuthStore } from "../store/authStore";
import { useThemeStore } from "../store/themeStore";
import AppLayout from "./AppLayout";

function renderLayout(path = "/") {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<AppLayout />}>
          <Route index element={<div>page body</div>} />
          <Route path="*" element={<div>other page</div>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

describe("AppLayout", () => {
  beforeEach(() => {
    signOut.mockClear();
    localStorage.clear();
    useThemeStore.setState({ mode: "light" });
    useAuthStore.setState({ profile: { id: "1", fullName: "Jane Operator", permissions: ["ORG_VIEW"], grants: [] }, loaded: true });
  });

  it("shows the user's name and only the navigation they are permitted to see", () => {
    renderLayout();
    expect(screen.getByText("Jane Operator")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /home/i })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Admin" }));
    expect(screen.getByRole("link", { name: /factories/i })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /staff/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("link", { name: /roles/i })).not.toBeInTheDocument();
    expect(screen.getByText("page body")).toBeInTheDocument();
  });

  it("shows the company name", () => {
    renderLayout();
    expect(screen.getByText("Surya Boga Nusantara")).toBeInTheDocument();
  });

  it("starts with the other groups folded and the current page's group open", () => {
    renderLayout("/admin/factories");
    expect(screen.getByRole("button", { name: "Admin" })).toHaveAttribute("aria-expanded", "true");
    expect(screen.getByRole("link", { name: "Factories" })).toBeInTheDocument();
  });

  it("finds a page by name across folded groups", async () => {
    renderLayout();
    await userEvent.type(screen.getByRole("textbox", { name: "Find a page" }), "fact");
    expect(screen.getByRole("link", { name: "Factories" })).toBeInTheDocument();
    expect(screen.queryByRole("link", { name: "Home" })).not.toBeInTheDocument();
  });

  it("says so when no page matches", async () => {
    renderLayout();
    await userEvent.type(screen.getByRole("textbox", { name: "Find a page" }), "zzz");
    expect(screen.getByText("No page found")).toBeInTheDocument();
  });

  it("hides the menu behind a button on a narrow screen and closes it after choosing", async () => {
    const original = window.matchMedia;
    window.matchMedia = (query: string) =>
      ({ matches: true, media: query, addEventListener() {}, removeEventListener() {}, addListener() {}, removeListener() {} }) as unknown as MediaQueryList;
    try {
      renderLayout();
      expect(screen.queryByRole("link", { name: "Home" })).not.toBeInTheDocument();
      await userEvent.click(screen.getByRole("button", { name: "Open menu" }));
      await userEvent.click(await screen.findByRole("link", { name: "Home" }));
      await waitFor(() => expect(screen.queryByRole("link", { name: "Home" })).not.toBeInTheDocument());
    } finally {
      window.matchMedia = original;
    }
  });

  it("logs out through Supabase and clears the profile", async () => {
    renderLayout();
    await userEvent.click(screen.getByRole("button", { name: /account menu/i }));
    await userEvent.click(await screen.findByRole("menuitem", { name: /log out/i }));
    expect(signOut).toHaveBeenCalledTimes(1);
    expect(useAuthStore.getState().profile).toBeNull();
  });

  it("toggles and persists the theme", async () => {
    renderLayout();
    await userEvent.click(screen.getByRole("button", { name: /toggle theme/i }));
    expect(useThemeStore.getState().mode).toBe("dark");
    expect(localStorage.getItem("pms.theme")).toBe("dark");
  });
});
